package com.quickstart.md3.xposed

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

object BubbleBridge {
    private const val SYSTEMUI_PKG = "com.android.systemui"
    private const val AUTH_ACTION = "com.quickstart.md3.BUBBLE_AUTH"

    suspend fun launchNativeBubble(
        context: Context,
        packageName: String,
        activityName: String,
        userId: Int = 0
    ): Result<Unit> {
        val targetIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            setPackage(packageName)
            if (activityName.isNotBlank()) {
                val fullAct = if (activityName.startsWith(".")) "$packageName$activityName" else activityName
                component = ComponentName(packageName, fullAct)
            }
        }

        val authPi = PendingIntent.getBroadcast(
            context,
            0,
            Intent(AUTH_ACTION).setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val broadcast = Intent(SystemUiBubbleHook.ACTION_SHOW_APP_BUBBLE).apply {
            setPackage(SYSTEMUI_PKG)
            putExtra(SystemUiBubbleHook.EXTRA_TARGET_INTENT, targetIntent)
            putExtra(SystemUiBubbleHook.EXTRA_USER_ID, userId)
            putExtra(SystemUiBubbleHook.EXTRA_AUTH_PI, authPi)
        }

        val res = withTimeoutOrNull(3000L) {
            suspendCancellableCoroutine<Result<Unit>> { cont ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        if (!cont.isActive) return
                        when (resultCode) {
                            1 -> cont.resume(Result.success(Unit))
                            -1 -> cont.resume(
                                Result.failure(
                                    IllegalStateException(resultData?.takeIf { it.isNotBlank() } ?: "系统界面气泡调用失败")
                                )
                            )
                            else -> cont.resume(
                                Result.failure(
                                    IllegalStateException("未检测到 LSPosed 气泡模块，请在 LSPosed 中勾选「系统界面」并重启系统界面")
                                )
                            )
                        }
                    }
                }
                context.sendOrderedBroadcast(
                    broadcast,
                    null,
                    receiver,
                    Handler(Looper.getMainLooper()),
                    0,
                    null,
                    null
                )
            }
        }
        return res ?: Result.failure(IllegalStateException("等待系统界面响应超时"))
    }
}
