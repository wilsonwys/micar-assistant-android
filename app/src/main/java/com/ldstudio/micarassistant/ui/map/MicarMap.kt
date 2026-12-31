package com.ldstudio.micarassistant.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.compose.runtime.MutableState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.MapView as AMapView
import com.amap.api.maps.MapsInitializer
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.CameraPosition
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.Marker as AMapMarker
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.Polygon as AMapPolygon
import com.amap.api.maps.model.PolygonOptions
import com.amap.api.maps.model.PolylineOptions
import com.ldstudio.micarassistant.domain.PrivacyMask
import com.ldstudio.micarassistant.domain.RegionFootprint
import com.ldstudio.micarassistant.domain.RegionShape
import com.ldstudio.micarassistant.domain.TrackLine
import com.ldstudio.micarassistant.domain.TrackSpeed
import com.ldstudio.micarassistant.domain.TrackPoint
import com.ldstudio.micarassistant.ui.components.PanelShape
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import kotlinx.coroutines.delay
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.MapTileProviderBase
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.Projection
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView as OsmMapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

class AMapPublicTileSource : OnlineTileSourceBase(
    "高德公开瓦片",
    1,
    18,
    256,
    "",
    arrayOf("https://webrd0{s}.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x={x}&y={y}&z={z}")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        val sub = ((x + y) % 4 + 4) % 4 + 1
        return baseUrl
            .replace("{s}", sub.toString())
            .replace("{x}", x.toString())
            .replace("{y}", y.toString())
            .replace("{z}", z.toString())
    }
}

/** 高德公开路网瓦片（不含地名注记）：用于停车地图卡片的静态缩略图；scl=2 返回 2 倍分辨率瓦片 */
class AMapRoadNoLabelTileSource : OnlineTileSourceBase(
    "高德公开路网（无注记）",
    1,
    18,
    512,
    "",
    arrayOf("https://wprd0{s}.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scl=2&style=7&x={x}&y={y}&z={z}")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        val sub = ((x + y) % 4 + 4) % 4 + 1
        return baseUrl
            .replace("{s}", sub.toString())
            .replace("{x}", x.toString())
            .replace("{y}", y.toString())
            .replace("{z}", z.toString())
    }
}

/**
 * 深色主题下的瓦片滤镜：只反转亮度、保留色相与色度，再叠加冷色调偏移。
 * 公式 out = 272 - L + 0.6 * (rgb - L) + tint（L 为亮度），因此：
 * 陆地/道路压成蓝黑底、水域保持深蓝、绿地保持暗绿、POI 保留彩色，而深色文字自动反转为浅灰。
 * 不修改瓦片位图本身，仅在绘制时通过 ColorMatrixColorFilter 着色，不影响分辨率、缩放与瓦片缓存。
 */
private val DARK_TILE_MATRIX = ColorMatrix().apply {
    set(
        floatArrayOf(
            0.1216f, -0.9392f, -0.1824f, 0f, 268f,
            -0.4784f, -0.3392f, -0.1824f, 0f, 272f,
            -0.4784f, -0.9392f, 0.4176f, 0f, 282f,
            0f, 0f, 0f, 1f, 0f
        )
    )
}

/** 可随主题切换滤镜的 osmdroid 瓦片图层 */
private class TintedTilesOverlay(
    provider: MapTileProviderBase,
    context: Context,
    dark: Boolean
) : TilesOverlay(provider, context) {
    @Volatile
    private var darkMode: Boolean = dark
    private val filterPaint = Paint().apply {
        colorFilter = ColorMatrixColorFilter(DARK_TILE_MATRIX)
    }

    fun setDarkMode(value: Boolean) {
        darkMode = value
    }

    override fun draw(canvas: Canvas, projection: Projection) {
        if (!darkMode) {
            super.draw(canvas, projection)
            return
        }
        val layer = canvas.saveLayer(null, filterPaint)
        try {
            super.draw(canvas, projection)
        } finally {
            canvas.restoreToCount(layer)
        }
    }
}

/**
 * 双击缩放增强手势：
 * - 双击后抬手：放大一级（与系统地图一致）；
 * - 双击后按住不松手：上滑放大、下滑缩小（每 80dp 缩放一级）。
 * 通过 dispatchTouchEvent 提前消费双击后的触摸事件，避免与地图库自带双击放大重复触发。
 */
private class DoubleTapZoomController(
    context: Context,
    private val zoomIn: () -> Unit,
    private val currentZoom: () -> Double,
    private val setZoom: (Double) -> Unit,
    private val minZoom: () -> Double,
    private val maxZoom: () -> Double
) {
    private val density = context.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var active = false
    private var startY = 0f
    private var baseZoom = 0.0
    private var moved = false
    private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            active = true
            startY = e.y
            baseZoom = currentZoom()
            moved = false
            return true
        }
    })

    fun onTouchEvent(ev: MotionEvent): Boolean {
        detector.onTouchEvent(ev)
        if (!active) return false
        when (ev.actionMasked) {
            // 触发双击的第二次 DOWN 必须在此消费，不能传给地图库，否则地图库自带的双击放大先执行一次；
            // 此时手指尚未离开屏幕，不放大，只有抬手（未滑动）才放大一级。
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_MOVE -> {
                val dy = startY - ev.y
                if (abs(dy) > touchSlop) moved = true
                if (moved) {
                    val target = (baseZoom + dy / (80f * density)).coerceIn(minZoom(), maxZoom())
                    setZoom(target)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) zoomIn()
                active = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                active = false
                return true
            }
        }
        return false
    }
}

private class ZoomGestureOsmMapView(context: Context) : OsmMapView(context) {
    private val zoomController = DoubleTapZoomController(
        context = context,
        zoomIn = {
            runCatching {
                controller.setZoom((zoomLevelDouble + 1.0).coerceIn(minZoomLevel, maxZoomLevel))
            }
        },
        currentZoom = { zoomLevelDouble },
        setZoom = { z -> runCatching { controller.setZoom(z) } },
        minZoom = { minZoomLevel },
        maxZoom = { maxZoomLevel }
    )

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (zoomController.onTouchEvent(ev)) return true
        return super.dispatchTouchEvent(ev)
    }
}

private class ZoomGestureAMapView(context: Context) : AMapView(context) {
    private val zoomController = DoubleTapZoomController(
        context = context,
        zoomIn = {
            runCatching {
                val map = map ?: return@runCatching
                val zoom = (map.cameraPosition.zoom + 1f).coerceIn(3f, 20f)
                map.moveCamera(CameraUpdateFactory.zoomTo(zoom))
            }
        },
        currentZoom = { runCatching { map.cameraPosition.zoom.toDouble() }.getOrDefault(14.0) },
        setZoom = { z -> runCatching { map?.moveCamera(CameraUpdateFactory.zoomTo(z.toFloat())) } },
        minZoom = { 3.0 },
        maxZoom = { 20.0 }
    )

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (zoomController.onTouchEvent(ev)) return true
        return super.dispatchTouchEvent(ev)
    }
}

private fun initOsmConfig(context: Context) {
    runCatching {
        val config = Configuration.getInstance()
        val base = File(context.filesDir, "osmdroid")
        val tiles = File(base, "tiles")
        base.mkdirs()
        tiles.mkdirs()
        config.load(context, context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        config.osmdroidBasePath = base
        config.osmdroidTileCache = tiles
        config.userAgentValue = "MicarAssistant/1.0 (Android)"
    }
}

/**
 * 生成带白边的圆点图标位图。
 * 注意：osmdroid 的 Marker 依赖 Drawable 的固有宽高，GradientDrawable 固有尺寸为 -1 会导致点不可见，
 * 因此统一用 Bitmap 绘制，osmdroid 与高德 SDK 共用。
 */
/** 起点/终点小圆点直径（dp） */
private const val ENDPOINT_DOT_DP = 8

private fun dotBitmap(context: Context, colorHex: String, sizeDp: Int): Bitmap {
    val density = context.resources.displayMetrics.density
    val size = (sizeDp * density).roundToInt().coerceAtLeast(8)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val center = size / 2f
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = AndroidColor.parseColor(colorHex)
    }
    val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = AndroidColor.argb(60, 0, 0, 0)
    }
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = AndroidColor.WHITE
        // 白边随圆点尺寸等比缩放，小圆点不会被描边盖住
        strokeWidth = (sizeDp * 0.14f).coerceIn(0.6f, 3f) * density
    }
    val radius = center - ring.strokeWidth / 2f
    canvas.drawCircle(center, center + ring.strokeWidth * 0.6f, radius, shade)
    canvas.drawCircle(center, center, radius, fill)
    canvas.drawCircle(center, center, radius, ring)
    return bmp
}

