package com.ldstudio.micarassistant.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ldstudio.micarassistant.core.RegionAssets
import com.ldstudio.micarassistant.core.TimeUtil
import com.ldstudio.micarassistant.domain.GeoUtils
import com.ldstudio.micarassistant.domain.PrivacyMask
import com.ldstudio.micarassistant.domain.RegionFootprint
import com.ldstudio.micarassistant.domain.RegionIndex
import com.ldstudio.micarassistant.domain.ReplayPath
import com.ldstudio.micarassistant.domain.TrackLine
import com.ldstudio.micarassistant.domain.TrackPoint
import com.ldstudio.micarassistant.domain.TrackSpeed
import com.ldstudio.micarassistant.domain.TripDetail
import com.ldstudio.micarassistant.domain.TripsData
import com.ldstudio.micarassistant.ui.components.EmptyBox
import com.ldstudio.micarassistant.ui.components.ErrorBanner
import com.ldstudio.micarassistant.ui.components.FilterChipButton
import com.ldstudio.micarassistant.ui.components.InfoGrid
import com.ldstudio.micarassistant.ui.components.InfoItem
import com.ldstudio.micarassistant.ui.components.InfoTone
import com.ldstudio.micarassistant.ui.components.ListCard
import com.ldstudio.micarassistant.ui.components.ListMaxHeight
import com.ldstudio.micarassistant.ui.components.LoadingBox
import com.ldstudio.micarassistant.ui.components.MicarCard
import com.ldstudio.micarassistant.ui.components.NoteText
import com.ldstudio.micarassistant.ui.components.SecondaryButton
import com.ldstudio.micarassistant.ui.map.ReplayControls
import kotlin.math.roundToInt
import com.ldstudio.micarassistant.ui.components.SegmentItem
import com.ldstudio.micarassistant.ui.components.SegmentedTabs
import com.ldstudio.micarassistant.ui.components.SectionTitle
import com.ldstudio.micarassistant.ui.map.MicarMap
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
fun TripsScreen(state: AppUiState, vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.ensureTrips() }
    // 全部详情加载完后再空闲预热轨迹，进入足迹页即可秒开地图
    LaunchedEffect(state.trips != null, state.tripsDetailsLoadingMore) {
        if (state.trips != null && !state.tripsDetailsLoadingMore) {
            delay(800)
            vm.ensureTripsTracks()
        }
    }
    var subTab by rememberSaveable { mutableStateOf(0) }
    // 从能效页跳转行程时强制回到「行程」子页
    LaunchedEffect(state.tripFocusDate) {
        if (state.tripFocusDate.isNotBlank()) subTab = 0
    }
    Column(modifier = Modifier.fillMaxSize()) {
        if (!state.globalError.isNullOrBlank()) {
            ErrorBanner(
                state.globalError,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        SegmentedTabs(
            tabs = listOf(
                SegmentItem("行程", Icons.Outlined.DirectionsCar),
                SegmentItem("足迹", Icons.Outlined.Place)
            ),
            selected = subTab,
            onSelect = { subTab = it },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
        )
        val data = state.trips
        if (data == null) {
            if (state.tripsLoading) LoadingBox("正在加载行程数据…") else EmptyBox("暂无行程明细，请先同步")
        } else if (subTab == 0) {
            TripsListTab(state = state, vm = vm, data = data)
        } else {
            FootprintTab(state = state, vm = vm, data = data)
        }
    }
}

@Composable
private fun FilterDropdown(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    enabled: Boolean = true
) {
    val c = LocalMicarColors.current
    var expanded by remember { mutableStateOf(false) }
    val active = selected != "all"
    Box {
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (active) c.accentSoft else Color.Transparent)
                .border(1.dp, if (active) c.accent.copy(alpha = 0.55f) else c.border, RoundedCornerShape(10.dp))
                .clickable(enabled = enabled) { expanded = true }
                .padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (!enabled) c.muted.copy(alpha = 0.55f) else if (active) c.accent else c.text,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Outlined.ArrowDropDown,
                contentDescription = null,
                tint = if (!enabled) c.muted.copy(alpha = 0.4f) else if (active) c.accent else c.muted,
                modifier = Modifier.size(18.dp)
            )
        }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = text,
                            color = if (value == selected) c.accent else c.text,
                            fontWeight = if (value == selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    }
                )
            }
        }
    }
}

