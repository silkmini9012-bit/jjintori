package com.silk.flymove

import android.app.*
import android.content.*
import android.graphics.PixelFormat
import android.location.*
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.webkit.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import org.json.JSONArray
import java.net.*
import kotlin.math.*

object Loc {
    var lat = 37.5665; var lng = 126.9780
    var targetLat: Double? = null; var targetLng: Double? = null
    var speedMps = 0.0; var bearing = 0.0; var moving = false
    fun push(ctx: Context) {
        val lm = ctx.getSystemService(LocationManager::class.java)
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try { lm.addTestProvider(p, false, false, false, false, true, true, true, 1, 1) } catch (e: Exception) {}
            try { lm.setTestProviderEnabled(p, true) } catch (e: Exception) {}
            val loc = Location(p).apply {
                latitude = lat; longitude = lng; altitude = 30.0; accuracy = 3f
                time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                speed = speedMps.toFloat(); bearing = Loc.bearing.toFloat()
            }
            try { lm.setTestProviderLocation(p, loc) } catch (e: Exception) { throw e }
        }
    }
    fun step(dt: Double) {
        val tLat = targetLat; val tLng = targetLng
        if (tLat != null && tLng != null && speedMps > 0) {
            val dLat = tLat - lat; val dLng = (tLng - lng) * cos(Math.toRadians(lat))
            val dist = sqrt(dLat*dLat + dLng*dLng) * 111320.0
            if (dist < speedMps * dt) { lat = tLat; lng = tLng; moving = false; speedMps = 0.0; return }
            bearing = (Math.toDegrees(atan2(dLng, dLat)) + 360) % 360
        }
        val d = speedMps * dt
        lat += d * cos(Math.toRadians(bearing)) / 111320.0
        lng += d * sin(Math.toRadians(bearing)) / (111320.0 * cos(Math.toRadians(lat)))
    }
}

class MoveService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main)
    override fun onBind(i: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("fly", "FlyMove", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "fly").setContentTitle("FlyMove 이동 중").setSmallIcon(android.R.drawable.ic_menu_mylocation).build()
        startForeground(1, n)
        scope.launch {
            while (isActive) {
                if (Loc.moving) { Loc.step(1.0); try { Loc.push(this@MoveService) } catch (e: Exception) {} }
                delay(1000)
            }
        }
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}

class JoystickService : Service() {
    private var wm: WindowManager? = null; private var view: View? = null
    override fun onBind(i: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        val btn = Button(this).apply { text = "🕹"; textSize = 28f }
        var downX = 0f; var downY = 0f
        btn.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (sqrt(dx*dx + dy*dy) > 30) {
                        Loc.bearing = (Math.toDegrees(atan2(dx.toDouble(), -dy.toDouble())) + 360) % 360
                        Loc.targetLat = null; Loc.targetLng = null
                        if (Loc.speedMps == 0.0) Loc.speedMps = 1.4
                        Loc.moving = true
                        startService(Intent(this, MoveService::class.java))
                    }
                    true
                }
                MotionEvent.ACTION_UP -> { Loc.moving = false; Loc.speedMps = 0.0; true }
                else -> false
            }
        }
        val params = WindowManager.LayoutParams(180, 180,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        params.gravity = Gravity.BOTTOM or Gravity.START; params.x = 40; params.y = 200
        view = btn; wm?.addView(btn, params)
    }
    override fun onDestroy() { view?.let { wm?.removeView(it) }; super.onDestroy() }
}