/** 车辆位置图标：蓝底白边导航箭头（与我的位置图标风格统一） */
private fun carMarkerBitmap(context: Context, sizeDp: Int = 30): Bitmap {
    val density = context.resources.displayMetrics.density
    val size = (sizeDp * density).roundToInt().coerceAtLeast(16)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val c = size / 2f
    val path = Path().apply {
        val top = size * 0.10f
        val bottom = size * 0.90f
        val halfW = size * 0.33f
        val notch = size * 0.18f
        moveTo(c, top)
        lineTo(c + halfW, bottom)
        lineTo(c, bottom - notch)
        lineTo(c - halfW, bottom)
        close()
    }
    val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(70, 0, 0, 0)
        style = Paint.Style.FILL
    }
    canvas.save()
    canvas.translate(0f, size * 0.04f)
    canvas.drawPath(path, shadow)
    canvas.restore()
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#2F7CF6")
        style = Paint.Style.FILL
    }
    canvas.drawPath(path, fill)
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = size * 0.085f
        strokeJoin = Paint.Join.ROUND
    }
    canvas.drawPath(path, stroke)
    return bmp
}

/**
 * 我的位置图标：蓝底白边圆点加柔和蓝色光晕；传入 headingDeg 时在圆点后方绘制方向指示扇形
 * （0° 正北、顺时针递增），扇形由中心向外渐变淡出，随设备转动实时更新。
 */
private fun myLocationBitmap(context: Context, sizeDp: Int = 56, headingDeg: Float? = null): Bitmap {
    val density = context.resources.displayMetrics.density
    val size = (sizeDp * density).roundToInt().coerceAtLeast(24)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val c = size / 2f
    if (headingDeg != null) {
        val fanRadius = size * 0.47f
        val halfAngle = 32f
        canvas.save()
        canvas.rotate(headingDeg, c, c)
        val fanPath = Path().apply {
            moveTo(c, c)
            arcTo(
                RectF(c - fanRadius, c - fanRadius, c + fanRadius, c + fanRadius),
                -90f - halfAngle,
                halfAngle * 2f,
                false
            )
            close()
        }
        val fanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                c, c, fanRadius,
                intArrayOf(
                    AndroidColor.argb(170, 47, 124, 246),
                    AndroidColor.argb(85, 47, 124, 246),
                    AndroidColor.argb(0, 47, 124, 246)
                ),
                floatArrayOf(0.15f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(fanPath, fanPaint)
        canvas.restore()
    }
    val haloRadius = size * 0.30f
    val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            c, c, haloRadius,
            intArrayOf(AndroidColor.argb(120, 47, 124, 246), AndroidColor.argb(0, 47, 124, 246)),
            floatArrayOf(0.35f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    canvas.drawCircle(c, c, haloRadius, halo)
    val dotRadius = size * 0.14f
    val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.argb(70, 0, 0, 0) }
    canvas.drawCircle(c, c + size * 0.015f, dotRadius, shadow)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor("#2F7CF6") }
    canvas.drawCircle(c, c, dotRadius, fill)
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = size * 0.045f
    }
    canvas.drawCircle(c, c, dotRadius, ring)
    return bmp
}

private fun headingDiff(a: Float, b: Float): Float {
    var d = abs(a - b) % 360f
    if (d > 180f) d = 360f - d
    return d
}

private fun parkingKey(point: TrackPoint, label: String): String =
    "parking:${point.lat},${point.lng}:$label"

private fun linesKey(lines: List<TrackLine>): String {
    if (lines.isEmpty()) return ""
    return lines.joinToString("|") { line ->
        val pts = line.points
        val first = pts.firstOrNull()
        val last = pts.lastOrNull()
        "${line.tripId}:${pts.size}:${first?.lat},${first?.lng}:${last?.lat},${last?.lng}:${line.weight}"
    }
}

private fun samePoint(a: TrackPoint, b: TrackPoint): Boolean =
    a.lat == b.lat && a.lng == b.lng

private class OsmOverlayHolder {
    var geometryKey: String? = null
    val geometryOverlays = mutableListOf<Overlay>()
    var replayMarker: Marker? = null
    var lastReplay: TrackPoint? = null
    var lastReplaySpeed: String? = null
    var myLocationMarker: Marker? = null
    var lastMyLocation: TrackPoint? = null
    var lastMyHeading: Float? = null
    var pendingFit: List<TrackPoint>? = null
    var mapView: OsmMapView? = null
    var tilesOverlay: TintedTilesOverlay? = null
    var lastDark: Boolean? = null
    var lastBg: Int? = null
    var regionKey: String? = null
    val regionOverlays = mutableListOf<Overlay>()
    val regionLevelOverlays = mutableMapOf<Int, MutableList<Polygon>>()
    var regionDark: Boolean? = null
}

private class AMapOverlayHolder {
    var geometryKey: String? = null
    var replayMarker: AMapMarker? = null
    var lastReplay: TrackPoint? = null
    var lastReplaySpeed: String? = null
    var myLocationMarker: AMapMarker? = null
    var lastMyLocation: TrackPoint? = null
    var lastMyHeading: Float? = null
    var pendingFit: List<TrackPoint>? = null
    var mapView: AMapView? = null
    var map: AMap? = null
    var regionKey: String? = null
    val regionOverlays = mutableListOf<AMapPolygon>()
    val regionLevelOverlays = mutableMapOf<Int, MutableList<AMapPolygon>>()
    var regionDark: Boolean? = null
}

/** 区域模式下开始显示市级 / 区县级多边形的缩放阈值（osmdroid 与高德通用缩放级别） */
private const val REGION_CITY_ZOOM = 5.5
private const val REGION_DISTRICT_ZOOM = 8.5

/** 已点亮区域填充色：同色系由浅到深（省/直辖市 → 市 → 区县） */
private fun regionFillColor(level: Int, dark: Boolean): Int = if (dark) {
    when (level) {
        1 -> 0x303ECFAF.toInt()
        2 -> 0x522FC0A0.toInt()
        else -> 0x741FA88A.toInt()
    }
} else {
    when (level) {
        1 -> 0x387CC9B8.toInt()
        2 -> 0x5C3BAE96.toInt()
        else -> 0x800D8A70.toInt()
    }
}

private fun regionStrokeColor(level: Int, dark: Boolean): Int = if (dark) {
    when (level) {
        1 -> 0x997FE3CE.toInt()
        2 -> 0xCC3ECFAF.toInt()
        else -> 0xFF2FC0A0.toInt()
    }
} else {
    when (level) {
        1 -> 0x995BB8A4.toInt()
        2 -> 0xCC2A9E86.toInt()
        else -> 0xFF0D8A70.toInt()
    }
}

private fun regionStrokeWidth(level: Int, density: Float): Float =
    (if (level >= 3) 1.6f else 1.2f) * density

private fun regionOverlayKey(footprint: RegionFootprint?): String =
    footprint?.allRegions?.joinToString(",") { it.key } ?: ""

/** 地图右下角控件与底层 MAP 视图之间的操作桥接 */
private interface MapControlActions {
    fun zoomIn()
    fun zoomOut()
    fun locateMyLocation()
    fun resetView()
}

/** 地图控制栏左侧的轨迹回放控制（仅行程轨迹地图传入；其他地图不显示） */
data class ReplayControls(
    val playing: Boolean,
    val onToggle: () -> Unit,
    val onRestart: () -> Unit
)

