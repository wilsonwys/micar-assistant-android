package com.ldstudio.micarassistant.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ldstudio.micarassistant.domain.MileageData
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private fun fmtKm(v: Double): String =
    if (v >= 100) String.format(Locale.CHINA, "%,.0f", v) else String.format(Locale.CHINA, "%,.1f", v)

internal const val CHART_MAX_ZOOM = 6f
private const val ZOOM_EPSILON = 1.001f

internal data class ChartViewport(val zoom: Float, val pan: Float, val total: Int) {
    val visible: Float get() = (total.toFloat() / zoom).coerceIn(2f, total.toFloat().coerceAtLeast(2f))
    val maxStart: Float get() = (total - visible).coerceAtLeast(0f)
    val start: Float get() = (pan * maxStart).coerceIn(0f, maxStart)
    val end: Float get() = (start + visible - 1f).coerceIn(start, (total - 1).toFloat().coerceAtLeast(start))
}

/**
 * 双指缩放：以手势中心的日期为锚点，同时兼容双指整体平移。
 * [oldFocusRatio]/[newFocusRatio] 为上次/本次双指中心在绘图区内的横向比例（0..1）。
 */
internal fun ChartViewport.pinchTo(
    nextZoom: Float,
    oldFocusRatio: Float,
    newFocusRatio: Float
): ChartViewport {
    val z = nextZoom.coerceIn(1f, CHART_MAX_ZOOM)
    if (z <= ZOOM_EPSILON) return ChartViewport(1f, 0f, total)
    val next = ChartViewport(z, 0f, total)
    if (next.maxStart <= 0f) return ChartViewport(1f, 0f, total)
    val oldRatio = oldFocusRatio.coerceIn(0f, 1f)
    val newRatio = newFocusRatio.coerceIn(0f, 1f)
    val anchor = start + oldRatio * (visible - 1f)
    val newStart = (anchor - newRatio * (next.visible - 1f)).coerceIn(0f, next.maxStart)
    val nextPan = if (next.maxStart > 0f) newStart / next.maxStart else 0f
    return ChartViewport(z, nextPan, total)
}

/** 单指横向拖动平移：手指向右拖动时时间轴回到更早（start 减小）。 */
internal fun ChartViewport.panByPixels(dxPx: Float, chartWidthPx: Float): ChartViewport {
    if (zoom <= ZOOM_EPSILON || maxStart <= 0f) return ChartViewport(1f, 0f, total)
    val width = chartWidthPx.coerceAtLeast(1f)
    val deltaIdx = -dxPx / width * visible
    val newStart = (start + deltaIdx).coerceIn(0f, maxStart)
    return copy(pan = newStart / maxStart)
}

