package com.quickstart.md3.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.quickstart.md3.data.AppEntry
import com.quickstart.md3.data.AppRepository
import com.quickstart.md3.data.AppShortcutItem
import kotlin.math.roundToInt

/**
 * In-window floating launcher-style shortcuts popup anchored near the swiped app icon.
 * Rendered inside MainScreen's root Box so it works seamlessly inside TYPE_APPLICATION_OVERLAY.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppShortcutPopup(
    app: AppEntry,
    anchorRect: Rect?,
    rootOrigin: Offset,
    repo: AppRepository,
    iconPackPackage: String,
    loading: Boolean,
    shortcuts: List<AppShortcutItem>,
    error: String?,
    onDismiss: () -> Unit,
    onInvoke: (AppShortcutItem) -> Unit,
    onSaveFavorite: (AppShortcutItem) -> Unit,
    onBindT9: (Int, AppShortcutItem) -> Unit,
    onOpenManage: (AppEntry) -> Unit,
    onOpenFullSheet: (AppEntry) -> Unit,
    onOpenActivities: (AppEntry) -> Unit
) {
    BackHandler(onBack = onDismiss)

    var visible by remember(app.uniqueKey) { mutableStateOf(false) }
    var bindTarget by remember(app.uniqueKey) { mutableStateOf<AppShortcutItem?>(null) }
    var popupSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(app.uniqueKey) {
        visible = true
    }

    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.88f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "shortcut_popup_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 130),
        label = "shortcut_popup_alpha"
    )

    val density = LocalDensity.current
    val marginPx = with(density) { 12.dp.roundToPx() }
    val gapPx = with(density) { 8.dp.roundToPx() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.16f * alpha))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss
            )
    ) {
        val containerW = with(density) { maxWidth.roundToPx() }
        val containerH = with(density) { maxHeight.roundToPx() }
        val localAnchor = remember(anchorRect, rootOrigin) {
            anchorRect?.translate(-rootOrigin.x, -rootOrigin.y)
        }

        val preferAbove = remember(localAnchor, popupSize, containerH, marginPx, gapPx) {
            if (localAnchor == null || popupSize.height <= 0) true
            else (localAnchor.top - gapPx - popupSize.height) >= marginPx
        }

        val popupOffset = remember(localAnchor, popupSize, containerW, containerH, marginPx, gapPx, preferAbove) {
            val pw = popupSize.width.takeIf { it > 0 } ?: with(density) { 240.dp.roundToPx() }
            val ph = popupSize.height.takeIf { it > 0 } ?: with(density) { 160.dp.roundToPx() }
            val maxX = (containerW - pw - marginPx).coerceAtLeast(marginPx)
            val maxY = (containerH - ph - marginPx).coerceAtLeast(marginPx)
            if (localAnchor == null) {
                IntOffset(((containerW - pw) / 2).coerceIn(marginPx, maxX), ((containerH - ph) / 2).coerceIn(marginPx, maxY))
            } else {
                val x = (localAnchor.center.x - pw / 2f).roundToInt().coerceIn(marginPx, maxX)
                val rawY = if (preferAbove) {
                    (localAnchor.top - ph - gapPx).roundToInt()
                } else {
                    (localAnchor.bottom + gapPx).roundToInt()
                }
                val y = rawY.coerceIn(marginPx, maxY)
                IntOffset(x, y)
            }
        }

        val cachedIcon = remember(app.packageName, iconPackPackage) {
            repo.getCachedIcon(app.packageName)
        }
        val appIcon by produceState(initialValue = cachedIcon, app.packageName, app.launcherActivity, iconPackPackage) {
            if (value == null) {
                value = repo.getAppIconSuspend(app.packageName, app.launcherActivity)
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .offset { popupOffset }
                .width(240.dp)
                .onSizeChanged { popupSize = it }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                    transformOrigin = TransformOrigin(0.5f, if (preferAbove) 1f else 0f)
                }
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) { /* consume tap inside card */ }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (appIcon != null) {
                        Image(
                            bitmap = appIcon!!,
                            contentDescription = app.displayName,
                            modifier = Modifier.size(24.dp).clip(RoundedCornerShape(6.dp))
                        )
                    } else {
                        Icon(
                            Icons.Rounded.Apps,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = app.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onOpenFullSheet(app) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Rounded.OpenInFull,
                            contentDescription = "完整快捷方式管理",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { onOpenManage(app) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Rounded.MoreHoriz,
                            contentDescription = "应用管理菜单",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                when {
                    loading -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "正在读取快捷方式...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    error != null -> {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    shortcuts.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "该应用暂无系统快捷方式",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { onOpenActivities(app) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text("浏览内部活动", style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(
                                    onClick = { onOpenManage(app) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text("应用详情", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 264.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            items(shortcuts, key = { it.id }) { sc ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .combinedClickable(
                                            onClick = { onInvoke(sc) },
                                            onLongClick = { bindTarget = sc }
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Rounded.Bolt,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Text(
                                            text = sc.shortLabel,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { onSaveFavorite(sc) },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.BookmarkAdd,
                                                contentDescription = "收藏到快捷栏",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    bindTarget?.let { sc ->
        T9DigitPickerDialog(
            title = "绑定「${sc.shortLabel}」到 T9 键",
            onDismiss = { bindTarget = null },
            onSelect = { digit ->
                onBindT9(digit, sc)
                bindTarget = null
            }
        )
    }
}