@Composable
fun MicarMap(
    lines: List<TrackLine>,
    mapEnabled: Boolean,
    mapProvider: String,
    amapKey: String,
    amapPrivacyAgreed: Boolean,
    /** 隐私模式：起终点标记气泡中的地点名脱敏为省市区加四个星号；地图底图与轨迹形状不受影响 */
    privacyMode: Boolean = false,
    /** 区域足迹模式：非 null 时不再绘制路线与标记，改为按缩放层级点亮省 / 市 / 区县 */
    regionFootprint: RegionFootprint? = null,
    modifier: Modifier = Modifier,
    replayPoint: TrackPoint? = null,
    /** 回放当前位置的速度（km/h），非 null 时在回放标记上方显示速度气泡 */
    replaySpeed: Float? = null,
    /** 轨迹回放控制按钮（播放/暂停、重播），非 null 时显示在地图控制栏左侧（嵌入与全屏均显示） */
    replayControls: ReplayControls? = null,
    height: Int = 260,
    allowFullscreen: Boolean = true,
    /** 起终点标记气泡是否加「起点：/终点：」前缀；停车地图等单点场景传 false 直接显示原名 */
    markerPrefix: Boolean = true,
    /** 手指按在未全屏地图上时回调 true，抬起/取消时回调 false；页面据此暂时禁用整页滚动 */
    onTouchActive: ((Boolean) -> Unit)? = null
) {
    val c = LocalMicarColors.current
    val shape = PanelShape
    val boxModifier = modifier.fillMaxWidth().height(height.dp).clip(shape).background(c.surface2)
    if (!mapEnabled) {
        Box(boxModifier, contentAlignment = Alignment.Center) {
            Text("地图已在设置中关闭", style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        return
    }
    var fullscreen by remember { mutableStateOf(false) }
    val embeddedControls = remember { mutableStateOf<MapControlActions?>(null) }
    val fullscreenControls = remember { mutableStateOf<MapControlActions?>(null) }
    val locationTracker = rememberMyLocationTracker()
    val myLocation = locationTracker.point.value
    val myLocationHeading = locationTracker.heading.value
    var pendingLocate by remember { mutableStateOf(false) }
    LaunchedEffect(myLocation) {
        if (myLocation != null && pendingLocate) {
            pendingLocate = false
            if (fullscreen) fullscreenControls.value?.locateMyLocation()
            else embeddedControls.value?.locateMyLocation()
        }
    }
    // 点击地图起点/终点后在页面内显示地点气泡，几秒后自动消失
    var markerInfo by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(markerInfo) {
        if (markerInfo != null) {
            delay(5000)
            markerInfo = null
        }
    }
    // 切换隐私模式后收起已弹出的地点气泡，避免残留明文
    LaunchedEffect(privacyMode) { markerInfo = null }
    val handleMarkerClick: (String) -> Unit = { raw ->
        markerInfo = if (privacyMode) PrivacyMask.markerLabel(raw) else raw
    }
    val touchCallback = rememberUpdatedState(onTouchActive)
    // 地图嵌入可滚动页面时，监听地图区域内的按压状态：不消费事件、不干扰地图自身手势，
    // 仅通知页面在地图被按住期间禁用整页滚动，避免拖动地图时页面跟着上下滚动。
    val interactiveModifier = remember(onTouchActive != null) {
        if (onTouchActive == null) {
            Modifier.fillMaxSize()
        } else {
            Modifier.fillMaxSize().pointerInput(Unit) {
                var active = false
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.any { it.pressed }
                            if (pressed != active) {
                                active = pressed
                                touchCallback.value?.invoke(pressed)
                            }
                        }
                    }
                } finally {
                    if (active) touchCallback.value?.invoke(false)
                }
            }
        }
    }
    Box(boxModifier) {
        MicarMapCanvas(
            lines = lines,
            regionFootprint = regionFootprint,
            mapProvider = mapProvider,
            amapKey = amapKey,
            amapPrivacyAgreed = amapPrivacyAgreed,
            replayPoint = replayPoint,
            replaySpeed = replaySpeed,
            onMarkerClick = handleMarkerClick,
            controls = embeddedControls,
            modifier = interactiveModifier,
            markerPrefix = markerPrefix,
            myLocation = myLocation,
            myLocationHeading = myLocationHeading
        )
        val emptyText = when {
            regionFootprint != null -> if (regionFootprint.allRegions.isEmpty()) "暂无足迹区域" else null
            lines.isEmpty() -> "暂无轨迹数据"
            else -> null
        }
        if (emptyText != null) {
            Box(
                modifier = Modifier.fillMaxSize().background(c.surface2),
                contentAlignment = Alignment.Center
            ) {
                Text(emptyText, style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
        MapControlBar(
            controls = embeddedControls,
            allowFullscreen = allowFullscreen,
            isFullscreen = false,
            resetLabel = if (regionFootprint != null) "重置视图，适配已点亮区域" else "重置视图，适配全部轨迹",
            replayControls = replayControls,
            onLocate = {
                if (locationTracker.point.value != null) embeddedControls.value?.locateMyLocation()
                else {
                    pendingLocate = true
                    locationTracker.request()
                }
            },
            onToggleFullscreen = { fullscreen = true },
            modifier = Modifier.align(Alignment.BottomEnd)
        )
        markerInfo?.let { info ->
            MapMarkerBubble(
                text = info,
                onDismiss = { markerInfo = null },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
    if (fullscreen) {
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Box(modifier = Modifier.fillMaxSize().background(c.bg)) {
                MicarMapCanvas(
                    lines = lines,
                    regionFootprint = regionFootprint,
                    mapProvider = mapProvider,
                    amapKey = amapKey,
                    amapPrivacyAgreed = amapPrivacyAgreed,
                    replayPoint = replayPoint,
                    replaySpeed = replaySpeed,
                    onMarkerClick = handleMarkerClick,
                    controls = fullscreenControls,
                    modifier = Modifier.fillMaxSize(),
                    markerPrefix = markerPrefix,
                    myLocation = myLocation,
                    myLocationHeading = myLocationHeading
                )
                val fullEmptyText = when {
                    regionFootprint != null -> if (regionFootprint.allRegions.isEmpty()) "暂无足迹区域" else null
                    lines.isEmpty() -> "暂无轨迹数据"
                    else -> null
                }
                if (fullEmptyText != null) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(c.bg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(fullEmptyText, style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                }
                MapControlBar(
                    controls = fullscreenControls,
                    allowFullscreen = true,
                    isFullscreen = true,
                    resetLabel = if (regionFootprint != null) "重置视图，适配已点亮区域" else "重置视图，适配全部轨迹",
                    replayControls = replayControls,
                    onLocate = {
                        if (locationTracker.point.value != null) fullscreenControls.value?.locateMyLocation()
                        else {
                            pendingLocate = true
                            locationTracker.request()
                        }
                    },
                    onToggleFullscreen = { fullscreen = false },
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
                )
                markerInfo?.let { info ->
                    MapMarkerBubble(
                        text = info,
                        onDismiss = { markerInfo = null },
                        modifier = Modifier.align(Alignment.TopCenter).systemBarsPadding()
                    )
                }
            }
        }
    }
}

/** 地图内的地点提示气泡（替代系统通知条），点击气泡可提前关闭 */
@Composable
private fun MapMarkerBubble(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMicarColors.current
    val isStart = text.startsWith("起点")
    Row(
        modifier = modifier
            .padding(10.dp)
            .widthIn(max = 320.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(c.surface.copy(alpha = 0.96f))
            .border(1.dp, c.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (isStart) c.start else c.end)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = c.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 地图右下角统一控制条：放大、缩小、定位到我的位置、重置视图（车辆图标，回到车辆位置/适配全部轨迹）、全屏/退出全屏 */
@Composable
private fun MapControlBar(
    controls: MutableState<MapControlActions?>,
    allowFullscreen: Boolean,
    isFullscreen: Boolean,
    resetLabel: String,
    onLocate: () -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    replayControls: ReplayControls? = null
) {
    val ctx = LocalContext.current
    fun runAction(block: MapControlActions.() -> Unit) {
        val a = controls.value
        if (a == null) Toast.makeText(ctx, "地图尚未就绪", Toast.LENGTH_SHORT).show() else a.block()
    }
    Row(
        modifier = modifier.padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (replayControls != null) {
            MapControlButton(
                icon = if (replayControls.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                label = if (replayControls.playing) "暂停轨迹回放" else "播放轨迹回放"
            ) { replayControls.onToggle() }
            MapControlButton(Icons.Outlined.Replay, "重播轨迹回放") { replayControls.onRestart() }
        }
        MapControlButton(Icons.Outlined.ZoomIn, "放大") { runAction { zoomIn() } }
        MapControlButton(Icons.Outlined.ZoomOut, "缩小") { runAction { zoomOut() } }
        MapControlButton(Icons.Outlined.MyLocation, "定位到我的位置", onClick = onLocate)
        MapControlButton(Icons.Outlined.DirectionsCar, resetLabel) { runAction { resetView() } }
        if (allowFullscreen) {
            MapControlButton(
                icon = if (isFullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                label = if (isFullscreen) "退出全屏" else "全屏"
            ) { onToggleFullscreen() }
        }
    }
}

@Composable
private fun MapControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val c = LocalMicarColors.current
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(c.surface.copy(alpha = 0.94f))
            .border(1.dp, c.border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = c.text,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun MicarMapCanvas(
    lines: List<TrackLine>,
    regionFootprint: RegionFootprint?,
    mapProvider: String,
    amapKey: String,
    amapPrivacyAgreed: Boolean,
    replayPoint: TrackPoint?,
    onMarkerClick: (String) -> Unit,
    controls: MutableState<MapControlActions?>,
    modifier: Modifier,
    markerPrefix: Boolean = true,
    myLocation: TrackPoint? = null,
    myLocationHeading: Float? = null,
    parkingPoint: TrackPoint? = null,
    parkingLabel: String = "车辆位置",
    replaySpeed: Float? = null
) {
    val useAmap = mapProvider == "amap" && amapKey.isNotBlank() && amapPrivacyAgreed
    if (useAmap) {
        AMapComposable(
            lines = lines,
            regionFootprint = regionFootprint,
            amapKey = amapKey,
            replayPoint = replayPoint,
            replaySpeed = replaySpeed,
            onMarkerClick = onMarkerClick,
            controls = controls,
            modifier = modifier,
            markerPrefix = markerPrefix,
            myLocation = myLocation,
            myLocationHeading = myLocationHeading,
            parkingPoint = parkingPoint,
            parkingLabel = parkingLabel
        )
    } else {
        OSMDroidComposable(
            lines = lines,
            regionFootprint = regionFootprint,
            replayPoint = replayPoint,
            replaySpeed = replaySpeed,
            onMarkerClick = onMarkerClick,
            controls = controls,
            modifier = modifier,
            markerPrefix = markerPrefix,
            myLocation = myLocation,
            myLocationHeading = myLocationHeading,
            parkingPoint = parkingPoint,
            parkingLabel = parkingLabel
        )
    }
}

@Composable
private fun OSMDroidComposable(
    lines: List<TrackLine>,
    regionFootprint: RegionFootprint?,
    replayPoint: TrackPoint?,
    onMarkerClick: (String) -> Unit,
    controls: MutableState<MapControlActions?>,
    modifier: Modifier,
    markerPrefix: Boolean = true,
    myLocation: TrackPoint? = null,
    myLocationHeading: Float? = null,
    parkingPoint: TrackPoint? = null,
    parkingLabel: String = "车辆位置",
    replaySpeed: Float? = null
) {
    val context = LocalContext.current
    val colors = LocalMicarColors.current
    val dark = colors.isDark
    val bgArgb = colors.surface2.toArgb()
    val density = context.resources.displayMetrics.density
    val holder = remember { OsmOverlayHolder() }
    val replayIconCache = remember { HashMap<String, Pair<Bitmap, Float>>() }
    val markerClick = rememberUpdatedState(onMarkerClick)
    val latestMyLocation by rememberUpdatedState(myLocation)
    val latestMyHeading by rememberUpdatedState(myLocationHeading)
    val latestParkingPoint by rememberUpdatedState(parkingPoint)
    val latestParkingLabel by rememberUpdatedState(parkingLabel)

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            initOsmConfig(ctx)
            ZoomGestureOsmMapView(ctx).apply {
                setTileSource(AMapPublicTileSource())
                // 复用 MapView 自身的 tileProvider，仅替换瓦片图层为可应用主题滤镜的子类；
                // 高德公开瓦片只有亮色，暗色主题下由滤镜压暗为蓝黑/蓝灰，轨迹与标记不受影响
                runCatching {
                    val tinted = TintedTilesOverlay(tileProvider, ctx, dark)
                    overlayManager.setTilesOverlay(tinted)
                    holder.tilesOverlay = tinted
                    holder.lastDark = dark
                }
                setBackgroundColor(bgArgb)
                holder.lastBg = bgArgb
                setMultiTouchControls(true)
                setTilesScaledToDpi(true)
                setBuiltInZoomControls(false)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                controller.setZoom(14.0)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                holder.mapView = this
                // 首帧布局完成前 width/height 为 0，zoomToBoundingBox 会静默失效导致地图停在空白海域；
                // 这里在尺寸就绪后补做一次定位。
                addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                    if (v.width > 0 && v.height > 0) fitOsm(v as OsmMapView, holder)
                }
                addMapListener(object : MapListener {
                    override fun onZoom(event: ZoomEvent): Boolean {
                        applyOsmRegionVisibility(holder, event.zoomLevel)
                        return false
                    }

                    override fun onScroll(event: ScrollEvent): Boolean = false
                })
                runCatching { onResume() }
            }
        },
        update = { map ->
            controls.value = object : MapControlActions {
                override fun zoomIn() { runCatching { map.controller.zoomIn() } }
                override fun zoomOut() { runCatching { map.controller.zoomOut() } }
                override fun locateMyLocation() {
                    val p = latestMyLocation ?: return
                    runCatching {
                        map.controller.setCenter(GeoPoint(p.lat, p.lng))
                        if (map.zoomLevelDouble < 16.0) map.controller.setZoom(16.0)
                        map.invalidate()
                    }
                }
                override fun resetView() {
                    val parking = latestParkingPoint
                    val pts = when {
                        regionFootprint != null -> regionFootprint.fitPoints()
                        parking != null -> listOf(parking)
                        else -> lines.flatMap { it.points }
                    }
                    if (pts.isEmpty()) {
                        Toast.makeText(
                            context,
                            if (regionFootprint != null) "暂无足迹区域可重置视图" else "暂无轨迹可重置视图",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        fitOsmPoints(map, pts)
                    }
                }
            }
            runCatching {
                // 主题切换时同步更新瓦片滤镜与地图底色
                if (holder.lastDark != dark) {
                    holder.tilesOverlay?.setDarkMode(dark)
                    holder.lastDark = dark
                    map.invalidate()
                }
                if (holder.lastBg != bgArgb) {
                    map.setBackgroundColor(bgArgb)
                    holder.lastBg = bgArgb
                }
                val regionMode = regionFootprint != null
                var needFit = false

                // 区域模式：按省 / 市 / 区县绘制已点亮区域多边形，缩放时切换显示层级
                val regionKey = regionOverlayKey(regionFootprint)
                if (regionKey != holder.regionKey) {
                    holder.regionOverlays.forEach { map.overlays.remove(it) }
                    holder.regionOverlays.clear()
                    holder.regionLevelOverlays.clear()
                    holder.regionKey = regionKey
                    if (regionFootprint != null) {
                        for (region in regionFootprint.allRegions) {
                            addOsmRegionPolygons(map, holder, region, dark, density)
                        }
                        holder.regionDark = dark
                        applyOsmRegionVisibility(holder, map.zoomLevelDouble)
                    }
                    needFit = true
                } else if (regionFootprint != null && holder.regionDark != dark) {
                    for ((level, polys) in holder.regionLevelOverlays) {
                        val fill = regionFillColor(level, dark)
                        val stroke = regionStrokeColor(level, dark)
                        polys.forEach { poly ->
                            poly.setFillColor(fill)
                            poly.setStrokeColor(stroke)
                        }
                    }
                    holder.regionDark = dark
                    map.invalidate()
                }

                val parking = parkingPoint
                val key = when {
                    regionMode -> ""
                    parking != null -> parkingKey(parking, parkingLabel)
                    else -> linesKey(lines)
                }
                if (key != holder.geometryKey) {
                    holder.geometryOverlays.forEach { map.overlays.remove(it) }
                    holder.geometryOverlays.clear()
                    holder.replayMarker?.let { map.overlays.remove(it) }
                    holder.replayMarker = null
                    holder.lastReplay = null

                    if (!regionMode && parking != null) {
                        val car = newCarOsmMarker(map, parking, parkingLabel) { markerClick.value(it) }
                        map.overlays.add(car)
                        holder.geometryOverlays.add(car)
                    } else if (!regionMode) {
                        for (line in lines) {
                            val pts = line.points.map { GeoPoint(it.lat, it.lng) }
                            if (pts.isEmpty()) continue
                            if (pts.size >= 2) {
                                val speedTrack = line.speedTrack ?: TrackSpeed.build(line.points)
                                if (speedTrack != null) {
                                    val overlay = SpeedTrackOverlay(
                                        track = speedTrack,
                                        lineWidth = line.weight * density,
                                        alpha = (line.opacity * 255).toInt().coerceIn(0, 255)
                                    )
                                    map.overlays.add(overlay)
                                    holder.geometryOverlays.add(overlay)
                                } else {
                                    val poly = Polyline(map)
                                    poly.setPoints(pts)
                                    poly.outlinePaint.color = AndroidColor.parseColor("#FF6700")
                                    poly.outlinePaint.strokeWidth = line.weight * density
                                    poly.outlinePaint.alpha = (line.opacity * 255).toInt().coerceIn(0, 255)
                                    // osmdroid 的 Polyline 点击默认会弹出空白 InfoWindow，这里消费掉点击事件
                                    poly.setOnClickListener { _, _, _ -> true }
                                    map.overlays.add(poly)
                                    holder.geometryOverlays.add(poly)
                                }
                            }
                            val startTitle = markerTitle(line.startLabel, "起点", markerPrefix)
                            val endTitle = markerTitle(line.endLabel, "终点", markerPrefix)
                            val startMarker = newOsmMarker(map, line.start, startTitle, "#2F7CF6", ENDPOINT_DOT_DP) {
                                markerClick.value(it)
                            }
                            map.overlays.add(startMarker)
                            holder.geometryOverlays.add(startMarker)
                            if (!samePoint(line.end, line.start)) {
                                val endMarker = newOsmMarker(map, line.end, endTitle, "#E5484D", ENDPOINT_DOT_DP) {
                                    markerClick.value(it)
                                }
                                map.overlays.add(endMarker)
                                holder.geometryOverlays.add(endMarker)
                            }
                        }
                    }
                    holder.geometryKey = key
                    needFit = true
                }

                if (needFit) {
                    val fitPts = when {
                        regionFootprint != null -> regionFootprint.fitPoints()
                        parking != null -> listOf(parking)
                        else -> lines.flatMap { it.points }
                    }
                    holder.pendingFit = fitPts.takeIf { it.isNotEmpty() }
                    fitOsm(map, holder)
                    map.invalidate()
                }

                val rp = replayPoint
                if (rp != null) {
                    val speedText = replaySpeed?.let { "${it.roundToInt()} km/h" }
                    if (holder.lastReplay != rp || holder.lastReplaySpeed != speedText) {
                        val marker = holder.replayMarker
                        if (marker == null) {
                            val created = newOsmReplayMarker(map, rp, speedText, replayIconCache) { markerClick.value(it) }
                            map.overlays.add(created)
                            holder.replayMarker = created
                        } else {
                            marker.position = GeoPoint(rp.lat, rp.lng)
                            applyOsmReplayMarker(marker, map, speedText, replayIconCache)
                        }
                        holder.lastReplay = rp
                        holder.lastReplaySpeed = speedText
                        map.invalidate()
                    }
                } else if (holder.replayMarker != null) {
                    holder.replayMarker?.let { map.overlays.remove(it) }
                    holder.replayMarker = null
                    holder.lastReplay = null
                    holder.lastReplaySpeed = null
                    map.invalidate()
                }

                // 我的当前位置：实时跟随定位更新，蓝点加光晕与方向指示扇形
                val loc = myLocation
                if (loc != null) {
                    val head = myLocationHeading
                    val prevHead = holder.lastMyHeading
                    val headingChanged = (head == null) != (prevHead == null) ||
                        (head != null && prevHead != null && headingDiff(head, prevHead) >= 3f)
                    if (holder.lastMyLocation != loc || headingChanged) {
                        val existing = holder.myLocationMarker
                        if (existing == null) {
                            val m = Marker(map)
                            m.position = GeoPoint(loc.lat, loc.lng)
                            m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                            m.icon = BitmapDrawable(map.resources, myLocationBitmap(map.context, 56, head)).apply {
                                setBounds(0, 0, intrinsicWidth, intrinsicHeight)
                            }
                            m.title = "我的位置"
                            m.setOnMarkerClickListener { mm, _ ->
                                mm.title?.takeIf { it.isNotBlank() }?.let { markerClick.value(it) }
                                true
                            }
                            map.overlays.add(m)
                            holder.myLocationMarker = m
                        } else {
                            existing.position = GeoPoint(loc.lat, loc.lng)
                            if (headingChanged) {
                                existing.icon = BitmapDrawable(
                                    map.resources,
                                    myLocationBitmap(map.context, 56, head)
                                ).apply {
                                    setBounds(0, 0, intrinsicWidth, intrinsicHeight)
                                }
                            }
                        }
                        holder.lastMyLocation = loc
                        holder.lastMyHeading = head
                        map.invalidate()
                    }
                } else if (holder.myLocationMarker != null) {
                    holder.myLocationMarker?.let { map.overlays.remove(it) }
                    holder.myLocationMarker = null
                    holder.lastMyLocation = null
                    holder.lastMyHeading = null
                    map.invalidate()
                }
            }
        },
        onRelease = { map ->
            controls.value = null
            holder.mapView = null
            holder.tilesOverlay = null
            runCatching {
                map.onPause()
                map.onDetach()
            }
        }
    )
}

private fun markerTitle(label: String, defaultLabel: String, withPrefix: Boolean): String = when {
    !withPrefix -> label.ifBlank { defaultLabel }
    label.isBlank() -> defaultLabel
    else -> "$defaultLabel：$label"
}

private fun fitOsm(map: OsmMapView, holder: OsmOverlayHolder) {
    val points = holder.pendingFit ?: return
    // 首次 update 时地图可能尚未完成布局（宽高为 0），此时必须保留 pendingFit，
    // 等 OnLayoutChangeListener 触发后再适配，否则默认视角会停在空白区域，只能手动点重置恢复。
    if (points.isEmpty() || !map.isAttachedToWindow || map.width <= 0 || map.height <= 0) return
    holder.pendingFit = null
    fitOsmPoints(map, points)
}

private fun fitOsmPoints(map: OsmMapView, points: List<TrackPoint>) {
    if (points.isEmpty() || !map.isAttachedToWindow || map.width <= 0 || map.height <= 0) return
    runCatching {
        val first = points.first()
        val same = points.all { it.lat == first.lat && it.lng == first.lng }
        if (same) {
            map.controller.setCenter(GeoPoint(first.lat, first.lng))
            map.controller.setZoom(15.0)
        } else {
            val box = BoundingBox.fromGeoPoints(points.map { GeoPoint(it.lat, it.lng) })
            map.zoomToBoundingBox(box, false, 64)
        }
        map.invalidate()
    }
}

private fun newOsmMarker(
    map: OsmMapView,
    p: TrackPoint,
    title: String,
    color: String,
    sizeDp: Int,
    onClick: (String) -> Unit
): Marker {
    val marker = Marker(map)
    marker.position = GeoPoint(p.lat, p.lng)
    marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    val bmp = dotBitmap(map.context, color, sizeDp)
    marker.icon = BitmapDrawable(map.resources, bmp).apply {
        setBounds(0, 0, intrinsicWidth, intrinsicHeight)
    }
    marker.title = title
    marker.setOnMarkerClickListener { m, _ ->
        val text = m.title
        if (!text.isNullOrBlank()) onClick(text)
        true
    }
    return marker
}

/** 回放速度气泡图标：上方深色圆角气泡显示速度，下方青绿圆点定位；返回 bitmap 与圆点圆心的纵向锚点比例 */
private fun replaySpeedBitmap(context: Context, speedText: String): Pair<Bitmap, Float> {
    val density = context.resources.displayMetrics.density
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = 11f * density
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    val fm = textPaint.fontMetrics
    val textW = textPaint.measureText(speedText)
    val padH = 7f * density
    val padV = 4f * density
    val bubbleW = textW + padH * 2
    val bubbleH = (fm.descent - fm.ascent) + padV * 2
    val gap = 3f * density
    val dotR = 6f * density
    val ringW = 1.6f * density
    val margin = 2f * density
    val width = maxOf(bubbleW, (dotR + ringW) * 2) + margin * 2
    val height = bubbleH + gap + (dotR + ringW) * 2 + margin * 2
    val w = width.toInt().coerceAtLeast(1)
    val h = height.toInt().coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = w / 2f
    val bubble = RectF(cx - bubbleW / 2f, margin, cx + bubbleW / 2f, margin + bubbleH)
    val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#E6202429")
        style = Paint.Style.FILL
    }
    canvas.drawRoundRect(bubble, bubbleH / 2f, bubbleH / 2f, bubblePaint)
    val baseline = bubble.centerY() - (fm.ascent + fm.descent) / 2f
    canvas.drawText(speedText, cx, baseline, textPaint)
    val dotCy = h - margin - dotR - ringW
    val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.argb(70, 0, 0, 0) }
    canvas.drawCircle(cx, dotCy + ringW * 0.5f, dotR, shadow)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor("#00B8A9") }
    canvas.drawCircle(cx, dotCy, dotR, fill)
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = ringW
    }
    canvas.drawCircle(cx, dotCy, dotR, ring)
    return bmp to (dotCy / h)
}

private fun replaySpeedIcon(
    context: Context,
    speedText: String,
    cache: MutableMap<String, Pair<Bitmap, Float>>
): Pair<Bitmap, Float> {
    cache[speedText]?.let { return it }
    if (cache.size > 200) cache.clear()
    val icon = replaySpeedBitmap(context, speedText)
    cache[speedText] = icon
    return icon
}

private fun newOsmReplayMarker(
    map: OsmMapView,
    p: TrackPoint,
    speedText: String?,
    cache: MutableMap<String, Pair<Bitmap, Float>>,
    onClick: (String) -> Unit
): Marker {
    val marker = Marker(map)
    marker.position = GeoPoint(p.lat, p.lng)
    applyOsmReplayMarker(marker, map, speedText, cache)
    marker.setOnMarkerClickListener { m, _ ->
        val text = m.title
        if (!text.isNullOrBlank()) onClick(text)
        true
    }
    return marker
}

private fun applyOsmReplayMarker(
    marker: Marker,
    map: OsmMapView,
    speedText: String?,
    cache: MutableMap<String, Pair<Bitmap, Float>>
) {
    if (speedText == null) {
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        val bmp = dotBitmap(map.context, "#00B8A9", 22)
        marker.icon = BitmapDrawable(map.resources, bmp).apply {
            setBounds(0, 0, intrinsicWidth, intrinsicHeight)
        }
        marker.title = "回放位置"
    } else {
        val (bmp, anchorV) = replaySpeedIcon(map.context, speedText, cache)
        marker.setAnchor(0.5f, anchorV)
        marker.icon = BitmapDrawable(map.resources, bmp).apply {
            setBounds(0, 0, intrinsicWidth, intrinsicHeight)
        }
        marker.title = "回放位置 · $speedText"
    }
}

private fun amapReplayMarkerOptions(
    context: Context,
    pos: LatLng,
    speedText: String?,
    cache: MutableMap<String, Pair<Bitmap, Float>>
): MarkerOptions {
    val opts = MarkerOptions().position(pos).zIndex(200f)
    if (speedText == null) {
        opts.title("回放位置")
            .icon(BitmapDescriptorFactory.fromBitmap(dotBitmap(context, "#00B8A9", 22)))
            .anchor(0.5f, 0.5f)
    } else {
        val (bmp, anchorV) = replaySpeedIcon(context, speedText, cache)
        opts.title("回放位置 · $speedText")
            .icon(BitmapDescriptorFactory.fromBitmap(bmp))
            .anchor(0.5f, anchorV)
    }
    return opts
}

private fun applyAmapReplayMarker(
    marker: AMapMarker,
    context: Context,
    speedText: String?,
    cache: MutableMap<String, Pair<Bitmap, Float>>
) {
    if (speedText == null) {
        marker.title = "回放位置"
        marker.setIcon(BitmapDescriptorFactory.fromBitmap(dotBitmap(context, "#00B8A9", 22)))
        marker.setAnchor(0.5f, 0.5f)
    } else {
        val (bmp, anchorV) = replaySpeedIcon(context, speedText, cache)
        marker.title = "回放位置 · $speedText"
        marker.setIcon(BitmapDescriptorFactory.fromBitmap(bmp))
        marker.setAnchor(0.5f, anchorV)
    }
}

/** osmdroid 速度着色轨迹：逐小段按速度取色绘制，相邻段共享端点形成渐变 */
private class SpeedTrackOverlay(
    private val track: TrackSpeed.SpeedTrack,
    private val lineWidth: Float,
    private val alpha: Int
) : Overlay() {
    private val colors: List<Int> = track.pointColors()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = lineWidth
    }
    private val p1 = Point()
    private val p2 = Point()

    override fun draw(canvas: Canvas, mapView: OsmMapView, shadow: Boolean) {
        val pts = track.points
        if (pts.size < 2) return
        val projection: Projection = mapView.projection
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            projection.toPixels(GeoPoint(a.lat, a.lng), p1)
            projection.toPixels(GeoPoint(b.lat, b.lng), p2)
            paint.color = colors.getOrElse(i) { TrackSpeed.DEFAULT_LINE_COLOR }
            paint.alpha = alpha
            canvas.drawLine(p1.x.toFloat(), p1.y.toFloat(), p2.x.toFloat(), p2.y.toFloat(), paint)
        }
    }
}

/** 车辆位置标记：蓝底白边导航箭头，与停车地图小卡片内箭头一致 */
private fun newCarOsmMarker(
    map: OsmMapView,
    p: TrackPoint,
    title: String,
    onClick: (String) -> Unit
): Marker {
    val marker = Marker(map)
    marker.position = GeoPoint(p.lat, p.lng)
    marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    marker.icon = BitmapDrawable(map.resources, carMarkerBitmap(map.context, 28)).apply {
        setBounds(0, 0, intrinsicWidth, intrinsicHeight)
    }
    marker.title = title
    marker.setOnMarkerClickListener { m, _ ->
        val text = m.title
        if (!text.isNullOrBlank()) onClick(text)
        true
    }
    return marker
}

@Composable
private fun AMapComposable(
    lines: List<TrackLine>,
    regionFootprint: RegionFootprint?,
    amapKey: String,
    replayPoint: TrackPoint?,
    onMarkerClick: (String) -> Unit,
    controls: MutableState<MapControlActions?>,
    modifier: Modifier,
    markerPrefix: Boolean = true,
    myLocation: TrackPoint? = null,
    myLocationHeading: Float? = null,
    parkingPoint: TrackPoint? = null,
    parkingLabel: String = "车辆位置",
    replaySpeed: Float? = null
) {
    val context = LocalContext.current
    val dark = LocalMicarColors.current.isDark
    val density = context.resources.displayMetrics.density
    val holder = remember { AMapOverlayHolder() }
    val replayIconCache = remember { HashMap<String, Pair<Bitmap, Float>>() }
    val markerClick = rememberUpdatedState(onMarkerClick)
    val latestMyLocation by rememberUpdatedState(myLocation)
    val latestMyHeading by rememberUpdatedState(myLocationHeading)
    val latestParkingPoint by rememberUpdatedState(parkingPoint)
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycle = lifecycleOwner.lifecycle

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> holder.mapView?.let { runCatching { it.onResume() } }
                Lifecycle.Event.ON_PAUSE -> holder.mapView?.let { runCatching { it.onPause() } }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            runCatching {
                MapsInitializer.updatePrivacyShow(ctx, true, true)
                MapsInitializer.updatePrivacyAgree(ctx, true)
                MapsInitializer.setApiKey(amapKey)
                val view = ZoomGestureAMapView(ctx)
                view.onCreate(null)
                view.layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                holder.mapView = view
                view.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                    if (v.width > 0 && v.height > 0) {
                        val m = holder.map ?: return@addOnLayoutChangeListener
                        fitAMap(v as AMapView, m, holder)
                    }
                }
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    runCatching { view.onResume() }
                }
                view
            }.getOrElse { e ->
                FrameLayout(ctx).apply {
                    addView(
                        TextView(ctx).apply {
                            text = "高德地图初始化失败：${e.message ?: "未知错误"}"
                            setPadding(24, 24, 24, 24)
                        },
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                }
            }
        },
        update = { view ->
            if (view !is AMapView) return@AndroidView
            val map: AMap = runCatching { view.map }.getOrNull() ?: return@AndroidView
            holder.map = map
            controls.value = object : MapControlActions {
                override fun zoomIn() { runCatching { map.animateCamera(CameraUpdateFactory.zoomIn()) } }
                override fun zoomOut() { runCatching { map.animateCamera(CameraUpdateFactory.zoomOut()) } }
                override fun locateMyLocation() {
                    val p = latestMyLocation ?: return
                    runCatching {
                        val zoom = maxOf(runCatching { map.cameraPosition.zoom }.getOrDefault(16f), 16f)
                        map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(p.lat, p.lng), zoom))
                    }
                }
                override fun resetView() {
                    val parking = latestParkingPoint
                    val pts = when {
                        regionFootprint != null -> regionFootprint.fitPoints()
                        parking != null -> listOf(parking)
                        else -> lines.flatMap { it.points }
                    }
                    if (pts.isEmpty()) {
                        Toast.makeText(
                            context,
                            if (regionFootprint != null) "暂无足迹区域可重置视图" else "暂无轨迹可重置视图",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        fitAMapPoints(view, map, pts)
                    }
                }
            }
            runCatching {
                map.uiSettings.isZoomControlsEnabled = false
                map.uiSettings.isCompassEnabled = false
                map.uiSettings.isMyLocationButtonEnabled = false
                map.mapType = if (dark) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
                map.setOnMarkerClickListener { marker ->
                    val text = marker.title
                    if (!text.isNullOrBlank()) markerClick.value(text)
                    true
                }
                // 点击轨迹线不做任何弹窗
                map.setOnPolylineClickListener { }
                map.setOnCameraChangeListener(object : AMap.OnCameraChangeListener {
                    override fun onCameraChange(position: CameraPosition?) {
                        applyAmapRegionVisibility(holder, position?.zoom ?: return)
                    }

                    override fun onCameraChangeFinish(position: CameraPosition?) {
                        applyAmapRegionVisibility(holder, position?.zoom ?: return)
                    }
                })

                val regionMode = regionFootprint != null
                var needFit = false
                val parking = parkingPoint
                val key = when {
                    regionMode -> ""
                    parking != null -> parkingKey(parking, parkingLabel)
                    else -> linesKey(lines)
                }
                if (key != holder.geometryKey) {
                    map.clear()
                    holder.replayMarker = null
                    holder.lastReplay = null
                    holder.myLocationMarker = null
                    holder.lastMyLocation = null
                    holder.lastMyHeading = null
                    if (!regionMode && parking != null) {
                        map.addMarker(
                            MarkerOptions()
                                .position(LatLng(parking.lat, parking.lng))
                                .title(parkingLabel)
                                .icon(BitmapDescriptorFactory.fromBitmap(carMarkerBitmap(context, 28)))
                                .anchor(0.5f, 0.5f)
                                .zIndex(20f)
                        )
                    } else if (!regionMode) {
                        for (line in lines) {
                            val pts = line.points.map { LatLng(it.lat, it.lng) }
                            if (pts.isEmpty()) continue
                            if (pts.size >= 2) {
                                val speedTrack = line.speedTrack ?: TrackSpeed.build(line.points)
                                if (speedTrack != null) {
                                    val colors = speedTrack.pointColors()
                                    map.addPolyline(
                                        PolylineOptions()
                                            .addAll(speedTrack.points.map { LatLng(it.lat, it.lng) })
                                            .useGradient(true)
                                            .colorValues(colors)
                                            .color(colors.firstOrNull() ?: TrackSpeed.DEFAULT_LINE_COLOR)
                                            .width(line.weight * 4f * density)
                                            .geodesic(false)
                                    )
                                } else {
                                    map.addPolyline(
                                        PolylineOptions()
                                            .addAll(pts)
                                            .color(AndroidColor.parseColor("#FF6700"))
                                            .width(line.weight * 4f * density)
                                            .geodesic(true)
                                    )
                                }
                            }
                            val startTitle = markerTitle(line.startLabel, "起点", markerPrefix)
                            val endTitle = markerTitle(line.endLabel, "终点", markerPrefix)
                            map.addMarker(
                                MarkerOptions()
                                    .position(LatLng(line.start.lat, line.start.lng))
                                    .title(startTitle)
                                    .icon(BitmapDescriptorFactory.fromBitmap(dotBitmap(context, "#2F7CF6", ENDPOINT_DOT_DP)))
                                    .anchor(0.5f, 0.5f)
                                    .zIndex(20f)
                            )
                            if (!samePoint(line.end, line.start)) {
                                map.addMarker(
                                    MarkerOptions()
                                        .position(LatLng(line.end.lat, line.end.lng))
                                        .title(endTitle)
                                        .icon(BitmapDescriptorFactory.fromBitmap(dotBitmap(context, "#E5484D", ENDPOINT_DOT_DP)))
                                        .anchor(0.5f, 0.5f)
                                        .zIndex(20f)
                                )
                            }
                        }
                    }
                    holder.geometryKey = key
                    needFit = true
                }

                // 区域模式：按省 / 市 / 区县绘制已点亮区域多边形，缩放时切换显示层级
                val regionKey = regionOverlayKey(regionFootprint)
                if (regionKey != holder.regionKey) {
                    holder.regionOverlays.forEach { runCatching { it.remove() } }
                    holder.regionOverlays.clear()
                    holder.regionLevelOverlays.clear()
                    holder.regionKey = regionKey
                    if (regionFootprint != null) {
                        for (region in regionFootprint.allRegions) {
                            addAmapRegionPolygons(map, holder, region, dark, density)
                        }
                        holder.regionDark = dark
                        val zoom = runCatching { map.cameraPosition.zoom }.getOrNull() ?: 4f
                        applyAmapRegionVisibility(holder, zoom)
                    }
                    needFit = true
                } else if (regionFootprint != null && holder.regionDark != dark) {
                    for ((level, polys) in holder.regionLevelOverlays) {
                        val fill = regionFillColor(level, dark)
                        val stroke = regionStrokeColor(level, dark)
                        polys.forEach { poly ->
                            poly.fillColor = fill
                            poly.strokeColor = stroke
                        }
                    }
                    holder.regionDark = dark
                }

                if (needFit) {
                    val fitPts = when {
                        regionFootprint != null -> regionFootprint.fitPoints()
                        parking != null -> listOf(parking)
                        else -> lines.flatMap { it.points }
                    }
                    holder.pendingFit = fitPts.takeIf { it.isNotEmpty() }
                    fitAMap(view, map, holder)
                }

                val rp = replayPoint
                if (rp != null) {
                    val speedText = replaySpeed?.let { "${it.roundToInt()} km/h" }
                    if (holder.lastReplay != rp || holder.lastReplaySpeed != speedText) {
                        val pos = LatLng(rp.lat, rp.lng)
                        val marker = holder.replayMarker
                        if (marker == null) {
                            holder.replayMarker = map.addMarker(
                                amapReplayMarkerOptions(context, pos, speedText, replayIconCache)
                            )
                        } else {
                            marker.position = pos
                            applyAmapReplayMarker(marker, context, speedText, replayIconCache)
                        }
                        holder.lastReplay = rp
                        holder.lastReplaySpeed = speedText
                    }
                } else if (holder.replayMarker != null) {
                    holder.replayMarker?.remove()
                    holder.replayMarker = null
                    holder.lastReplay = null
                    holder.lastReplaySpeed = null
                }

                // 我的当前位置：实时跟随定位更新，蓝点加光晕与方向指示扇形
                val loc = myLocation
                if (loc != null) {
                    val head = myLocationHeading
                    val prevHead = holder.lastMyHeading
                    val headingChanged = (head == null) != (prevHead == null) ||
                        (head != null && prevHead != null && headingDiff(head, prevHead) >= 3f)
                    if (holder.lastMyLocation != loc || headingChanged) {
                        val pos = LatLng(loc.lat, loc.lng)
                        val marker = holder.myLocationMarker
                        if (marker == null) {
                            holder.myLocationMarker = map.addMarker(
                                MarkerOptions()
                                    .position(pos)
                                    .title("我的位置")
                                    .icon(BitmapDescriptorFactory.fromBitmap(myLocationBitmap(context, 56, head)))
                                    .anchor(0.5f, 0.5f)
                                    .zIndex(210f)
                            )
                        } else {
                            marker.position = pos
                            if (headingChanged) {
                                marker.setIcon(
                                    BitmapDescriptorFactory.fromBitmap(myLocationBitmap(context, 56, head))
                                )
                            }
                        }
                        holder.lastMyLocation = loc
                        holder.lastMyHeading = head
                    }
                } else if (holder.myLocationMarker != null) {
                    holder.myLocationMarker?.remove()
                    holder.myLocationMarker = null
                    holder.lastMyLocation = null
                    holder.lastMyHeading = null
                }
            }
        },
        onRelease = { view ->
            controls.value = null
            if (view is AMapView) {
                holder.map = null
                holder.mapView = null
                runCatching {
                    view.onPause()
                    view.onDestroy()
                }
            }
        }
    )
}

