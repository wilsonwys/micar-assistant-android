package com.ldstudio.micarassistant.ui.map

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.MapView as AMapView
import com.amap.api.maps.MapsInitializer
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.PolylineOptions
import com.ldstudio.micarassistant.domain.TrackLine
import com.ldstudio.micarassistant.domain.TrackPoint
import com.ldstudio.micarassistant.ui.theme.LocalMicarColors
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView as OsmMapView
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File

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

private fun circleDrawable(context: Context, color: String): GradientDrawable {
    val density = context.resources.displayMetrics.density
    val size = (12 * density).toInt().coerceAtLeast(12)
    return GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(AndroidColor.parseColor(color))
        setStroke((2 * density).toInt().coerceAtLeast(2), AndroidColor.WHITE)
        setBounds(0, 0, size, size)
    }
}

@Composable
fun MicarMap(
    lines: List<TrackLine>,
    mapEnabled: Boolean,
    mapProvider: String,
    amapKey: String,
    amapPrivacyAgreed: Boolean,
    modifier: Modifier = Modifier,
    replayPoint: TrackPoint? = null,
    height: Int = 260
) {
    val c = LocalMicarColors.current
    val shape = RoundedCornerShape(12.dp)
    val boxModifier = modifier.fillMaxWidth().height(height.dp).clip(shape).background(c.surface2)
    if (!mapEnabled) {
        Box(boxModifier, contentAlignment = Alignment.Center) {
            Text("地图已在设置中关闭", style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        return
    }
    val useAmap = mapProvider == "amap" && amapKey.isNotBlank() && amapPrivacyAgreed
    if (useAmap) {
        AMapComposable(
            lines = lines,
            amapKey = amapKey,
            replayPoint = replayPoint,
            modifier = boxModifier
        )
    } else {
        OSMDroidComposable(
            lines = lines,
            replayPoint = replayPoint,
            modifier = boxModifier
        )
    }
}

@Composable
private fun OSMDroidComposable(
    lines: List<TrackLine>,
    replayPoint: TrackPoint?,
    modifier: Modifier
) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    var mapView by remember { mutableStateOf<OsmMapView?>(null) }
    var lastFitKey by remember { mutableStateOf("") }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            initOsmConfig(ctx)
            OsmMapView(ctx).apply {
                setTileSource(AMapPublicTileSource())
                setMultiTouchControls(true)
                setBuiltInZoomControls(false)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                controller.setZoom(14.0)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                mapView = this
            }
        },
        update = { map ->
            map.overlays.clear()
            val all = mutableListOf<GeoPoint>()
            for (line in lines) {
                val pts = line.points.map { GeoPoint(it.lat, it.lng) }
                if (pts.isEmpty()) continue
                all.addAll(pts)
                val poly = Polyline(map)
                poly.setPoints(pts)
                poly.outlinePaint.color = AndroidColor.parseColor("#FF6700")
                poly.outlinePaint.strokeWidth = line.weight * density
                poly.outlinePaint.alpha = (line.opacity * 255).toInt().coerceIn(0, 255)
                map.overlays.add(poly)
                addOsmMarker(map, line.start, line.startLabel.ifBlank { "起点" }, "#2F7CF6")
                addOsmMarker(map, line.end, line.endLabel.ifBlank { "终点" }, "#E5484D")
            }
            replayPoint?.let { addOsmMarker(map, it, "回放位置", "#3ECFAF") }
            val key = lines.joinToString("|") { "${it.tripId}:${it.points.size}" }
            if (all.isNotEmpty() && key != lastFitKey) {
                lastFitKey = key
                val box = BoundingBox.fromGeoPoints(all)
                map.post { map.zoomToBoundingBox(box, true, 64) }
            }
            map.invalidate()
        },
        onRelease = { it.onDetach() }
    )
}

private fun addOsmMarker(map: OsmMapView, p: TrackPoint, title: String, color: String) {
    val marker = Marker(map)
    marker.position = GeoPoint(p.lat, p.lng)
    marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    marker.icon = circleDrawable(map.context, color)
    marker.title = title
    map.overlays.add(marker)
}

@Composable
private fun AMapComposable(
    lines: List<TrackLine>,
    amapKey: String,
    replayPoint: TrackPoint?,
    modifier: Modifier
) {
    val context = LocalContext.current
    val dark = LocalMicarColors.current.isDark
    val density = context.resources.displayMetrics.density
    var lastFitKey by remember { mutableStateOf("") }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            runCatching {
                MapsInitializer.updatePrivacyShow(ctx, true, true)
                MapsInitializer.updatePrivacyAgree(ctx, true)
                MapsInitializer.setApiKey(amapKey)
                AMapView(ctx).apply {
                    onCreate(null)
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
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
            runCatching {
                map.uiSettings.isZoomControlsEnabled = false
                map.uiSettings.isCompassEnabled = false
                map.uiSettings.isMyLocationButtonEnabled = false
                map.mapType = if (dark) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
                map.clear()
                val all = mutableListOf<LatLng>()
                for (line in lines) {
                    val pts = line.points.map { LatLng(it.lat, it.lng) }
                    if (pts.isEmpty()) continue
                    all.addAll(pts)
                    map.addPolyline(
                        PolylineOptions()
                            .addAll(pts)
                            .color(AndroidColor.parseColor("#FF6700"))
                            .width(line.weight * 4f * density)
                            .geodesic(true)
                    )
                    map.addMarker(
                        MarkerOptions()
                            .position(LatLng(line.start.lat, line.start.lng))
                            .title(line.startLabel.ifBlank { "起点" })
                    )
                    map.addMarker(
                        MarkerOptions()
                            .position(LatLng(line.end.lat, line.end.lng))
                            .title(line.endLabel.ifBlank { "终点" })
                    )
                }
                replayPoint?.let {
                    map.addMarker(
                        MarkerOptions()
                            .position(LatLng(it.lat, it.lng))
                            .title("回放位置")
                    )
                }
                val key = lines.joinToString("|") { "${it.tripId}:${it.points.size}" }
                if (all.isNotEmpty() && key != lastFitKey) {
                    lastFitKey = key
                    if (all.size == 1) {
                        map.moveCamera(CameraUpdateFactory.newLatLngZoom(all.first(), 15f))
                    } else {
                        val builder = LatLngBounds.Builder()
                        all.forEach { builder.include(it) }
                        map.moveCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 80))
                    }
                }
            }
        },
        onRelease = { view ->
            if (view is AMapView) runCatching { view.onDestroy() }
        }
    )
}