@Composable
private fun TripsListTab(state: AppUiState, vm: MainViewModel, data: TripsData) {
    val c = LocalMicarColors.current
    val details = data.details
    var mapTouching by remember { mutableStateOf(false) }
    var tripFilter by rememberSaveable { mutableStateOf("all") }
    var distanceKm by rememberSaveable { mutableStateOf(10) }
    var year by rememberSaveable { mutableStateOf("all") }
    var month by rememberSaveable { mutableStateOf("all") }
    var day by rememberSaveable { mutableStateOf("all") }

    val allDays = remember(details) { details.map { it.dayKey }.filter { it.isNotBlank() }.distinct().sortedDescending() }
    val years = remember(allDays) { allDays.map { it.take(4) }.distinct().sortedDescending() }
    val months = remember(allDays, year) {
        allDays.filter { year == "all" || it.startsWith(year) }.map { it.substring(5, 7) }.distinct().sorted()
    }
    val days = remember(allDays, year, month) {
        if (year != "all" && month != "all") allDays.filter { it.startsWith("$year-$month") } else emptyList()
    }

    // 筛选值合法性回退
    LaunchedEffect(years) {
        if (year != "all" && !years.contains(year)) { year = "all"; month = "all"; day = "all" }
    }
    LaunchedEffect(months) {
        if (month != "all" && !months.contains(month)) { month = "all"; day = "all" }
    }
    LaunchedEffect(days) {
        if (day != "all" && !days.contains(day)) day = "all"
    }
    // 从「行程之最」跳转时，把日期筛选对齐到目标行程当天
    LaunchedEffect(state.tripFocusDate) {
        val d = state.tripFocusDate
        if (d.length >= 10) {
            year = d.take(4)
            month = d.substring(5, 7)
            day = d.take(10)
            tripFilter = "all"
            vm.consumeTripFocus()
        }
    }

    val filtered = remember(details, tripFilter, distanceKm, year, month, day) {
        val threshold = distanceKm.toDouble()
        details.filter { d ->
            val dk = d.dayKey
            val okDate = (year == "all" || dk.startsWith(year)) &&
                (month == "all" || dk.substring(5, 7) == month) &&
                (day == "all" || dk == day)
            val okType = when (tripFilter) {
                "long" -> d.km >= threshold
                "short" -> d.km < threshold
                else -> true
            }
            okDate && okType
        }
    }

    val focusPending = state.tripFocusDate.isNotBlank()
    val selectedId = remember(state.selectedTripId, filtered, details, focusPending) {
        val want = state.selectedTripId
        when {
            // 跳转定位期间筛选尚未切换，目标行程仍应保持选中
            want.isNotBlank() && focusPending && details.any { it.tripId == want } -> want
            filtered.any { it.tripId == want } -> want
            else -> filtered.firstOrNull()?.tripId ?: ""
        }
    }
    val selectedDetail = details.find { it.tripId == selectedId }
    LaunchedEffect(selectedId) {
        if (selectedId.isNotBlank() && state.selectedTripData?.detail?.tripId != selectedId && !state.selectedTripLoading) {
            vm.selectTrip(selectedId)
        }
    }

    // 选中行程轨迹（优先全量轨迹）
    val fullTrack = state.selectedTripData?.takeIf { it.detail?.tripId == selectedId }?.fullTrack ?: emptyList()
    val trackPts = remember(fullTrack, data.tracks, selectedId) {
        if (fullTrack.isNotEmpty()) fullTrack else data.tracks[selectedId] ?: emptyList()
    }
    val displayPts = remember(trackPts) { limitTrackForMap(trackPts, 4000) }
    val lines = remember(displayPts, selectedId, selectedDetail?.startLocation, selectedDetail?.endLocation) {
        if (displayPts.isNotEmpty()) {
            listOf(
                TrackLine(
                    tripId = selectedId,
                    points = displayPts,
                    start = displayPts.first(),
                    end = displayPts.last(),
                    startLabel = selectedDetail?.startLocation ?: "",
                    endLabel = selectedDetail?.endLocation ?: "",
                    selected = true,
                    weight = 3f,
                    opacity = 1f
                )
            )
        } else emptyList()
    }

    val totalKm = filtered.sumOf { it.km }
    val totalMin = filtered.sumOf { it.minutes }
    val avgSpeed = if (totalMin > 0) totalKm / (totalMin / 60.0) else 0.0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = !mapTouching
    ) {
        item {
            MicarCard(modifier = Modifier.fillMaxWidth(), padding = 11.dp) {
                SectionTitle("筛选行程")
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterDropdown(
                        label = if (year == "all") "全部年份" else "${year}年",
                        options = listOf("all" to "全部年份") + years.map { it to "${it}年" },
                        selected = year,
                        onSelect = { year = it; month = "all"; day = "all" }
                    )
                    FilterDropdown(
                        label = if (month == "all") "全部月份" else "${month}月",
                        options = listOf("all" to "全部月份") + months.map { it to "${it}月" },
                        selected = month,
                        onSelect = { month = it; day = "all" },
                        enabled = months.isNotEmpty()
                    )
                    FilterDropdown(
                        label = if (day == "all") "全部日期" else day.takeLast(5),
                        options = listOf("all" to "全部日期") + days.map { it to it.takeLast(5) },
                        selected = day,
                        onSelect = { day = it },
                        enabled = days.isNotEmpty()
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChipButton("全部行程", tripFilter == "all", { tripFilter = "all" })
                    FilterChipButton("长途 ≥${distanceKm}km", tripFilter == "long", { tripFilter = "long" })
                    FilterChipButton("短途 <${distanceKm}km", tripFilter == "short", { tripFilter = "short" })
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "距离",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.muted
                    )
                    Spacer(Modifier.width(4.dp))
                    DistanceSlider(
                        value = distanceKm,
                        min = DIST_MIN_KM,
                        max = DIST_MAX_KM,
                        step = DIST_STEP_KM,
                        onChange = { v ->
                            distanceKm = v
                            // 直接拖动滑块时自动进入「长途 ≥」筛选，无需再点选
                            if (tripFilter == "all") tripFilter = "long"
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${distanceKm} km",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (tripFilter == "all") c.text2 else c.accent,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(52.dp),
                        maxLines = 1
                    )
                }
            }
        }
        item {
            MicarCard(modifier = Modifier.fillMaxWidth(), padding = 11.dp) {
                SectionTitle("行程统计", meta = "随筛选更新")
                Spacer(Modifier.height(8.dp))
                InfoGrid(
                    listOf(
                        InfoItem("行程总数", filtered.size.toString(), unit = "次", tone = InfoTone.Data),
                        InfoItem("总里程", fmtNum(totalKm, 1), unit = "km", tone = InfoTone.Data),
                        InfoItem("总时长", fmtNum(totalMin / 60.0, 1), unit = "小时", tone = InfoTone.Data),
                        InfoItem("平均速度", fmtNum(avgSpeed, 0), unit = "km/h", tone = InfoTone.Data)
                    )
                )
            }
        }
        item {
            TripMapCard(
                state = state,
                selectedId = selectedId,
                lines = lines,
                trackPts = trackPts,
                onTouchActive = { mapTouching = it }
            )
        }
        item {
            ListCard(
                title = "行程列表",
                meta = "共 ${filtered.size} 条" + if (filtered.size > 4) "，上下滑动查看" else ""
            ) {
                if (filtered.isEmpty()) {
                    NoteText(if (details.isEmpty()) "暂无行程明细，请先同步" else "当前筛选范围内暂无行程")
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = ListMaxHeight),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(filtered, key = { "trip-${it.tripId}" }) { trip ->
                            TripCard(
                                trip = trip,
                                selected = trip.tripId == selectedId,
                                privacyMode = state.settings.privacyMode,
                                onClick = { vm.selectTrip(trip.tripId) }
                            )
                        }
                    }
                }
            }
        }
        if (state.tripsDetailsLoadingMore) {
            item {
                Text(
                    text = "正在加载更多行程…",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }
        }
        item {
            NoteText("共 ${filtered.size} 条行程；接口保留最近 365 天，更早可导入备份查看。")
            Spacer(Modifier.height(8.dp))
        }
    }
}