private fun fitAMap(view: AMapView, map: AMap, holder: AMapOverlayHolder) {
    val points = holder.pendingFit ?: return
    // 与 osmdroid 同理：布局未就绪时保留 pendingFit，等待 OnLayoutChangeListener 回调再适配。
    if (points.isEmpty() || view.width <= 0 || view.height <= 0) return
    holder.pendingFit = null
    fitAMapPoints(view, map, points)
}

private fun fitAMapPoints(view: AMapView, map: AMap, points: List<TrackPoint>) {
    if (points.isEmpty() || view.width <= 0 || view.height <= 0) return
    runCatching {
        val first = points.first()
        val same = points.all { it.lat == first.lat && it.lng == first.lng }
        if (same) {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(first.lat, first.lng), 15f))
        } else {
            val builder = LatLngBounds.Builder()
            points.forEach { builder.include(LatLng(it.lat, it.lng)) }
            map.moveCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 72))
        }
    }
}

private fun applyOsmRegionVisibility(holder: OsmOverlayHolder, zoom: Double) {
    if (holder.regionLevelOverlays.isEmpty()) return
    val showCities = zoom >= REGION_CITY_ZOOM
    val showDistricts = zoom >= REGION_DISTRICT_ZOOM
    holder.regionLevelOverlays[1]?.forEach { it.setEnabled(true) }
    holder.regionLevelOverlays[2]?.forEach { it.setEnabled(showCities) }
    holder.regionLevelOverlays[3]?.forEach { it.setEnabled(showDistricts) }
    holder.mapView?.invalidate()
}

