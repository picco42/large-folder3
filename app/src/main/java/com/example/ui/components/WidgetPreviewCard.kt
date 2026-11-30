package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import com.example.data.FolderAppEntity
import com.example.data.FolderBgStyles
import com.example.data.FolderEntity
import com.example.data.FolderLayouts
import com.example.util.AppScanner
import com.example.util.IconThemeSignature
import com.example.util.rememberIconThemeSignature
import com.example.util.rememberSystemAnimationScale
import com.example.util.scaledTweenSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Height of the preview area, the same for every folder layout. */
internal val PreviewStageHeight = 216.dp

/** One home-screen cell in the preview. Every layout is drawn at this scale. */
private val PreviewCell = 76.dp
private val PreviewColumnHeight = 180.dp
private val PreviewIconSize = 48.dp
private val PreviewDenseIconSize = 36.dp

internal fun previewCardSize(layoutType: String, maxWidth: Dp): Pair<Dp, Dp> {
    val (width, height) = when (layoutType) {
        FolderLayouts.ROW_1X2 -> PreviewCell * 2 to PreviewCell
        FolderLayouts.ROW_1X3 -> PreviewCell * 3 to PreviewCell
        FolderLayouts.ROW_1X4 -> PreviewCell * 4 to PreviewCell
        FolderLayouts.COLUMN_3X1 -> PreviewCell to PreviewColumnHeight
        else -> PreviewCell * 2 to PreviewCell * 2
    }
    return width.coerceAtMost(maxWidth) to height
}

