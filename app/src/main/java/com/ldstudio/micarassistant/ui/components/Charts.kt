package com.ldstudio.micarassistant.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import kotlin.math.roundToInt

private fun fmtKm(v: Double): String =
    if (v >= 100) String.format(Locale.CHINA, "%,.0f", v) else String.format(Locale.CHINA, "%,.1f", v)

@Composable
fun MileageChart(data: MileageData, modifier: Modifier = Modifier) {
    val c = LocalMicarColors.current
    if (data.points.isEmpty()) {
        EmptyBox("同步月度统计后即可生成累计里程曲线", modifier)
        return
    }
    val points = data.points
    val tail = data.tail
    // 触摸/滑动选中的点索引（-1 表示未选中）
    var selected by remember(points, tail) { mutableIntStateOf(-1) }
    val density = LocalDensity.current
    val leftPx = with(density) { 44.dp.toPx() }
    val rightPx = with(density) { 10.dp.toPx() }
    val all = remember(points, tail) { points + listOfNotNull(tail) }

    fun indexForX(x: Float, width: Float): Int {
        if (all.size <= 1) return 0
        val chartW = (width - leftPx - rightPx).coerceAtLeast(1f)
        val ratio = ((x - leftPx) / chartW).coerceIn(0f, 1f)
        return (ratio * (all.size - 1)).roundToInt().coerceIn(0, all.lastIndex)
    }

    // 图表统一使用圆角 12dp 的浅色内嵌面板，总高 212dp（面板内绘图区 200dp）
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(212.dp)
            .clip(PanelShape)
            .background(c.surface2)
            .padding(6.dp)
            .pointerInput(all.size) {
                detectTapGestures { off ->
                    selected = indexForX(off.x, size.width.toFloat())
                }
            }
            .pointerInput(all.size) {
                detectHorizontalDragGestures(
                    onDragStart = { off ->
                        selected = indexForX(off.x, size.width.toFloat())
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        selected = indexForX(change.position.x, size.width.toFloat())
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val left = 44.dp.toPx()
            val right = 10.dp.toPx()
            val top = 12.dp.toPx()
            val bottom = 26.dp.toPx()
            val chartW = (w - left - right).coerceAtLeast(1f)
            val chartH = (h - top - bottom).coerceAtLeast(1f)
            val maxY = all.maxOfOrNull { it.second }?.coerceAtLeast(1.0) ?: 1.0
            val labelPaint = Paint().apply {
                isAntiAlias = true
                color = c.muted.toArgb()
                textSize = 10.sp.toPx()
            }
            val strongPaint = Paint().apply {
                isAntiAlias = true
                color = c.text2.toArgb()
                textSize = 10.sp.toPx()
                typeface = Typeface.DEFAULT_BOLD
            }

            fun xAt(i: Int): Float {
                if (all.size <= 1) return left + chartW / 2f
                return left + chartW * i.toFloat() / (all.size - 1).toFloat()
            }
            fun yAt(v: Double): Float {
                val ratio = (v / maxY).toFloat().coerceIn(0f, 1f)
                return top + chartH * (1f - ratio)
            }

            // 水平网格与纵轴刻度
            for (i in 0..3) {
                val gy = top + chartH * i / 3f
                drawLine(c.borderSoft, Offset(left, gy), Offset(w - right, gy), strokeWidth = 1.dp.toPx())
                val valAt = maxY * (3 - i) / 3.0
                val txt = if (valAt >= 1000) String.format(Locale.CHINA, "%.0fk", valAt / 1000) else String.format(Locale.CHINA, "%.0f", valAt)
                drawIntoCanvas { canvas ->
                    val tw = labelPaint.measureText(txt)
                    canvas.nativeCanvas.drawText(txt, left - tw - 6.dp.toPx(), gy + 3.dp.toPx(), labelPaint)
                }
            }

            // 折线
            val path = Path()
            points.forEachIndexed { i, p ->
                val px = xAt(i)
                val py = yAt(p.second)
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(
                path = path,
                color = c.accent,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // 当月未汇总的虚线尾段
            if (tail != null) {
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
            drawCircle(c.accent, 3.5.dp.toPx(), Offset(xAt(lastIdx), yAt(points.last().second)))
            drawCircle(c.surface, 1.5.dp.toPx(), Offset(xAt(lastIdx), yAt(points.last().second)))

            // 横轴标签：首、中、末
            val labelIndices = listOf(0, points.size / 2, points.size - 1).distinct()
            labelIndices.forEach { idx ->
                val txt = points.getOrNull(idx)?.first?.takeLast(5) ?: return@forEach
                val px = xAt(idx)
                drawIntoCanvas { canvas ->
                    val tw = labelPaint.measureText(txt)
                    val tx = (px - tw / 2f).coerceIn(left, w - right - tw)
                    canvas.nativeCanvas.drawText(txt, tx, h - 6.dp.toPx(), labelPaint)
                }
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
            if (selected in all.indices) {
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

                val tipDate = Paint().apply {
                    isAntiAlias = true
                    color = c.muted.toArgb()
                    textSize = 10.sp.toPx()
                }
                val tipValue = Paint().apply {
                    isAntiAlias = true
                    color = c.accent.toArgb()
                    textSize = 11.sp.toPx()
                    typeface = Typeface.DEFAULT_BOLD
                }
                val tipSub = Paint().apply {
                    isAntiAlias = true
                    color = c.text2.toArgb()
                    textSize = 10.sp.toPx()
                }
                val padX = 8.dp.toPx()
                val padY = 6.dp.toPx()
                val lineH = 14.sp.toPx()
                val tipW = maxOf(
                    tipDate.measureText(dateTxt),
                    tipValue.measureText(valueTxt),
                    tipSub.measureText(subTxt)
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
                    val firstBaseline = ty + padY - tipDate.fontMetrics.ascent
                    nc.drawText(dateTxt, x, firstBaseline, tipDate)
                    nc.drawText(valueTxt, x, firstBaseline + lineH, tipValue)
                    nc.drawText(subTxt, x, firstBaseline + lineH * 2, tipSub)
                }
            }
        }
    }
}

@Composable
fun BarChart(
    items: List<Pair<String, Double>>,
    unit: String = "",
    maxBars: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier
) {
    val c = LocalMicarColors.current
    val list = remember(items, maxBars) { items.takeLast(maxBars) }
    if (list.isEmpty()) {
        EmptyBox("暂无趋势数据", modifier)
        return
    }
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(c.surface2)
            .padding(6.dp)
    ) {
        val minSlot = 46.dp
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
                val top = 18.dp.toPx()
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
                        if (tw <= slot) {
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