private fun addOsmRegionPolygons(
    map: OsmMapView,
    holder: OsmOverlayHolder,
    region: RegionShape,
    dark: Boolean,
    density: Float
) {
    val fill = regionFillColor(region.level, dark)
    val stroke = regionStrokeColor(region.level, dark)
    val width = regionStrokeWidth(region.level, density)
    for (ring in region.polygons) {
        if (ring.size < 6) continue
        val pts = ArrayList<GeoPoint>(ring.size / 2)
        var i = 0
        while (i + 1 < ring.size) {
            pts.add(GeoPoint(ring[i + 1] * 1e-5, ring[i] * 1e-5))
            i += 2
        }
        val poly = Polygon(map)
        poly.setPoints(pts)
        poly.setFillColor(fill)
        poly.setStrokeColor(stroke)
        poly.setStrokeWidth(width)
        // 消费点击事件，避免弹出空白 InfoWindow
        poly.setOnClickListener { _, _, _ -> true }
        map.overlays.add(poly)
        holder.regionOverlays.add(poly)
        holder.regionLevelOverlays.getOrPut(region.level) { mutableListOf() }.add(poly)
    }
}

private fun applyAmapRegionVisibility(holder: AMapOverlayHolder, zoom: Float) {
    if (holder.regionLevelOverlays.isEmpty()) return
    val showCities = zoom >= REGION_CITY_ZOOM.toFloat()
    val showDistricts = zoom >= REGION_DISTRICT_ZOOM.toFloat()
    holder.regionLevelOverlays[1]?.forEach { it.isVisible = true }
    holder.regionLevelOverlays[2]?.forEach { it.isVisible = showCities }
    holder.regionLevelOverlays[3]?.forEach { it.isVisible = showDistricts }
}

