package com.ldstudio.micarassistant.ui.map

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.Marker as AMapMarker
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
import org.osmdroid.views.overlay.Overlay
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

private fun circleDrawable(context: Context, color: String, sizeDp: Int = 12): GradientDrawable {
    val density = context.resources.displayMetrics.density
    val size = (sizeDp * density).toInt().coerceAtLeast(12)
    val stroke = (if (sizeDp >= 16) 3 else 2) * density
    return GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(AndroidColor.parseColor(color))
        setStroke(stroke.toInt().coerceAtLeast(2), AndroidColor.WHITE)
        setBounds(0, 0, size, size)
    }
}

private fun linesKey(lines: List<TrackLine>): String {
    if (lines.isEmpty()) return ""
    return lines.joinToString("|") { line ->
        val pts = line.points
        val first = pts.firstOrNull()
        val last = pts.lastOrNull()
        "${line.tripId}:${pts.size}:${first?.lat},${first?.lng}:${last?.lat},${last?.lng}:${line.weight}"
    }
}

private class OsmOverlayHolder {
    var geometryKey: String? = null
    val geometryOverlays = mutableListOf<Overlay>()
    var replayMarker: Marker? = null
    var lastReplay: TrackPoint? = null
}

private class AMapOverlayHolder {
    var geometryKey: String? = null
    var replayMarker: AMapMarker? = null
    var lastReplay: TrackPoint? = null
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
    val holder = remember { OsmOverlayHolder() }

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
            }
        },
        update = { map ->
            runCatching {
                val key = linesKey(lines)
                if (key != holder.geometryKey) {
                    holder.geometryOverlays.forEach { map.overlays.remove(it) }
                    holder.geometryOverlays.clear()
                    holder.replayMarker?.let { map.overlays.remove(it) }
                    holder.replayMarker = null
                    holder.lastReplay = null

                    val all = mutableListOf<GeoPoint>()
                    for (line in lines) {
                        val pts = line.points.map { GeoPoint(it.lat, it.lng) }
                        if (pts.isEmpty()) continue
                        all.addAll(pts)
                        if (pts.size >= 2) {
                            val poly = Polyline(map)
                            poly.setPoints(pts)
                            poly.outlinePaint.color = AndroidColor.parseColor("#FF6700")
                            poly.outlinePaint.strokeWidth = line.weight * density
                            poly.outlinePaint.alpha = (line.opacity * 255).toInt().coerceIn(0, 255)
                            map.overlays.add(poly)
                            holder.geometryOverlays.add(poly)
                        }
                        val startMarker = newOsmMarker(map, line.start, line.startLabel.ifBlank { "起点" }, "#2F7CF6", 12)
                        map.overlays.add(startMarker)
                        holder.geometryOverlays.add(startMarker)
                        if (line.end != line.start) {
                            val endMarker = newOsmMarker(map, line.end, line.endLabel.ifBlank { "终点" }, "#E5484D", 12)
                            map.overlays.add(endMarker)
                            holder.geometryOverlays.add(endMarker)
                        }
                    }
                    holder.geometryKey = key
                    if (all.isNotEmpty()) {
                        map.post {
                            runCatching {
                                if (map.isAttachedToWindow && map.width > 0 && map.height > 0) {
                                    val first = all.first()
                                    val same = all.all { it.latitude == first.latitude && it.longitude == first.longitude }
                                    if (same) {
                                        map.controller.setCenter(first)
                                        map.controller.setZoom(15.0)
                                    } else {
                                        val box = BoundingBox.fromGeoPoints(all)
                                        map.zoomToBoundingBox(box, true, 64)
                                    }
                                }
                            }
                        }
                    }
                    map.invalidate()
                }

                val rp = replayPoint
                if (rp != null) {
                    if (holder.lastReplay != rp) {
                        val marker = holder.replayMarker
                        if (marker == null) {
                            val created = newOsmMarker(map, rp, "回放位置", "#00B8A9", 18)
                            map.overlays.add(created)
                            holder.replayMarker = created
                        } else {
                            marker.position = GeoPoint(rp.lat, rp.lng)
                        }
                        holder.lastReplay = rp
                        map.invalidate()
                    }
                } else if (holder.replayMarker != null) {
                    holder.replayMarker?.let { map.overlays.remove(it) }
                    holder.replayMarker = null
                    holder.lastReplay = null
                    map.invalidate()
                }
            }
        },
        onRelease = { map ->
            runCatching { map.onDetach() }
        }
    )
}

private fun newOsmMarker(
    map: OsmMapView,
    p: TrackPoint,
    title: String,
    color: String,
    sizeDp: Int
): Marker {
    val marker = Marker(map)
    marker.position = GeoPoint(p.lat, p.lng)
    marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    marker.icon = circleDrawable(map.context, color, sizeDp)
    marker.title = title
    return marker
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
    val holder = remember { AMapOverlayHolder() }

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

                val key = linesKey(lines)
                if (key != holder.geometryKey) {
                    map.clear()
                    holder.replayMarker = null
                    holder.lastReplay = null
                    val all = mutableListOf<LatLng>()
                    for (line in lines) {
                        val pts = line.points.map { LatLng(it.lat, it.lng) }
                        if (pts.isEmpty()) continue
                        all.addAll(pts)
                        if (pts.size >= 2) {
                            map.addPolyline(
                                PolylineOptions()
                                    .addAll(pts)
                                    .color(AndroidColor.parseColor("#FF6700"))
                                    .width(line.weight * 4f * density)
                                    .geodesic(true)
                            )
                        }
                        map.addMarker(
                            MarkerOptions()
                                .position(LatLng(line.start.lat, line.start.lng))
                                .title(line.startLabel.ifBlank { "起点" })
                        )
                        if (line.end != line.start) {
                            map.addMarker(
                                MarkerOptions()
                                    .position(LatLng(line.end.lat, line.end.lng))
                                    .title(line.endLabel.ifBlank { "终点" })
                            )
                        }
                    }
                    holder.geometryKey = key
                    if (all.isNotEmpty()) {
                        if (all.size == 1) {
                            map.moveCamera(CameraUpdateFactory.newLatLngZoom(all.first(), 15f))
                        } else {
                            val builder = LatLngBounds.Builder()
                            all.forEach { builder.include(it) }
                            map.moveCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 80))
                        }
                    }
                }

                val rp = replayPoint
                if (rp != null) {
                    if (holder.lastReplay != rp) {
                        val pos = LatLng(rp.lat, rp.lng)
                        val marker = holder.replayMarker
                        if (marker == null) {
                            holder.replayMarker = map.addMarker(
                                MarkerOptions()
                                    .position(pos)
                                    .title("回放位置")
                                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_CYAN))
                                    .zIndex(200f)
                            )
                        } else {
                            marker.position = pos
                        }
                        holder.lastReplay = rp
                    }
                } else if (holder.replayMarker != null) {
                    holder.replayMarker?.remove()
                    holder.replayMarker = null
                    holder.lastReplay = null
                }
            }
        },
        onRelease = { view ->
            if (view is AMapView) runCatching { view.onDestroy() }
        }
    )
}
