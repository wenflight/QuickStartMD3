package com.quickstart.md3.xposed

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.UserHandle
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.ref.WeakReference
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.atomic.AtomicBoolean

class SystemUiBubbleHook : IXposedHookLoadPackage {

    companion object {
        private const val TAG = "QuickStartBubbleHook"
        private const val SYSTEMUI_PKG = "com.android.systemui"
        private const val BUBBLE_CONTROLLER_CLASS = "com.android.wm.shell.bubbles.BubbleController"

        const val ACTION_SHOW_APP_BUBBLE = "com.quickstart.md3.ACTION_SHOW_APP_BUBBLE"
        const val EXTRA_TARGET_INTENT = "target_intent"
        const val EXTRA_USER_ID = "user_id"
        const val EXTRA_AUTH_PI = "auth_pi"
        const val CALLER_PACKAGE = "com.quickstart.md3"

        private val receiverRegistered = AtomicBoolean(false)

        @Volatile
        private var controllerRef: WeakReference<Any>? = null
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != SYSTEMUI_PKG) return

        val controllerClass = XposedHelpers.findClassIfExists(
            BUBBLE_CONTROLLER_CLASS,
            lpparam.classLoader
        ) ?: return

        XposedBridge.hookAllConstructors(controllerClass, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val controller = param.thisObject ?: return
                controllerRef = WeakReference(controller)
                registerReceiverIfNeeded(controller)
            }
        })
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerReceiverIfNeeded(controller: Any) {
        if (!receiverRegistered.compareAndSet(false, true)) return
        val context = runCatching {
            XposedHelpers.getObjectField(controller, "mContext") as? Context
        }.getOrNull()
        if (context == null) {
            receiverRegistered.set(false)
            return
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action != ACTION_SHOW_APP_BUBBLE) return

                val authPi = getParcelableCompat(intent, EXTRA_AUTH_PI, PendingIntent::class.java)
                if (authPi == null || authPi.creatorPackage != CALLER_PACKAGE) {
                    return
                }

                val targetIntent = getParcelableCompat(intent, EXTRA_TARGET_INTENT, Intent::class.java)
                if (targetIntent == null) {
                    resultCode = -1
                    resultData = "Missing target_intent"
                    return
                }

                val userId = intent.getIntExtra(EXTRA_USER_ID, 0)
                val ctrl = controllerRef?.get()
                if (ctrl == null) {
                    resultCode = -1
                    resultData = "BubbleController not initialized"
                    return
                }

                val pending = goAsync()
                val executor = runCatching {
                    XposedHelpers.getObjectField(ctrl, "mMainExecutor")
                }.getOrNull()

                val task = Runnable {
                    try {
                        invokeShowAppBubble(ctrl, targetIntent, userId)
                        pending.resultCode = 1
                        pending.resultData = "ok"
                    } catch (t: Throwable) {
                        val cause = (t as? InvocationTargetException)?.cause ?: t
                        XposedBridge.log("$TAG: showAppBubble failed: ${cause.stackTraceToString()}")
                        pending.resultCode = -1
                        pending.resultData = "${cause.javaClass.simpleName}: ${cause.message}"
                    } finally {
                        pending.finish()
                    }
                }

                if (executor != null) {
                    try {
                        executor.javaClass.getMethod("execute", Runnable::class.java)
                            .invoke(executor, task)
                    } catch (_: Throwable) {
                        task.run()
                    }
                } else {
                    task.run()
                }
            }
        }

        val filter = IntentFilter(ACTION_SHOW_APP_BUBBLE)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            XposedBridge.log("$TAG: Registered SystemUI bubble receiver")
        }.onFailure {
            receiverRegistered.set(false)
            XposedBridge.log("$TAG: Failed to register receiver: ${it.message}")
        }
    }

    private fun invokeShowAppBubble(controller: Any, targetIntent: Intent, userId: Int) {
        val cl = controller.javaClass.classLoader
            ?: throw IllegalStateException("BubbleController classLoader null")
        val userHandle = UserHandle::class.java
            .getMethod("of", Int::class.javaPrimitiveType)
            .invoke(null, userId)

        // Path 1: Android 17 AOSP BubbleController.expandStackAndSelectAppBubble(Bubble, EntryPoint, UpdateLocationRequest)
        val expandAppMethod = controller.javaClass.declaredMethods.firstOrNull {
            it.name == "expandStackAndSelectAppBubble" && it.parameterTypes.size >= 2
        } ?: controller.javaClass.methods.firstOrNull {
            it.name == "expandStackAndSelectAppBubble" && it.parameterTypes.size >= 2
        }
        if (expandAppMethod != null) {
            expandAppMethod.isAccessible = true
            val bubbleClass = cl.loadClass("com.android.wm.shell.bubbles.Bubble")
            val bubbleTypeClass = cl.loadClass("com.android.wm.shell.bubbles.Bubble\$BubbleType")
            val bubbleData = XposedHelpers.getObjectField(controller, "mBubbleData")
            val dataCtx = XposedHelpers.getObjectField(bubbleData, "mContext") as Context

            val pkgName = targetIntent.`package`
                ?: targetIntent.component?.packageName
                ?: throw IllegalArgumentException("Target intent has no package")
            if (targetIntent.`package` == null) {
                targetIntent.setPackage(pkgName)
            }

            val key = XposedHelpers.callStaticMethod(
                bubbleClass,
                "getAppBubbleKeyForApp",
                pkgName,
                userHandle
            ) as String

            var bubble = runCatching {
                XposedHelpers.callMethod(bubbleData, "findAndRemoveBubbleFromOverflow", key)
            }.getOrNull()

            if (bubble == null) {
                val pmForUser = XposedHelpers.callStaticMethod(
                    controller.javaClass,
                    "getPackageManagerForUser",
                    userId,
                    dataCtx
                )
                val appInfoProvider = XposedHelpers.getObjectField(bubbleData, "mAppInfoProvider")
                val icon = XposedHelpers.callMethod(
                    appInfoProvider,
                    "getActivityInfoIcon",
                    pmForUser,
                    targetIntent
                )
                val typeApp = bubbleTypeClass.enumConstants?.firstOrNull { it.toString() == "TYPE_APP" }
                    ?: bubbleTypeClass.enumConstants?.firstOrNull()
                    ?: throw IllegalStateException("BubbleType.TYPE_APP not found")
                bubble = XposedHelpers.newInstance(
                    bubbleClass,
                    targetIntent,
                    userHandle,
                    icon,
                    typeApp,
                    key
                )
            }

            val paramTypes = expandAppMethod.parameterTypes
            val args = arrayOfNulls<Any>(paramTypes.size)
            args[0] = bubble
            for (i in 1 until paramTypes.size) {
                val pt = paramTypes[i]
                args[i] = if (pt.isEnum) {
                    val constants = pt.enumConstants
                    constants?.firstOrNull {
                        it.toString().contains("LAUNCHER", ignoreCase = true) ||
                            it.toString().contains("APP", ignoreCase = true)
                    } ?: constants?.firstOrNull()
                } else {
                    null
                }
            }
            expandAppMethod.invoke(controller, *args)
            return
        }

        // Path 2: Fallback for ROMs exposing showOrHideAppBubble / showAppBubble directly
        val candidates = (controller.javaClass.declaredMethods + controller.javaClass.methods).filter { m ->
            (m.name == "showOrHideAppBubble" || m.name == "showAppBubble") &&
                m.parameterTypes.size >= 2 &&
                m.parameterTypes[0] == Intent::class.java &&
                m.parameterTypes[1] == UserHandle::class.java
        }.sortedBy { if (it.name == "showOrHideAppBubble") 0 else 1 }

        val method = candidates.firstOrNull()
            ?: throw NoSuchMethodException("No expandStackAndSelectAppBubble/showAppBubble method on BubbleController")
        method.isAccessible = true

        val paramTypes = method.parameterTypes
        val args = arrayOfNulls<Any>(paramTypes.size)
        args[0] = targetIntent
        args[1] = userHandle
        for (i in 2 until paramTypes.size) {
            val pt = paramTypes[i]
            args[i] = if (pt.isEnum) {
                val constants = pt.enumConstants
                constants?.firstOrNull {
                    it.toString().contains("LAUNCHER", ignoreCase = true) ||
                        it.toString().contains("APP", ignoreCase = true)
                } ?: constants?.firstOrNull()
            } else {
                null
            }
        }
        method.invoke(controller, *args)
    }

    @Suppress("DEPRECATION")
    private fun <T> getParcelableCompat(intent: Intent, key: String, clazz: Class<T>): T? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, clazz)
        } else {
            clazz.cast(intent.getParcelableExtra(key))
        }
    }
}