private fun addAmapRegionPolygons(
    map: AMap,
    holder: AMapOverlayHolder,
    region: RegionShape,
    dark: Boolean,
    density: Float
) {
    val fill = regionFillColor(region.level, dark)
    val stroke = regionStrokeColor(region.level, dark)
    val width = regionStrokeWidth(region.level, density)
    for (ring in region.polygons) {
        if (ring.size < 6) continue
        val pts = ArrayList<LatLng>(ring.size / 2)
        var i = 0
        while (i + 1 < ring.size) {
            pts.add(LatLng(ring[i + 1] * 1e-5, ring[i] * 1e-5))
            i += 2
        }
        val poly = map.addPolygon(
            PolygonOptions()
                .addAll(pts)
                .fillColor(fill)
                .strokeColor(stroke)
                .strokeWidth(width)
                .zIndex(region.level.toFloat())
        )
        holder.regionOverlays.add(poly)
        holder.regionLevelOverlays.getOrPut(region.level) { mutableListOf() }.add(poly)
    }
}

/**
 * 停车地图卡片：静态缩略图，展示当前停车位置点与无地名路网。
 * 卡片内地图不可拖动/缩放、不显示地名；点击进入全屏地图（显示地名与停车位置，右下角控制栏与其它地图一致）。
 */