private const val DIST_MIN_KM = 5
private const val DIST_MAX_KM = 500
private const val DIST_STEP_KM = 5

/** 紧致距离滑块：拖动/点击轨道按步长取值，样式与卡片内嵌控件一致 */
@Composable
private fun DistanceSlider(
    value: Int,
    min: Int,
    max: Int,
    step: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMicarColors.current
    val density = LocalDensity.current
    val padPx = with(density) { 8.dp.toPx() }
    var widthPx by remember { mutableIntStateOf(1) }
    val latestOnChange by rememberUpdatedState(onChange)
    fun valueAt(x: Float): Int {
        val usable = (widthPx - padPx * 2f).coerceAtLeast(1f)
        val ratio = ((x - padPx) / usable).coerceIn(0f, 1f)
        val raw = min + ratio * (max - min)
        return (Math.round(raw / step) * step).coerceIn(min, max)
    }
    Box(
        modifier = modifier
            .height(30.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(min, max, step, widthPx) {
                detectTapGestures { offset -> latestOnChange(valueAt(offset.x)) }
            }
            .pointerInput(min, max, step, widthPx) {
                detectDragGestures { change, _ ->
                    change.consume()
                    latestOnChange(valueAt(change.position.x))
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val trackH = 4.dp.toPx()
            val left = 8.dp.toPx()
            val right = size.width - 8.dp.toPx()
            val usable = (right - left).coerceAtLeast(1f)
            val ratio = ((value - min).toFloat() / (max - min)).coerceIn(0f, 1f)
            val cx = left + usable * ratio
            val radius = 7.dp.toPx()
            drawRoundRect(
                color = c.surface3,
                topLeft = Offset(left, cy - trackH / 2f),
                size = Size(usable, trackH),
                cornerRadius = CornerRadius(trackH / 2f)
            )
            drawRoundRect(
                color = c.accent,
                topLeft = Offset(left, cy - trackH / 2f),
                size = Size((cx - left).coerceAtLeast(0f), trackH),
                cornerRadius = CornerRadius(trackH / 2f)
            )
            drawCircle(color = c.surface, radius = radius + 2.dp.toPx(), center = Offset(cx, cy))
            drawCircle(color = c.accent, radius = radius, center = Offset(cx, cy))
        }
    }
}

@Composable
private fun TripCard(trip: TripDetail, selected: Boolean, privacyMode: Boolean, onClick: () -> Unit) {
    val c = LocalMicarColors.current
    val startText = if (privacyMode) PrivacyMask.address(trip.startLocation) else trip.startLocation
    val endText = if (privacyMode) PrivacyMask.address(trip.endLocation) else trip.endLocation
    val shape = RoundedCornerShape(20.dp)
    var expanded by rememberSaveable(trip.tripId) { mutableStateOf(false) }
    val avgSpeed = trip.avgSpeed ?: if (trip.minutes > 0) trip.km / (trip.minutes / 60.0) else null
    val hasEnergy = trip.energyPerformance.isNotEmpty()
    val hasDriving = trip.drivingPerformance.isNotEmpty()
    MicarCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.border(1.5.dp, c.accent, shape) else Modifier),
        padding = 11.dp,
        onClick = onClick
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = TimeUtil.formatDay(trip.dayKey),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${TimeUtil.hourMinute(trip.startTimeRaw)} - ${TimeUtil.hourMinute(trip.endTimeRaw)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${fmtNum(trip.km, 1)} km",
                style = MaterialTheme.typography.titleLarge,
                color = c.data,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .width(8.dp)
                    .height(8.dp)
                    .border(2.dp, c.start, RoundedCornerShape(4.dp))
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = startText.ifBlank { "—" },
                style = MaterialTheme.typography.bodyMedium,
                color = c.text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .width(8.dp)
                    .height(8.dp)
                    .border(2.dp, c.end, RoundedCornerShape(4.dp))
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = endText.ifBlank { "—" },
                style = MaterialTheme.typography.bodyMedium,
                color = c.text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(10.dp))
        // 每张行程卡片直接展示指标：用时、平均车速、最高车速、能耗；NOA 里程为空（≤0）时隐藏该项
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MiniMetric("用时", fmtDurationCompact(trip.durationMs), "", Modifier.weight(1f))
            MiniMetric("均速", fmtNum(avgSpeed, 0), "km/h", Modifier.weight(1.2f))
            MiniMetric("最高", fmtNum(trip.maxSpeed, 0), "km/h", Modifier.weight(1.2f))
            MiniMetric("能耗", fmtNum(trip.energyConsumption, 1), "kWh", Modifier.weight(1.25f))
            if (trip.noaKm > 0.0) {
                MiniMetric(
                    label = "NOA",
                    value = fmtNum(trip.noaKm, 1),
                    unit = "km",
                    modifier = Modifier.weight(1.05f)
                )
            }
        }
        if (hasEnergy || hasDriving) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    PerfChipsRow(
                        title = "能耗",
                        items = if (hasEnergy) trip.energyPerformance.map { "${it.item} ${it.score}%" } else listOf("—")
                    )
                    if (expanded && hasDriving) {
                        Spacer(Modifier.height(6.dp))
                        PerfChipsRow(
                            title = "评分",
                            items = trip.drivingPerformance.map { "${it.item} ${it.score}" }
                        )
                    }
                }
                if (hasDriving) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .border(1.dp, if (expanded) c.accent else c.border, CircleShape)
                            .clickable { expanded = !expanded },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                            contentDescription = if (expanded) "收起评分" else "展开评分",
                            tint = if (expanded) c.accent else c.muted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/** 卡片内紧凑时长：14分 / 1时20分 */