@Composable
fun WidgetPreviewCard(
    folder: FolderEntity,
    apps: List<FolderAppEntity>,
    modifier: Modifier = Modifier,
    onHeaderClick: () -> Unit = {},
    onAppClick: (FolderAppEntity) -> Unit = {},
    onReorderApps: ((List<FolderAppEntity>) -> Unit)? = null,
    onCardPositioned: ((Rect) -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val haptic = LocalHapticFeedback.current
    val animScale = rememberSystemAnimationScale()
    val themeSignature = rememberIconThemeSignature()
    val cornerRadius = folder.cornerRadiusDp.dp
    val systemIconSizePx = remember(configuration.densityDpi, configuration.screenLayout) {
        AppScanner.getSystemHomeIconSizePx(context)
    }

    // Drag-to-reorder state for live widget preview
    var localApps by remember(apps) { mutableStateOf(apps) }
    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val slotCoordsMap = remember { mutableStateMapOf<Int, LayoutCoordinates>() }

    val currentLocalApps by rememberUpdatedState(localApps)
    val currentSourceApps by rememberUpdatedState(apps)
    val currentOnReorder by rememberUpdatedState(onReorderApps)
    val currentLayoutType by rememberUpdatedState(folder.layoutType)

    // Frosted glass & Material You dynamic color scheme
    val bgColor: Color
    val borderColor: Color
    val iconTintColor: Color
    val overflowCircleColor: Color
    when (folder.bgStyle) {
        FolderBgStyles.FROSTED_LIGHT -> {
            bgColor = Color(0xE6F1F5F9)
            borderColor = Color(0x80FFFFFF)
            iconTintColor = Color(0xFF0F172A)
            overflowCircleColor = Color(0x1A0F172A)
        }
        FolderBgStyles.DYNAMIC -> {
            bgColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            iconTintColor = MaterialTheme.colorScheme.onSurface
            overflowCircleColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        }
        FolderBgStyles.CLEAR -> {
            bgColor = Color(0x800F172A)
            borderColor = Color(0x2EFFFFFF)
            iconTintColor = Color.White
            overflowCircleColor = Color(0x26FFFFFF)
        }
        else -> {
            bgColor = Color(0xD9161E2E)
            borderColor = Color(0x40FFFFFF)
            iconTintColor = Color.White
            overflowCircleColor = Color(0x26FFFFFF)
        }
    }

    fun slotRectInContainer(slotIdx: Int): Rect? {
        val parent = containerCoords ?: return null
        val child = slotCoordsMap[slotIdx] ?: return null
        if (!parent.isAttached || !child.isAttached) return null
        val topLeft = parent.localPositionOf(child, Offset.Zero)
        return Rect(topLeft, child.size.toSize())
    }

    fun editableAppCount(totalApps: Int, layoutType: String): Int {
        val slots = FolderLayouts.slotCount(layoutType)
        return if (totalApps > slots) slots - 1 else totalApps
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(PreviewStageHeight)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF3B2A63), Color(0xFF1F2A48), Color(0xFF16324A))
                )
            )
            .testTag("widget_preview_stage"),
        contentAlignment = Alignment.Center
    ) {
        val (targetWidth, targetHeight) = previewCardSize(folder.layoutType, maxWidth - 24.dp)

        val sizeAnimSpec = remember(animScale) {
            if (animScale > 0.05f) {
                spring<Dp>(
                    dampingRatio = 0.88f,
                    stiffness = (440f / (animScale * animScale)).coerceIn(30f, 4000f)
                )
            } else {
                snap()
            }
        }
        val animWidth by animateDpAsState(
            targetValue = targetWidth,
            animationSpec = sizeAnimSpec,
            label = "previewCardWidth"
        )
        val animHeight by animateDpAsState(
            targetValue = targetHeight,
            animationSpec = sizeAnimSpec,
            label = "previewCardHeight"
        )
        val animCornerRadius by animateDpAsState(
            targetValue = cornerRadius,
            animationSpec = sizeAnimSpec,
            label = "previewCardCorner"
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Squircle Card Container (morphs cleanly between layouts)
            Box(
                modifier = Modifier
                    .size(width = animWidth, height = animHeight)
                    .clip(RoundedCornerShape(animCornerRadius))
                    .background(bgColor)
                    .border(1.2.dp, borderColor, RoundedCornerShape(animCornerRadius))
                    .onGloballyPositioned { coords ->
                        containerCoords = coords
                        if (coords.isAttached) {
                            onCardPositioned?.invoke(coords.boundsInWindow())
                        }
                    }
                .then(
                    if (onReorderApps != null) {
                        Modifier.pointerInput(Unit) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { startOffset ->
                                    val maxCount = editableAppCount(currentLocalApps.size, currentLayoutType)
                                    val hitSlot = (0 until maxCount).firstOrNull { idx ->
                                        slotRectInContainer(idx)?.contains(startOffset) == true
                                    }
                                    if (hitSlot != null) {
                                        draggedIndex = hitSlot
                                        dragDelta = Offset.Zero
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    val activeIdx = draggedIndex ?: return@detectDragGesturesAfterLongPress
                                    change.consume()
                                    dragDelta += dragAmount

                                    val activeRect = slotRectInContainer(activeIdx)
                                        ?: return@detectDragGesturesAfterLongPress
                                    val activeCenter = activeRect.center + dragDelta
                                    val maxCount = editableAppCount(currentLocalApps.size, currentLayoutType)

                                    val targetIdx = (0 until maxCount).firstOrNull { idx ->
                                        idx != activeIdx &&
                                            slotRectInContainer(idx)?.contains(activeCenter) == true
                                    }

                                    if (targetIdx != null) {
                                        val targetRect = slotRectInContainer(targetIdx)
                                        if (targetRect != null && activeIdx in currentLocalApps.indices && targetIdx in currentLocalApps.indices) {
                                            val updated = currentLocalApps.toMutableList()
                                            val moved = updated.removeAt(activeIdx)
                                            updated.add(targetIdx, moved)
                                            localApps = updated
                                            dragDelta -= (targetRect.center - activeRect.center)
                                            draggedIndex = targetIdx
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                },
                                onDragEnd = {
                                    if (draggedIndex != null) {
                                        draggedIndex = null
                                        dragDelta = Offset.Zero
                                        currentOnReorder?.invoke(currentLocalApps)
                                    }
                                },
                                onDragCancel = {
                                    draggedIndex = null
                                    dragDelta = Offset.Zero
                                    localApps = currentSourceApps
                                }
                            )
                        }
                    } else {
                        Modifier.clickable(onClick = onHeaderClick)
                    }
                )
                .padding(6.dp)
            ) {
                val columns = FolderLayouts.columns(folder.layoutType)
                val rows = FolderLayouts.rows(folder.layoutType)
                PreviewGrid(
                    columns = columns,
                    rows = rows,
                    iconSize = if (columns == 3 && rows == 3) PreviewDenseIconSize else PreviewIconSize,
                    apps = localApps,
                    systemIconSizePx = systemIconSizePx,
                    themeSignature = themeSignature,
                    animScale = animScale,
                    iconTintColor = iconTintColor,
                    overflowCircleColor = overflowCircleColor,
                    draggedIndex = draggedIndex,
                    dragDelta = dragDelta,
                    onSlotPositioned = { idx, coords -> slotCoordsMap[idx] = coords },
                    onMoreClick = onHeaderClick,
                    onAppClick = { app -> if (draggedIndex == null) onAppClick(app) }
                )
            }

            if (folder.showLabels) {
                Spacer(modifier = Modifier.height(6.dp))

                // Folder Label Centered Under the Widget Card (Native Home Screen Style)
                Text(
                    text = folder.name,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clickable(onClick = onHeaderClick)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun PreviewGrid(
    columns: Int,
    rows: Int,
    iconSize: Dp,
    apps: List<FolderAppEntity>,
    systemIconSizePx: Int,
    themeSignature: IconThemeSignature,
    animScale: Float,
    iconTintColor: Color,
    overflowCircleColor: Color,
    draggedIndex: Int?,
    dragDelta: Offset,
    onSlotPositioned: (Int, LayoutCoordinates) -> Unit,
    onMoreClick: () -> Unit,
    onAppClick: (FolderAppEntity) -> Unit
) {
    val context = LocalContext.current
    val slots = columns * rows
    val hasOverflow = apps.size > slots

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val cellDim = minOf(maxWidth / columns.toFloat(), maxHeight / rows.toFloat())
        val size = minOf(iconSize, (cellDim - 4.dp).coerceAtLeast(20.dp))

        Column(modifier = Modifier.fillMaxSize()) {
            for (row in 0 until rows) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (col in 0 until columns) {
                        val index = row * columns + col

                        if (hasOverflow && index == slots - 1) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(onClick = onMoreClick),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(size)
                                        .clip(CircleShape)
                                        .background(overflowCircleColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreHoriz,
                                        contentDescription = "More apps",
                                        tint = iconTintColor,
                                        modifier = Modifier.size(size * 0.54f)
                                    )
                                }
                            }
                        } else {
                            val app = apps.getOrNull(index)
                            val isDragging = draggedIndex == index
                            val scale by animateFloatAsState(
                                targetValue = if (isDragging) 1.18f else 1f,
                                animationSpec = scaledTweenSpec(140, animScale),
                                label = "previewDragScale"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .onGloballyPositioned { onSlotPositioned(index, it) }
                                    .zIndex(if (isDragging) 10f else 0f)
                                    .graphicsLayer {
                                        if (isDragging) {
                                            translationX = dragDelta.x
                                            translationY = dragDelta.y
                                        }
                                        scaleX = scale
                                        scaleY = scale
                                    }
                                    .then(
                                        if (app != null) Modifier.clickable { onAppClick(app) }
                                        else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (app != null) {
                                    val cached = remember(app.packageName, app.activityName, systemIconSizePx, themeSignature) {
                                        AppScanner.getCachedAppIconBitmap(context, app.packageName, app.activityName, systemIconSizePx)
                                    }
                                    val bitmap by produceState(cached, app.packageName, app.activityName, systemIconSizePx, themeSignature) {
                                        value = AppScanner.getCachedAppIconBitmap(context, app.packageName, app.activityName, systemIconSizePx)
                                            ?: withContext(Dispatchers.IO) {
                                                AppScanner.getAppIconBitmap(context, app.packageName, app.activityName, systemIconSizePx)
                                            }
                                    }
                                    val loadedBitmap = bitmap
                                    if (loadedBitmap != null) {
                                        Image(
                                            bitmap = loadedBitmap.asImageBitmap(),
                                            contentDescription = app.appName,
                                            modifier = Modifier.size(size)
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(size)
                                                .clip(RoundedCornerShape(size * 0.22f))
                                                .background(Color(0x33888888))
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