@Composable
fun MicarParkingMapCard(
    title: String,
    subtitle: String = "",
    point: TrackPoint?,
    markerLabel: String,
    mapEnabled: Boolean,
    mapProvider: String,
    amapKey: String,
    amapPrivacyAgreed: Boolean,
    modifier: Modifier = Modifier
) {
    val c = LocalMicarColors.current
    var fullscreen by remember { mutableStateOf(false) }
    Box(modifier = modifier.clip(PanelShape).background(c.surface2)) {
        when {
            !mapEnabled -> ParkingMapMessage("地图已在设置中关闭")
            point == null -> ParkingMapMessage("暂无实时位置")
            else -> {
                ParkingPreviewMap(point, Modifier.matchParentSize())
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable { fullscreen = true }
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(6.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(c.surface.copy(alpha = 0.86f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = c.text2,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(c.surface.copy(alpha = 0.86f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
    if (fullscreen && point != null && mapEnabled) {
        MicarParkingMapDialog(
            point = point,
            markerLabel = markerLabel,
            subtitle = subtitle,
            mapProvider = mapProvider,
            amapKey = amapKey,
            amapPrivacyAgreed = amapPrivacyAgreed,
            onDismiss = { fullscreen = false }
        )
    }
}

@Composable
private fun ParkingMapMessage(text: String) {
    val c = LocalMicarColors.current
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

/** 卡片内静态缩略图：只用 osmdroid + 无注记公开瓦片，禁用一切触摸手势 */
@Composable
private fun ParkingPreviewMap(point: TrackPoint, modifier: Modifier = Modifier) {
    val colors = LocalMicarColors.current
    val dark = colors.isDark
    val bgArgb = colors.surface2.toArgb()
    val holder = remember { OsmOverlayHolder() }
    val latestPoint by rememberUpdatedState(point)
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            initOsmConfig(ctx)
            val map = object : OsmMapView(ctx) {
                override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false
                override fun onTouchEvent(event: MotionEvent?): Boolean = false
            }
            map.setTileSource(AMapRoadNoLabelTileSource())
            runCatching {
                val tinted = TintedTilesOverlay(map.tileProvider, ctx, dark)
                map.overlayManager.setTilesOverlay(tinted)
                holder.tilesOverlay = tinted
                holder.lastDark = dark
            }
            map.setBackgroundColor(bgArgb)
            holder.lastBg = bgArgb
            map.setMultiTouchControls(false)
            map.setBuiltInZoomControls(false)
            map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            map.setTilesScaledToDpi(false)
            map.controller.setZoom(14.0)
            map.controller.setCenter(GeoPoint(latestPoint.lat, latestPoint.lng))
            map.layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            holder.mapView = map
            val marker = newParkingMarker(map, latestPoint)
            map.overlays.add(marker)
            holder.geometryOverlays.add(marker)
            map.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                if (v.width > 0 && v.height > 0) {
                    map.controller.setCenter(GeoPoint(latestPoint.lat, latestPoint.lng))
                }
            }
            runCatching { map.onResume() }
            map
        },
        update = { map ->
            runCatching {
                if (holder.lastDark != dark) {
                    holder.tilesOverlay?.setDarkMode(dark)
                    holder.lastDark = dark
                    map.invalidate()
                }
                if (holder.lastBg != bgArgb) {
                    map.setBackgroundColor(bgArgb)
                    holder.lastBg = bgArgb
                }
                val marker = holder.geometryOverlays.firstOrNull() as? Marker
                val pos = GeoPoint(latestPoint.lat, latestPoint.lng)
                if (marker != null && (marker.position.latitude != latestPoint.lat || marker.position.longitude != latestPoint.lng)) {
                    marker.position = pos
                    map.controller.setCenter(pos)
                    map.invalidate()
                }
            }
        },
        onRelease = { map ->
            holder.mapView = null
            holder.tilesOverlay = null
            runCatching {
                map.onPause()
                map.onDetach()
            }
        }
    )
}

private fun newParkingMarker(map: OsmMapView, point: TrackPoint): Marker {
    val marker = Marker(map)
    marker.position = GeoPoint(point.lat, point.lng)
    marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    marker.icon = BitmapDrawable(map.resources, carMarkerBitmap(map.context, 28)).apply {
        setBounds(0, 0, intrinsicWidth, intrinsicHeight)
    }
    return marker
}

/** 停车地图全屏视图：正常显示地名与车辆位置，右下角提供放大/缩小/重置/退出控制 */
@Composable
fun MicarParkingMapDialog(
    point: TrackPoint,
    markerLabel: String,
    subtitle: String = "",
    mapProvider: String,
    amapKey: String,
    amapPrivacyAgreed: Boolean,
    onDismiss: () -> Unit
) {
    val c = LocalMicarColors.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val controls = remember { mutableStateOf<MapControlActions?>(null) }
        var markerInfo by remember { mutableStateOf<String?>(null) }
        val locationTracker = rememberMyLocationTracker(autoStart = true)
        val myLocation = locationTracker.point.value
        val myLocationHeading = locationTracker.heading.value
        var pendingLocate by remember { mutableStateOf(false) }
        LaunchedEffect(myLocation) {
            if (myLocation != null && pendingLocate) {
                pendingLocate = false
                controls.value?.locateMyLocation()
            }
        }
        Box(modifier = Modifier.fillMaxSize().background(c.bg)) {
            MicarMapCanvas(
                lines = emptyList(),
                regionFootprint = null,
                mapProvider = mapProvider,
                amapKey = amapKey,
                amapPrivacyAgreed = amapPrivacyAgreed,
                replayPoint = null,
                onMarkerClick = { markerInfo = it },
                controls = controls,
                modifier = Modifier.fillMaxSize(),
                markerPrefix = false,
                myLocation = myLocation,
                myLocationHeading = myLocationHeading,
                parkingPoint = point,
                parkingLabel = markerLabel
            )
            MapControlBar(
                controls = controls,
                allowFullscreen = true,
                isFullscreen = true,
                resetLabel = "重置视图，回到车辆位置",
                onLocate = {
                    if (locationTracker.point.value != null) controls.value?.locateMyLocation()
                    else {
                        pendingLocate = true
                        locationTracker.request()
                    }
                },
                onToggleFullscreen = onDismiss,
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = c.text2,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .systemBarsPadding()
                        .padding(12.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.surface.copy(alpha = 0.86f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            markerInfo?.let { info ->
                MapMarkerBubble(
                    text = info,
                    onDismiss = { markerInfo = null },
                    modifier = Modifier.align(Alignment.TopCenter).systemBarsPadding()
                )
            }
        }
    }
}