@Composable
fun MileageChart(data: MileageData, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    if (data.points.isEmpty()) {
        EmptyBox("同步月度统计后即可生成累计里程曲线", modifier)
        return
    }
    val points = data.points
    val tail = data.tail
    val all = remember(points, tail) { points + listOfNotNull(tail) }
    var selected by remember(points, tail) { mutableIntStateOf(-1) }
    // 手势直接写入缩放/平移，不经过动画追值，保证跟手不卡顿
    var zoom by remember(points, tail) { mutableFloatStateOf(1f) }
    var pan by remember(points, tail) { mutableFloatStateOf(0f) }
    var lastTapMs by remember(points, tail) { mutableLongStateOf(0L) }
    val vp = ChartViewport(zoom, pan, all.size)
    val density = LocalDensity.current
    val leftPx = with(density) { 44.dp.toPx() }
    val rightPx = with(density) { 10.dp.toPx() }

    // 画笔与路径复用，避免每帧手势更新都重建对象
    val labelPaint = remember(c.muted, density) {
        Paint().apply {
            isAntiAlias = true
            color = c.muted.toArgb()
            textSize = with(density) { 10.sp.toPx() }
        }
    }
    val strongPaint = remember(c.text2, density) {
        Paint().apply {
            isAntiAlias = true
            color = c.text2.toArgb()
            textSize = with(density) { 10.sp.toPx() }
            typeface = Typeface.DEFAULT_BOLD
        }
    }
    val tipDatePaint = remember(c.muted, density) {
        Paint().apply {
            isAntiAlias = true
            color = c.muted.toArgb()
            textSize = with(density) { 10.sp.toPx() }
        }
    }
    val tipValuePaint = remember(c.accent, density) {
        Paint().apply {
            isAntiAlias = true
            color = c.accent.toArgb()
            textSize = with(density) { 11.sp.toPx() }
            typeface = Typeface.DEFAULT_BOLD
        }
    }
    val tipSubPaint = remember(c.text2, density) {
        Paint().apply {
            isAntiAlias = true
            color = c.text2.toArgb()
            textSize = with(density) { 10.sp.toPx() }
        }
    }
    val linePath = remember { Path() }

    fun indexForX(x: Float, width: Float, v: ChartViewport): Int {
        val chartW = (width - leftPx - rightPx).coerceAtLeast(1f)
        val ratio = ((x - leftPx) / chartW).coerceIn(0f, 1f)
        return (v.start + ratio * (v.visible - 1f)).roundToInt().coerceIn(0, v.total - 1)
    }

    // 手势约定：
    // - 纵向滑动不拦截，交给页面滚动；横向滑动/点按操作用于图表。
    // - 1x 时单指横向滑动查看每日数值；放大后单指横向拖动平移，点按查看数值。
    // - 双指缩放以手势中心为锚点并支持双指平移，抬起一指后不误触点击。
    // - 双击重置缩放。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(212.dp)
            .clip(PanelShape)
            .background(c.surface2)
            .padding(6.dp)
            .pointerInput(points, tail) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val widthPx = size.width.toFloat()
                    val chartWidthPx = (widthPx - leftPx - rightPx).coerceAtLeast(1f)
                    val downX = down.position.x
                    val downY = down.position.y
                    val prevSelected = selected
                    // 按下即预览当日数值；判定为纵向滚动时恢复原选中项
                    selected = indexForX(downX, widthPx, ChartViewport(zoom, pan, all.size))
                    var mode = MODE_UNDECIDED
                    var lastX = downX
                    var lastSpan = 0f
                    var lastFocusX = downX
                    var hadPinch = false

                    while (true) {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) {
                            val p0 = pressed[0].position
                            val p1 = pressed[1].position
                            val span = hypot(p1.x - p0.x, p1.y - p0.y).coerceAtLeast(1f)
                            val focusX = (p0.x + p1.x) / 2f
                            if (mode != MODE_PINCH) {
                                mode = MODE_PINCH
                                hadPinch = true
                                selected = -1
                                lastSpan = span
                                lastFocusX = focusX
                            } else {
                                val v = ChartViewport(zoom, pan, all.size)
                                val factor = (span / lastSpan.coerceAtLeast(1f)).coerceIn(0.5f, 2f)
                                val oldRatio = (lastFocusX - leftPx) / chartWidthPx
                                val newRatio = (focusX - leftPx) / chartWidthPx
                                val next = v.pinchTo(v.zoom * factor, oldRatio, newRatio)
                                zoom = next.zoom
                                pan = next.pan
                                lastSpan = span
                                lastFocusX = focusX
                            }
                            lastX = focusX
                            ev.changes.forEach { it.consume() }
                            continue
                        }

                        val change = pressed[0]
                        val x = change.position.x
                        if (mode == MODE_PINCH) {
                            // 双指抬起一指：继续平移或忽略，不再触发点击/双击
                            mode = if (zoom > ZOOM_EPSILON) MODE_PAN else MODE_IGNORE
                            lastX = x
                            continue
                        }
                        when (mode) {
                            MODE_UNDECIDED -> {
                                val dx = x - downX
                                val dy = change.position.y - downY
                                if (abs(dx) > slop || abs(dy) > slop) {
                                    if (abs(dx) > abs(dy) * 1.15f) {
                                        if (zoom > ZOOM_EPSILON) {
                                            mode = MODE_PAN
                                            selected = -1
                                            val next = ChartViewport(zoom, pan, all.size)
                                                .panByPixels(x - downX, chartWidthPx)
                                            zoom = next.zoom
                                            pan = next.pan
                                        } else {
                                            mode = MODE_SCRUB
                                            selected = indexForX(x, widthPx, ChartViewport(zoom, pan, all.size))
                                        }
                                        change.consume()
                                    } else {
                                        // 纵向滑动交给页面滚动
                                        mode = MODE_IGNORE
                                        selected = prevSelected
                                    }
                                } else if (abs(dx) > 2f) {
                                    selected = indexForX(x, widthPx, ChartViewport(zoom, pan, all.size))
                                }
                            }
                            MODE_SCRUB -> {
                                selected = indexForX(x, widthPx, ChartViewport(zoom, pan, all.size))
                                change.consume()
                            }
                            MODE_PAN -> {
                                val next = ChartViewport(zoom, pan, all.size)
                                    .panByPixels(x - lastX, chartWidthPx)
                                zoom = next.zoom
                                pan = next.pan
                                change.consume()
                            }
                            else -> Unit // MODE_IGNORE：不消费，页面正常滚动
                        }
                        lastX = x
                    }

                    // 仅纯点击才参与单击/双击判定；拖动/缩放会中断双击窗口
                    if (!hadPinch && mode == MODE_UNDECIDED) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapMs in 0..300 && zoom > ZOOM_EPSILON) {
                            zoom = 1f
                            pan = 0f
                            selected = -1
                            lastTapMs = 0L
                        } else {
                            lastTapMs = now
                        }
                    } else {
                        lastTapMs = 0L
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val left = leftPx
            val right = rightPx
            val top = 12.dp.toPx()
            val bottom = 26.dp.toPx()
            val chartW = (w - left - right).coerceAtLeast(1f)
            val chartH = (h - top - bottom).coerceAtLeast(1f)
            val startIdx = vp.start.roundToInt().coerceIn(0, all.lastIndex)
            val endIdx = (vp.end.roundToInt()).coerceIn(startIdx, all.lastIndex)
            val visMax = (startIdx..endIdx).maxOfOrNull { all[it].second }?.coerceAtLeast(1.0) ?: 1.0

            fun xAt(i: Int): Float {
                if (vp.visible <= 1f) return left + chartW / 2f
                return left + chartW * (i - vp.start) / (vp.visible - 1f)
            }
            fun yAt(v: Double): Float {
                val ratio = (v / visMax).toFloat().coerceIn(0f, 1f)
                return top + chartH * (1f - ratio)
            }

            // 水平网格与纵轴刻度（随缩放区间动态计算最大值）
            for (i in 0..3) {
                val gy = top + chartH * i / 3f
                drawLine(c.borderSoft, Offset(left, gy), Offset(w - right, gy), strokeWidth = 1.dp.toPx())
                val valAt = visMax * (3 - i) / 3.0
                val txt = if (valAt >= 1000) String.format(Locale.CHINA, "%.0fk", valAt / 1000) else String.format(Locale.CHINA, "%.0f", valAt)
                drawIntoCanvas { canvas ->
                    val tw = labelPaint.measureText(txt)
                    canvas.nativeCanvas.drawText(txt, left - tw - 6.dp.toPx(), gy + 3.dp.toPx(), labelPaint)
                }
            }
            // 垂直网格与横轴日期参考线（按可视点数自适应，避免放大后标签重叠）
            val vLines = minOf(4, maxOf(1, (vp.visible - 1f).toInt()))
            var prevIdx = -1
            for (i in 0..vLines) {
                val idx = (vp.start + (vp.visible - 1f) * i / vLines).roundToInt().coerceIn(0, all.lastIndex)
                if (idx == prevIdx) continue
                prevIdx = idx
                val gx = xAt(idx)
                drawLine(c.borderSoft, Offset(gx, top), Offset(gx, top + chartH), strokeWidth = 1.dp.toPx())
                val txt = all[idx].first.takeLast(5)
                drawIntoCanvas { canvas ->
                    val tw = labelPaint.measureText(txt)
                    val tx = (gx - tw / 2f).coerceIn(left, (w - right - tw).coerceAtLeast(left))
                    canvas.nativeCanvas.drawText(txt, tx, h - 6.dp.toPx(), labelPaint)
                }
            }

            // 累计折线（仅绘制可视区间及两侧邻点，避免放大后每帧遍历全量点位）
            linePath.reset()
            var started = false
            val firstVisiblePoint = (startIdx - 1).coerceAtLeast(0)
            val lastVisiblePoint = (endIdx + 1).coerceAtMost(points.lastIndex)
            for (i in firstVisiblePoint..lastVisiblePoint) {
                val px = xAt(i)
                val py = yAt(points[i].second)
                if (!started) {
                    linePath.moveTo(px, py)
                    started = true
                } else {
                    linePath.lineTo(px, py)
                }
            }
            if (started) {
                drawPath(
                    path = linePath,
                    color = c.accent,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            // 当月未汇总的虚线尾段
            if (tail != null && endIdx == all.lastIndex) {
                val last = points.last()
                drawLine(
                    color = c.data,
                    start = Offset(xAt(points.size - 1), yAt(last.second)),
                    end = Offset(xAt(all.size - 1), yAt(tail.second)),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
                )
                drawCircle(c.data, 3.5.dp.toPx(), Offset(xAt(all.size - 1), yAt(tail.second)))
            }
            // 末点
            val lastIdx = points.size - 1
            if (lastIdx in startIdx..endIdx) {
                drawCircle(c.accent, 3.5.dp.toPx(), Offset(xAt(lastIdx), yAt(points.last().second)))
                drawCircle(c.surface, 1.5.dp.toPx(), Offset(xAt(lastIdx), yAt(points.last().second)))
            }

            // 当前值标注
            data.current?.let { cur ->
                val txt = String.format(Locale.CHINA, "%.0f km", cur)
                drawIntoCanvas { canvas ->
                    val tw = strongPaint.measureText(txt)
                    canvas.nativeCanvas.drawText(txt, w - right - tw, top + 10.sp.toPx(), strongPaint)
                }
            }

            // 选中点：竖线、高亮点与浮层提示
            if (selected in startIdx..endIdx) {
                val idx = selected
                val p = all[idx]
                val px = xAt(idx)
                val py = yAt(p.second)
                drawLine(
                    color = c.muted.copy(alpha = 0.65f),
                    start = Offset(px, top),
                    end = Offset(px, top + chartH),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                )
                drawCircle(c.surface, 6.dp.toPx(), Offset(px, py))
                drawCircle(c.accent, 4.dp.toPx(), Offset(px, py))

                val prev = if (idx > 0) all[idx - 1].second else 0.0
                val diff = (p.second - prev).coerceAtLeast(0.0)
                val dateTxt = p.first
                val valueTxt = "累计 ${fmtKm(p.second)} km"
                val subTxt = if (tail != null && idx == all.lastIndex) "当前总里程" else "当日 +${fmtKm(diff)} km"

                val padX = 8.dp.toPx()
                val padY = 6.dp.toPx()
                val lineH = 14.sp.toPx()
                val tipW = maxOf(
                    tipDatePaint.measureText(dateTxt),
                    tipValuePaint.measureText(valueTxt),
                    tipSubPaint.measureText(subTxt)
                ) + padX * 2
                val tipH = lineH * 3 + padY * 2
                val tx = (px - tipW / 2f).coerceIn(2.dp.toPx(), (w - 2.dp.toPx() - tipW).coerceAtLeast(2.dp.toPx()))
                val preferTop = py - tipH - 8.dp.toPx()
                val ty = if (preferTop >= 2.dp.toPx()) preferTop else (py + 10.dp.toPx()).coerceAtMost(h - tipH - 2.dp.toPx())

                drawRoundRect(
                    color = c.surface2,
                    topLeft = Offset(tx, ty),
                    size = Size(tipW, tipH),
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                )
                drawRoundRect(
                    color = c.border,
                    topLeft = Offset(tx, ty),
                    size = Size(tipW, tipH),
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx())
                )
                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    val x = tx + padX
                    val firstBaseline = ty + padY - tipDatePaint.fontMetrics.ascent
                    nc.drawText(dateTxt, x, firstBaseline, tipDatePaint)
                    nc.drawText(valueTxt, x, firstBaseline + lineH, tipValuePaint)
                    nc.drawText(subTxt, x, firstBaseline + lineH * 2, tipSubPaint)
                }
            }
        }
    }
}