private fun fmtDurationCompact(ms: Double?): String {
    if (ms == null) return "—"
    val min = ms / 60000.0
    return when {
        min < 1.0 -> "<1分"
        min >= 60.0 -> {
            val h = (min / 60.0).toInt()
            val m = (min - h * 60.0).toInt()
            if (m > 0) "${h}时${m}分" else "${h}时"
        }
        else -> fmtNum(min, 0) + "分"
    }
}

@Composable
private fun MiniMetric(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    val c = LocalMicarColors.current
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
            color = c.muted,
            maxLines = 1
        )
        Spacer(Modifier.height(1.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = c.text,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            if (unit.isNotBlank()) {
                Spacer(Modifier.width(2.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 12.sp),
                    color = c.muted,
                    maxLines = 1
                )
            }
        }
    }
}

private fun limitTrackForMap(points: List<TrackPoint>, maxPoints: Int): List<TrackPoint> {
    if (points.size <= maxPoints || maxPoints < 2) return points
    val out = ArrayList<TrackPoint>(maxPoints)
    val step = (points.size - 1).toDouble() / (maxPoints - 1).toDouble()
    for (i in 0 until maxPoints) {
        out.add(points[(i * step).toInt().coerceIn(0, points.lastIndex)])
    }
    if (out.last() != points.last()) out[out.lastIndex] = points.last()
    return out
}