data class Place(val name: String, val lat: Double, val lng: Double)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF00F0FF), background = androidx.compose.ui.graphics.Color(0xFF0B0E14), surface = androidx.compose.ui.graphics.Color(0xFF141923), onPrimary = androidx.compose.ui.graphics.Color(0xFF0B0E14), onBackground = androidx.compose.ui.graphics.Color(0xFFF1F5F9), onSurface = androidx.compose.ui.graphics.Color(0xFFF1F5F9))) {
                var query by remember { mutableStateOf("") }
                var places by remember { mutableStateOf<List<Place>>(emptyList()) }
                var status by remember { mutableStateOf("장소를 검색하거나 지도를 움직여 목표를 정하세요") }
                var mapHtml by remember { mutableStateOf(mapEmbed(Loc.lat, Loc.lng)) }
                val scope = rememberCoroutineScope()
                Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF0B0E14)).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(12.dp)) {
                    Row {
                        OutlinedTextField(query, { query = it }, Modifier.weight(1f), label = { Text("장소 검색", fontSize = 20.sp) }, singleLine = true)
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            scope.launch {
                                status = "검색 중…"
                                places = withContext(Dispatchers.IO) { searchPlaces(this@MainActivity, query) }
                                status = if (places.isEmpty()) "검색 결과가 없어요" else "결과를 눌러 목표를 정하세요"
                            }
                        }, Modifier.height(52.dp)) { Text("🔍 검색", fontSize = 22.sp) }
                    }
                    LazyColumn(Modifier.heightIn(max = 180.dp)) {
                        items(places) { p ->
                            Button(onClick = {
                                Loc.targetLat = p.lat; Loc.targetLng = p.lng
                                mapHtml = mapEmbed(p.lat, p.lng); status = "목표: ${p.name}"
                            }, Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Text(p.name, fontSize = 18.sp) }
                        }
                    }
                    AndroidView(factory = { ctx ->
                        org.osmdroid.config.Configuration.getInstance().userAgentValue = "FlyMoveApp/1.0"
                        org.osmdroid.views.MapView(ctx).apply {
                            setTileSource(GoogleTileSource())
                            setMultiTouchControls(true)
                            controller.setZoom(16.0)
                            controller.setCenter(org.osmdroid.util.GeoPoint(Loc.lat, Loc.lng))
                            val marker = org.osmdroid.views.overlay.Marker(this)
                            marker.position = org.osmdroid.util.GeoPoint(Loc.lat, Loc.lng)
                            marker.setAnchor(org.osmdroid.views.overlay.Marker.ANCHOR_CENTER, org.osmdroid.views.overlay.Marker.ANCHOR_BOTTOM)
                            overlays.add(marker)
                            overlays.add(object : org.osmdroid.views.overlay.Overlay() {
                                override fun onSingleTapConfirmed(e: MotionEvent, mapView: org.osmdroid.views.MapView): Boolean {
                                    val gp = mapView.projection.fromPixels(e.x.toInt(), e.y.toInt()) as org.osmdroid.util.GeoPoint
                                    Loc.targetLat = gp.latitude; Loc.targetLng = gp.longitude
                                    marker.position = gp; mapView.invalidate()
                                    return true
                                }
                            })
                            tag = marker
                        }
                    }, update = { mv ->
                        val tLat = Loc.targetLat; val tLng = Loc.targetLng
                        if (tLat != null && tLng != null) {
                            val gp = org.osmdroid.util.GeoPoint(tLat, tLng)
                            (mv.tag as? org.osmdroid.views.overlay.Marker)?.position = gp
                            mv.controller.setCenter(gp); mv.invalidate()
                        }
                    }, modifier = Modifier.fillMaxWidth().height(340.dp))
                    Text(status, fontSize = 18.sp)
                    Row {
                        BigBtn("순간이동", Modifier.weight(1f)) {
                            val tLat = Loc.targetLat; val tLng = Loc.targetLng
                            if (tLat == null || tLng == null) status = "먼저 장소를 검색해 목표를 정하세요"
                            else { Loc.lat = tLat; Loc.lng = tLng; status = try { Loc.push(this@MainActivity); "이동했어요!" } catch (e: Exception) { "모의 위치 앱 설정이 필요해요. 아래 버튼을 눌러주세요" } }
                        }
                        BigBtn("정지", Modifier.weight(1f)) { Loc.moving = false; Loc.speedMps = 0.0; status = "멈췄어요" }
                    }
                    Row {
                        BigBtn("걷기", Modifier.weight(1f)) { go(1.4) { status = it } }
                        BigBtn("달리기", Modifier.weight(1f)) { go(3.5) { status = it } }
                    }
                    Row {
                        BigBtn("자전거", Modifier.weight(1f)) { go(6.0) { status = it } }
                        BigBtn("자동차", Modifier.weight(1f)) { go(14.0) { status = it } }
                    }
                    Row {
                        BigBtn("조이스틱 켜기", Modifier.weight(1f)) {
                            if (!Settings.canDrawOverlays(this@MainActivity)) {
                                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                                status = "다른 앱 위에 표시를 허용하고 돌아오세요"
                            } else { startService(Intent(this@MainActivity, JoystickService::class.java)); status = "조이스틱을 밀어 이동하세요" }
                        }
                        BigBtn("모의 위치 설정", Modifier.weight(1f)) {
                            try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                            catch (e: Exception) { status = "설정에서 개발자 옵션을 켜주세요" }
                            status = "개발자 옵션에서 '모의 위치 앱 선택' → FlyMove 선택"
                        }
                    }
                }
            }
        }
    }
    private fun go(speed: Double, setStatus: (String) -> Unit) {
        if (Loc.targetLat == null) { setStatus("먼저 장소를 검색해 목표를 정하세요"); return }
        Loc.speedMps = speed; Loc.moving = true
        try { Loc.push(this); startService(Intent(this, MoveService::class.java)); setStatus("이동 중…") }
        catch (e: Exception) { setStatus("모의 위치 앱 설정이 필요해요") }
    }
}

@Composable
fun BigBtn(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.padding(4.dp).height(52.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) { Text(text, fontSize = 17.sp, maxLines = 1) }
}

fun mapEmbed(lat: Double, lng: Double) = """
<html><head><meta name=viewport content='width=device-width,initial-scale=1'>
<link rel=stylesheet href='leaflet.css'>
<script src='leaflet.js'></script>
<style>html,body,#map{margin:0;height:100%;width:100%}</style></head>
<body><div id=map></div><script>
var map=L.map('map').setView([$lat,$lng],16);
L.tileLayer('https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png',{maxZoom:19,subdomains:'abcd',attribution:'CARTO'}).addTo(map);
var marker=L.marker([$lat,$lng]).addTo(map);
map.on('click',function(e){marker.setLatLng(e.latlng); if(window.Android) Android.onMapTap(e.latlng.lat,e.latlng.lng);});
</script></body></html>
"""
fun searchPlaces(ctx: Context, q: String): List<Place> {
    if (q.isBlank()) return emptyList()
    return try {
        @Suppress("DEPRECATION")
        val results = Geocoder(ctx, java.util.Locale.KOREA).getFromLocationName(q, 8) ?: emptyList()
        results.map { a -> Place(a.getAddressLine(0) ?: q, a.latitude, a.longitude) }
    } catch (e: Exception) { emptyList() }
}

class GoogleTileSource : org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase("Google", 0, 20, 256, ".png", arrayOf("https://mt1.google.com")) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = org.osmdroid.util.MapTileIndex.getZoom(pMapTileIndex)
        val x = org.osmdroid.util.MapTileIndex.getX(pMapTileIndex)
        val y = org.osmdroid.util.MapTileIndex.getY(pMapTileIndex)
        return "https://mt${(x + y) % 4}.google.com/vt/lyrs=m&x=$x&y=$y&z=$z"
    }
}