private const val MODE_UNDECIDED = 0
private const val MODE_SCRUB = 1
private const val MODE_PAN = 2
private const val MODE_PINCH = 3
private const val MODE_IGNORE = 4

@Composable
fun BarChart(
    items: List<Pair<String, Double>>,
    unit: String = "",
    maxBars: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
    /** 与 items 一一对应的柱顶第二行标注（如电费），为空时保持单行数值 */
    extraLabels: List<String>? = null
) {
    val c = LocalMicarColors.current
    val list = remember(items, maxBars) { items.takeLast(maxBars) }
    if (list.isEmpty()) {
        EmptyBox("暂无趋势数据", modifier)
        return
    }
    val hasExtra = extraLabels != null && extraLabels.size == list.size
    val scrollState = rememberScrollState()
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(c.surface2)
            .padding(6.dp)
    ) {
        val minSlot = if (hasExtra) 54.dp else 46.dp
        val contentWidth = maxOf(maxWidth, minSlot * list.size)
        // 月份较多时默认滚到最新（最右侧）
        LaunchedEffect(list.size, maxWidth) {
            withTimeoutOrNull(400) {
                snapshotFlow { scrollState.maxValue }.filter { it > 0 }.first()
            }
            if (scrollState.maxValue > 0) scrollState.scrollTo(scrollState.maxValue)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
        ) {
            Canvas(
                modifier = Modifier
                    .width(contentWidth)
                    .height(200.dp)
            ) {
                val w = size.width
                val h = size.height
                val left = 8.dp.toPx()
                val right = 8.dp.toPx()
                val top = (if (hasExtra) 36.dp else 18.dp).toPx()
                val bottom = 24.dp.toPx()
                val chartW = (w - left - right).coerceAtLeast(1f)
                val chartH = (h - top - bottom).coerceAtLeast(1f)
                val peak = (list.maxOfOrNull { it.second } ?: 0.0).coerceAtLeast(1.0)
                val slot = chartW / list.size
                val barW = (slot * 0.56f).coerceAtLeast(3.dp.toPx()).coerceAtMost(26.dp.toPx())
                val labelPaint = Paint().apply {
                    isAntiAlias = true
                    color = c.muted.toArgb()
                    textSize = 10.sp.toPx()
                }
                val valuePaint = Paint().apply {
                    isAntiAlias = true
                    color = c.text2.toArgb()
                    textSize = 10.sp.toPx()
                }
                val extraPaint = Paint().apply {
                    isAntiAlias = true
                    color = c.data.toArgb()
                    textSize = 9.sp.toPx()
                }
                val extraLineH = 12.sp.toPx()
                for (i in 0..2) {
                    val gy = top + chartH * i / 2f
                    drawLine(c.borderSoft, Offset(left, gy), Offset(w - right, gy), strokeWidth = 1.dp.toPx())
                }
                list.forEachIndexed { idx, item ->
                    val value = item.second.coerceAtLeast(0.0)
                    val bh = (chartH * (value / peak)).toFloat().coerceAtLeast(2.dp.toPx())
                    val cx = left + slot * (idx + 0.5f)
                    val bx = cx - barW / 2f
                    val by = top + chartH - bh
                    drawRoundRect(
                        color = if (idx == list.lastIndex) c.accent else c.accent.copy(alpha = 0.72f),
                        topLeft = Offset(bx, by),
                        size = Size(barW, bh),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                    drawIntoCanvas { canvas ->
                        val txt = if (value >= 100) String.format(Locale.CHINA, "%.0f", value) else String.format(Locale.CHINA, "%.1f", value)
                        val tw = valuePaint.measureText(txt)
                        val extra = if (hasExtra) extraLabels?.getOrNull(idx) else null
                        val maxW = slot - 4.dp.toPx()
                        if (extra != null) {
                            val ew = extraPaint.measureText(extra)
                            if (tw <= maxW && ew <= maxW) {
                                // 主值（电量）在上、电费在下，两行均位于柱顶上方
                                val extraBaseline = by - 3.dp.toPx()
                                canvas.nativeCanvas.drawText(extra, cx - ew / 2f, extraBaseline, extraPaint)
                                canvas.nativeCanvas.drawText(txt, cx - tw / 2f, extraBaseline - extraLineH, valuePaint)
                            }
                        } else if (tw <= slot) {
                            canvas.nativeCanvas.drawText(txt, cx - tw / 2f, (by - 3.dp.toPx()).coerceAtLeast(10.sp.toPx()), valuePaint)
                        }
                        val lw = labelPaint.measureText(item.first)
                        canvas.nativeCanvas.drawText(item.first, cx - lw / 2f, h - 6.dp.toPx(), labelPaint)
                    }
                }
            }
        }
    }
}