/** 轨迹速度色带图例：通畅（亮绿）→ 拥堵（深红），并标注归一化基准最高速度 */
@Composable
private fun SpeedLegend(speedTrack: TrackSpeed.SpeedTrack) {
    val c = LocalMicarColors.current
    val maxText = if (speedTrack.cappedAtMax) {
        "最高 120 km/h（封顶）"
    } else {
        "最高 ${speedTrack.maxKmh.roundToInt()} km/h"
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("通畅", style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Brush.horizontalGradient(TrackSpeed.legendColors.map { Color(it) }))
        )
        Text("拥堵", style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1)
        Text(
            maxText,
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            maxLines = 1
        )
    }
}

@Composable
private fun TripMapCard(
    state: AppUiState,
    selectedId: String,
    lines: List<TrackLine>,
    trackPts: List<TrackPoint>,
    onTouchActive: (Boolean) -> Unit
) {
    val c = LocalMicarColors.current
    val replayPath = remember(trackPts) { ReplayPath.build(trackPts) }
    val speedTrack = remember(trackPts) { TrackSpeed.build(trackPts) }
    var playing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var replayNonce by remember { mutableIntStateOf(0) }
    var ended by remember { mutableStateOf(false) }

    LaunchedEffect(selectedId, replayPath) {
        playing = false
        progress = 0f
        ended = false
    }
    LaunchedEffect(state.settings.mapEnabled, state.settings.replayEnabled) {
        if (!state.settings.mapEnabled || !state.settings.replayEnabled) playing = false
    }
    LaunchedEffect(playing, replayNonce) {
        if (!playing) return@LaunchedEffect
        val path = replayPath
        if (path == null || path.size < 2) {
            playing = false
            return@LaunchedEffect
        }
        ended = false
        val duration = (path.size * 120L).coerceIn(4000L, 20000L)
        val base = progress.coerceIn(0f, 0.999f)
        val start = SystemClock.elapsedRealtime()
        while (isActive && playing) {
            delay(33)
            val elapsed = SystemClock.elapsedRealtime() - start
            val next = base + elapsed.toFloat() / duration.toFloat()
            progress = next.coerceAtMost(1f)
            if (progress >= 1f) {
                playing = false
                ended = true
                break
            }
        }
    }
    val canReplay = replayPath != null && replayPath.size >= 2
    val replayEnabled = state.settings.mapEnabled && state.settings.replayEnabled && canReplay
    val showMarker = replayEnabled && (playing || progress > 0f)
    val replayPoint = if (showMarker) replayPath?.pointAt(progress) else null
    val replaySpeed = if (showMarker) replayPath?.speedAt(progress) else null
    // 回放控制（播放/暂停、重播）放入地图控制栏左侧，嵌入与全屏地图均可操作
    val replayControls = if (replayEnabled) {
        ReplayControls(
            playing = playing,
            onToggle = {
                if (playing) {
                    playing = false
                } else {
                    if (ended || progress >= 1f) {
                        progress = 0f
                        ended = false
                    }
                    replayNonce++
                    playing = true
                }
            },
            onRestart = {
                progress = 0f
                ended = false
                replayNonce++
                playing = true
            }
        )
    } else null

    MicarCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(
            "行程轨迹地图",
            meta = if (state.settings.mapEnabled) {
                if (state.settings.mapProvider == "amap" && state.settings.amapKey.isNotBlank() && state.settings.amapPrivacyAgreed) "高德官方 SDK" else "高德公开瓦片"
            } else "已关闭"
        )
        Spacer(Modifier.height(8.dp))
        MicarMap(
            lines = lines,
            mapEnabled = state.settings.mapEnabled,
            mapProvider = state.settings.mapProvider,
            amapKey = state.settings.amapKey,
            amapPrivacyAgreed = state.settings.amapPrivacyAgreed,
            privacyMode = state.settings.privacyMode,
            replayPoint = replayPoint,
            replaySpeed = replaySpeed,
            replayControls = replayControls,
            height = 240,
            onTouchActive = onTouchActive
        )
        if (state.settings.mapEnabled && state.settings.mapProvider == "amap" &&
            (state.settings.amapKey.isBlank() || !state.settings.amapPrivacyAgreed)
        ) {
            Spacer(Modifier.height(6.dp))
            NoteText("未配置高德 Key，已使用公开瓦片。")
        }
        if (state.settings.mapEnabled && speedTrack != null) {
            Spacer(Modifier.height(6.dp))
            SpeedLegend(speedTrack = speedTrack)
        }
    }
}

@Composable
private fun PerfChipsRow(title: String, items: List<String>) {
    val c = LocalMicarColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            maxLines = 1,
            modifier = Modifier.width(44.dp)
        )
        Spacer(Modifier.width(2.dp))
        // 4 项以内均分铺满可用宽度，消除芯片与右侧展开按钮之间的大片空白；更多项才横向滚动
        val chips: @Composable (Modifier) -> Unit = { rowModifier ->
            Row(
                modifier = rowModifier,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items.forEach { item ->
                    Text(
                        text = item,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = c.text2,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .then(if (items.size <= 4) Modifier.weight(1f) else Modifier)
                            .border(1.dp, c.border, RoundedCornerShape(8.dp))
                            .padding(horizontal = 5.dp, vertical = 4.dp)
                    )
                }
            }
        }
        if (items.size <= 4) {
            chips(Modifier.weight(1f))
        } else {
            chips(Modifier.weight(1f).horizontalScroll(rememberScrollState()))
        }
    }
}

@Composable
private fun FootprintDayRow(
    day: String,
    group: List<TripDetail>,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val c = LocalMicarColors.current
    val gKm = group.sumOf { it.km }
    val gMin = group.sumOf { it.minutes }
    val gAvg = if (gMin > 0) gKm / (gMin / 60.0) else 0.0
    val gMax = group.maxOfOrNull { it.maxSpeed ?: 0.0 } ?: 0.0
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = c.accent,
                uncheckedColor = c.border,
                checkmarkColor = c.accentInk
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "${TimeUtil.formatDay(day)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.text,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${fmtNum(gKm, 1)} km",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.data,
                    maxLines = 1
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "${group.size} 次行程",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "均速 ${fmtNum(gAvg, 1)} km/h",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "最高 ${fmtNum(gMax, 0)} km/h",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun FootprintTab(state: AppUiState, vm: MainViewModel, data: TripsData) {
    val c = LocalMicarColors.current
    val details = data.details
    // 足迹地图需要完整轨迹点（先在完整点上计算速度再抽稀着色）：进入足迹页时按需加载（行程页空闲预热命中后此处直接复用）
    LaunchedEffect(Unit) { vm.ensureTripsTracks() }
    var mapTouching by remember { mutableStateOf(false) }
    var year by rememberSaveable { mutableStateOf("all") }
    var month by rememberSaveable { mutableStateOf("all") }
    var day by rememberSaveable { mutableStateOf("all") }

    val dayGroups = remember(details) {
        details.filter { it.dayKey.isNotBlank() }.groupBy { it.dayKey }
    }
    val allDays = remember(dayGroups) { dayGroups.keys.sortedDescending() }
    val years = remember(allDays) { allDays.map { it.take(4) }.distinct().sortedDescending() }
    val months = remember(allDays, year) {
        allDays.filter { year == "all" || it.startsWith(year) }.map { it.substring(5, 7) }.distinct().sorted()
    }
    val days = remember(allDays, year, month) {
        if (year != "all" && month != "all") allDays.filter { it.startsWith("$year-$month") } else emptyList()
    }
    LaunchedEffect(years) {
        if (year != "all" && !years.contains(year)) { year = "all"; month = "all"; day = "all" }
    }
    LaunchedEffect(months) {
        if (month != "all" && !months.contains(month)) { month = "all"; day = "all" }
    }
    LaunchedEffect(days) {
        if (day != "all" && !days.contains(day)) day = "all"
    }

    val filteredDays = remember(allDays, year, month, day) {
        allDays.filter { d ->
            (year == "all" || d.startsWith(year)) &&
                (month == "all" || d.substring(5, 7) == month) &&
                (day == "all" || d == day)
        }
    }
    // 首次进入即默认全选，避免第一帧轨迹为空导致地图停在空白状态
    var selectedDays by remember(year, month, day, allDays) {
        mutableStateOf(filteredDays.toSet())
    }
    val effectiveSelected = selectedDays
    val selectedDetails = effectiveSelected.flatMap { dayGroups[it] ?: emptyList() }
    val tracks = remember(data, effectiveSelected) {
        GeoUtils.buildTrackLines(details, data.tracks, days = effectiveSelected)
    }
    val km = selectedDetails.sumOf { it.km }
    val hours = selectedDetails.sumOf { it.minutes } / 60.0
    val avg = if (hours > 0) km / hours else 0.0
    val maxSpd = selectedDetails.maxOfOrNull { it.maxSpeed ?: 0.0 } ?: 0.0
    val usedDays = selectedDetails.map { it.dayKey }.filter { it.isNotBlank() }.distinct().size
    val places = remember(selectedDetails) {
        val m = LinkedHashMap<String, Int>()
        for (d in selectedDetails) {
            for (p in listOf(d.startLocation, d.endLocation)) {
                if (p.isNotBlank()) m[p] = (m[p] ?: 0) + 1
            }
        }
        m.entries.sortedByDescending { it.value }
    }
    val dayScroll = rememberScrollState()
    val placesScroll = rememberScrollState()

    // 足迹地图视图：0=路线（默认），1=区域（按行政区划点亮到区/县）
    val context = LocalContext.current
    var mapMode by rememberSaveable { mutableStateOf(0) }
    var regionIndex by remember { mutableStateOf<RegionIndex?>(null) }
    var regionLoadFailed by remember { mutableStateOf(false) }
    var regionFootprint by remember { mutableStateOf(RegionFootprint.EMPTY) }
    var regionComputing by remember { mutableStateOf(false) }
    LaunchedEffect(mapMode) {
        if (mapMode == 1 && regionIndex == null && !regionLoadFailed) {
            val loaded = withContext(Dispatchers.IO) { RegionAssets.load(context) }
            regionIndex = loaded
            regionLoadFailed = loaded == null
        }
    }
    LaunchedEffect(mapMode, regionIndex, tracks) {
        if (mapMode != 1) return@LaunchedEffect
        val idx = regionIndex ?: return@LaunchedEffect
        regionComputing = true
        regionFootprint = withContext(Dispatchers.Default) { idx.footprint(tracks) }
        regionComputing = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = !mapTouching
    ) {
        item {
            MicarCard(modifier = Modifier.fillMaxWidth(), padding = 11.dp) {
                SectionTitle("筛选行程")
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterDropdown(
                        label = if (year == "all") "全部年份" else "${year}年",
                        options = listOf("all" to "全部年份") + years.map { it to "${it}年" },
                        selected = year,
                        onSelect = { year = it; month = "all"; day = "all" }
                    )
                    FilterDropdown(
                        label = if (month == "all") "全部月份" else "${month}月",
                        options = listOf("all" to "全部月份") + months.map { it to "${it}月" },
                        selected = month,
                        onSelect = { month = it; day = "all" },
                        enabled = months.isNotEmpty()
                    )
                    FilterDropdown(
                        label = if (day == "all") "全部日期" else day.takeLast(5),
                        options = listOf("all" to "全部日期") + days.map { it to it.takeLast(5) },
                        selected = day,
                        onSelect = { day = it },
                        enabled = days.isNotEmpty()
                    )
                }
            }
        }
        item {
            MicarCard(modifier = Modifier.fillMaxWidth(), padding = 11.dp) {
                SectionTitle("行程统计", meta = "随筛选更新")
                Spacer(Modifier.height(8.dp))
                InfoGrid(
                    listOf(
                        InfoItem("行程总里程", fmtNum(km, 1), unit = "km", tone = InfoTone.Data),
                        InfoItem("行程总时长", fmtNum(hours, 1), unit = "h", tone = InfoTone.Data),
                        InfoItem("平均速度", fmtNum(avg, 1), unit = "km/h", tone = InfoTone.Data),
                        InfoItem("最高速度", fmtNum(maxSpd, 0), unit = "km/h", tone = InfoTone.Data),
                        InfoItem("行程次数", selectedDetails.size.toString(), unit = "次", tone = InfoTone.Data),
                        InfoItem("用车天数", usedDays.toString(), unit = "天", tone = InfoTone.Data)
                    )
                )
            }
        }
        // 地图放在每日行程列表上方，进入足迹页即可看到
        item {
            val regionMode = mapMode == 1
            val mapMeta = when {
                !state.settings.mapEnabled -> "已关闭"
                regionMode -> when {
                    regionComputing -> "正在计算…"
                    regionLoadFailed -> "区域数据不可用"
                    else -> regionFootprint.summary()
                }
                state.tripsTracksLoading && data.tracks.isEmpty() -> "正在加载轨迹…"
                else -> "已选 ${effectiveSelected.size} 天，${tracks.size} 条轨迹"
            }
            MicarCard(modifier = Modifier.fillMaxWidth(), padding = 11.dp) {
                SectionTitle("足迹地图", meta = mapMeta)
                Spacer(Modifier.height(8.dp))
                SegmentedTabs(
                    tabs = listOf(SegmentItem("路线"), SegmentItem("区域")),
                    selected = mapMode,
                    onSelect = { mapMode = it },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                MicarMap(
                    lines = if (regionMode) emptyList() else tracks,
                    regionFootprint = if (regionMode) regionFootprint else null,
                    mapEnabled = state.settings.mapEnabled,
                    mapProvider = state.settings.mapProvider,
                    amapKey = state.settings.amapKey,
                    amapPrivacyAgreed = state.settings.amapPrivacyAgreed,
                    privacyMode = state.settings.privacyMode,
                    height = 240,
                    onTouchActive = { mapTouching = it }
                )
                if (regionMode && state.settings.mapEnabled) {
                    Spacer(Modifier.height(6.dp))
                    NoteText(
                        if (regionLoadFailed) {
                            "区划数据加载失败，请重新进入重试。"
                        } else {
                            "随缩放由浅到深点亮省 → 市 → 区县。"
                        }
                    )
                }
            }
        }
        if (filteredDays.isEmpty()) {
            item { EmptyBox("当前筛选范围内暂无行程") }
        } else {
            item {
                MicarCard(modifier = Modifier.fillMaxWidth(), padding = 11.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("每日行程", style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1)
                            Text(
                                "共 ${filteredDays.size} 天" + if (filteredDays.size > 5) "，上下滑动查看" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "全选",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.accent,
                                maxLines = 1,
                                modifier = Modifier.clickable { selectedDays = filteredDays.toSet() }
                            )
                            Text(
                                "反选",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.accent,
                                maxLines = 1,
                                modifier = Modifier.clickable {
                                    selectedDays = filteredDays.filter { !effectiveSelected.contains(it) }.toSet()
                                }
                            )
                            Text(
                                "取消",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.accent,
                                maxLines = 1,
                                modifier = Modifier.clickable { selectedDays = emptySet() }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = ListMaxHeight)
                            .verticalScroll(dayScroll)
                    ) {
                        filteredDays.forEachIndexed { idx, d ->
                            FootprintDayRow(
                                day = d,
                                group = dayGroups[d] ?: emptyList(),
                                checked = effectiveSelected.contains(d),
                                onCheckedChange = { on ->
                                    selectedDays = if (on) effectiveSelected + d else effectiveSelected - d
                                }
                            )
                            if (idx < filteredDays.lastIndex) {
                                HorizontalDivider(color = c.borderSoft)
                            }
                        }
                    }
                }
            }
        }
        item {
            ListCard(
                title = "常去地点",
                meta = if (places.isNotEmpty()) "共 ${places.size} 处" + if (places.size > 5) "，上下滑动查看" else "" else null
            ) {
                if (places.isEmpty()) {
                    NoteText("暂无地点数据")
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = ListMaxHeight)
                            .verticalScroll(placesScroll)
                    ) {
                        places.forEachIndexed { idx, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.muted,
                                    modifier = Modifier.width(22.dp),
                                    maxLines = 1
                                )
                                Text(
                                    text = if (state.settings.privacyMode) PrivacyMask.address(entry.key) else entry.key,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = c.text2,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${entry.value} 次",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = c.text,
                                    maxLines = 1
                                )
                            }
                            if (idx < places.lastIndex) {
                                HorizontalDivider(color = c.borderSoft)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(6.dp)) }
    }
}
