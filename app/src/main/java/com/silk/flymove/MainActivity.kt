package com.silk.flymove

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.location.*
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.TilesOverlay
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.*

private val BgColor = Color(0xFF0B0E14)
private val PanelColor = Color(0xFF141923)
private val NeonCyan = Color(0xFF00F0FF)
private val NeonGreen = Color(0xFF00FF9D)
private val NeonPink = Color(0xFFFF2A85)
private val TextLight = Color(0xFFF1F5F9)
private val TextMuted = Color(0xFF94A3B8)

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
        val btn = android.widget.Button(this).apply { text = "🕹"; textSize = 28f }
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

private class MapHolder {
    var map: MapView? = null
    var targetMarker: Marker? = null
    var meMarker: Marker? = null
    var lastCentered: Pair<Double, Double>? = null
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // (1) osmdroid 초기화: 타일 캐시/UA 설정을 MapView 생성 전에 끝낸다.
        val cfg = Configuration.getInstance()
        cfg.load(applicationContext, getSharedPreferences("osmdroid_prefs", MODE_PRIVATE))
        cfg.userAgentValue = packageName
        val basePath = File(cacheDir, "osmdroid").apply { mkdirs() }
        cfg.osmdroidBasePath = basePath
        cfg.osmdroidTileCache = File(basePath, "tiles").apply { mkdirs() }

        // 앱 시작 시 위치 권한이 있으면 마지막으로 알려진 실제 위치를 초기 위치로 잡는다 (없으면 시청 좌표 유지).
        applyLastKnownLocation(applicationContext)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = NeonCyan,
                    background = BgColor,
                    surface = PanelColor,
                    onPrimary = BgColor,
                    onBackground = TextLight,
                    onSurface = TextLight
                )
            ) {
                FlyMoveScreen()
            }
        }
    }

    fun go(speed: Double, setStatus: (String) -> Unit) {
        if (Loc.targetLat == null) { setStatus("먼저 장소를 검색하거나 지도를 탭해 목표를 정하세요"); return }
        Loc.speedMps = speed; Loc.moving = true
        try { Loc.push(this); startService(Intent(this, MoveService::class.java)); setStatus("이동 중…") }
        catch (e: Exception) { setStatus("모의 위치 앱 설정이 필요해요") }
    }
}

@Composable
private fun FlyMoveScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? MainActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var places by remember { mutableStateOf<List<Place>>(emptyList()) }
    var status by remember { mutableStateOf("장소를 검색하거나 지도를 탭해 목표를 정하세요") }
    val holder = remember { MapHolder() }

    // 지도 마커·카메라가 즉시 반응하도록 Compose 상태로도 목표/내 위치를 관리한다.
    var targetPoint by remember { mutableStateOf<GeoPoint?>(null) }
    var mePoint by remember { mutableStateOf<GeoPoint?>(GeoPoint(Loc.lat, Loc.lng)) }
    var isDarkMap by remember { mutableStateOf(false) } // 기본값: 일반(밝은 표준 OSM) 지도, 컬러 필터 없음
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // (3) 런타임 권한 요청
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (!granted) status = "위치 권한을 허용해 주세요"
        else if (applyLastKnownLocation(context)) {
            val gp = GeoPoint(Loc.lat, Loc.lng)
            mePoint = gp
            holder.meMarker?.position = gp
            holder.map?.controller?.animateTo(gp)
            holder.map?.invalidate()
        }
    }
    LaunchedEffect(Unit) {
        val wanted = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (wanted.isNotEmpty()) permissionLauncher.launch(wanted.toTypedArray())
    }

    // 이동 중에는 초록(내 위치) 마커가 지도에 실시간으로 따라오게 한다.
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(500)
            if (Loc.moving) {
                val gp = GeoPoint(Loc.lat, Loc.lng)
                mePoint = gp
                holder.meMarker?.position = gp
                holder.map?.invalidate()
            }
        }
    }

    // (2) MapView 수명주기 연결
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> holder.map?.onResume()
                Lifecycle.Event.ON_PAUSE -> holder.map?.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            holder.map?.onDetach()
        }
    }

    fun applyTarget(lat: Double, lng: Double, label: String) {
        Loc.targetLat = lat; Loc.targetLng = lng
        val gp = GeoPoint(lat, lng)
        targetPoint = gp
        holder.targetMarker?.apply {
            position = gp
            title = label
            showInfoWindow()
        }
        holder.map?.controller?.setZoom(16.5)
        holder.map?.controller?.animateTo(gp)
        holder.map?.invalidate()
        status = "목표: $label"
    }

    fun doSearch() {
        val q = query.trim()
        // 검색 결과와 지도가 키보드에 가리지 않도록 키보드를 닫고 포커스를 해제한다.
        keyboardController?.hide()
        focusManager.clearFocus()
        if (q.isEmpty()) { status = "장소 이름이나 위도, 경도를 입력하세요"; return }
        scope.launch {
            status = "검색 중…"
            places = emptyList()
            val found = searchPlaces(context, q)
            when {
                found.isEmpty() -> {
                    places = emptyList()
                    status = "검색 결과가 없어요"
                }
                found.size == 1 -> {
                    // 결과가 정확히 1건이면 목록 없이 바로 목표로 이동
                    places = emptyList()
                    applyTarget(found[0].lat, found[0].lng, found[0].name)
                }
                else -> {
                    places = found
                    status = "결과를 눌러 목표를 정하세요"
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(BgColor)
            .systemBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // 헤더
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
            Text("FLYMOVE", color = NeonCyan, fontSize = 18.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
            Spacer(Modifier.width(8.dp))
            Text("모의 위치 · 조이스틱", color = TextMuted, fontSize = 12.sp)
        }

        // 검색 바
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("장소 검색 또는 위도, 경도", color = TextMuted, fontSize = 14.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyan,
                    unfocusedBorderColor = TextMuted.copy(alpha = 0.35f),
                    focusedTextColor = TextLight,
                    unfocusedTextColor = TextLight,
                    focusedContainerColor = PanelColor,
                    unfocusedContainerColor = PanelColor,
                    cursorColor = NeonCyan
                )
            )
            Spacer(Modifier.width(8.dp))
            NeonButton("검색", Modifier.width(76.dp), accent = NeonCyan, fontSize = 15, onClick = { doSearch() })
        }

        // 검색 결과
        if (places.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 132.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PanelColor)
                    .border(1.dp, NeonCyan.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            ) {
                items(places) { p ->
                    TextButton(
                        onClick = {
                            applyTarget(p.lat, p.lng, p.name)
                            places = emptyList()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            p.name,
                            color = TextLight,
                            fontSize = 14.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // 지도 영역: weight(1f)로 남은 공간을 전부 차지해 하단 버튼이 잘리지 않게 한다.
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, NeonCyan.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
        ) {
            AndroidView(
                factory = { ctx ->
                    val mv = MapView(ctx)
                    holder.map = mv
                    mv.setTileSource(TileSourceFactory.MAPNIK)
                    // 기본은 컬러 필터 없는 밝은 표준 OSM 지도. 야간 모드일 때만 반전 필터를 적용한다.
                    if (isDarkMap) mv.overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
                    mv.setMultiTouchControls(true)
                    mv.controller.setZoom(16.0)
                    mv.controller.setCenter(GeoPoint(Loc.lat, Loc.lng))

                    // 현재 위치 마커
                    val me = Marker(mv).apply {
                        position = mePoint ?: GeoPoint(Loc.lat, Loc.lng)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        title = "현재 위치"
                    }
                    me.icon = me.icon?.mutate()?.apply { setTint(NeonGreen.toArgb()) }
                    holder.meMarker = me

                    // 목표 마커
                    val tgt = Marker(mv).apply {
                        val tLat = Loc.targetLat; val tLng = Loc.targetLng
                        if (tLat != null && tLng != null) position = GeoPoint(tLat, tLng)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        title = "목표"
                    }
                    tgt.icon = tgt.icon?.mutate()?.apply { setTint(NeonPink.toArgb()) }
                    holder.targetMarker = tgt

                    // 지도 탭 → 목표/마커/상태 텍스트 즉시 갱신
                    val events = MapEventsOverlay(object : MapEventsReceiver {
                        override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                            val label = String.format(Locale.US, "%.5f, %.5f", p.latitude, p.longitude)
                            Loc.targetLat = p.latitude; Loc.targetLng = p.longitude
                            val gp = GeoPoint(p.latitude, p.longitude)
                            targetPoint = gp
                            tgt.position = gp; tgt.title = label
                            status = "목표: $label"
                            mv.invalidate()
                            return true
                        }
                        override fun longPressHelper(p: GeoPoint): Boolean = false
                    })

                    mv.overlays.add(events)
                    mv.overlays.add(tgt)
                    mv.overlays.add(me)
                    mv
                },
                update = { mv ->
                    mePoint?.let { holder.meMarker?.position = it }
                    targetPoint?.let { holder.targetMarker?.position = it }
                    mv.invalidate()
                },
                modifier = Modifier.fillMaxSize()
            )

            // 지도 스타일 토글: 기본은 일반, 누르면 야간(색 반전)
            TextButton(
                onClick = {
                    isDarkMap = !isDarkMap
                    holder.map?.let { mv ->
                        mv.overlayManager.tilesOverlay.setColorFilter(
                            if (isDarkMap) TilesOverlay.INVERT_COLORS else null
                        )
                        mv.invalidate()
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x99000000)),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
            ) {
                Text(if (isDarkMap) "일반" else "야간", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // 상태 텍스트
        Text(
            status,
            color = TextMuted,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
        )

        // 이동 속도 4버튼: 한 줄에 4개, 글자 잘림 없이 표시
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SpeedBtn("걷기", Modifier.weight(1f), NeonCyan) { activity?.go(1.4) { status = it } }
            SpeedBtn("달리기", Modifier.weight(1f), NeonGreen) { activity?.go(3.5) { status = it } }
            SpeedBtn("자전거", Modifier.weight(1f), NeonCyan) { activity?.go(6.0) { status = it } }
            SpeedBtn("자동차", Modifier.weight(1f), NeonPink) { activity?.go(14.0) { status = it } }
        }

        // 순간이동 / 정지
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NeonButton(
                "순간이동",
                Modifier.weight(1f),
                accent = NeonGreen,
                solid = true,
                fontSize = 15
            ) {
                val tLat = Loc.targetLat; val tLng = Loc.targetLng
                if (tLat == null || tLng == null) status = "먼저 장소를 검색하거나 지도를 탭해 목표를 정하세요"
                else {
                    Loc.lat = tLat; Loc.lng = tLng
                    val gp = GeoPoint(tLat, tLng)
                    mePoint = gp
                    holder.meMarker?.position = gp
                    holder.map?.controller?.animateTo(gp)
                    holder.map?.invalidate()
                    status = try { Loc.push(context); "이동했어요!" } catch (e: Exception) { "모의 위치 앱 설정이 필요해요. 아래 버튼을 눌러주세요" }
                }
            }
            NeonButton("정지", Modifier.weight(1f), accent = NeonPink, solid = true, fontSize = 15) {
                Loc.moving = false; Loc.speedMps = 0.0; status = "멈췄어요"
            }
        }

        // 조이스틱 / 모의 위치 설정
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NeonButton("조이스틱 켜기", Modifier.weight(1f), accent = NeonCyan, fontSize = 14) {
                if (!Settings.canDrawOverlays(context)) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    status = "다른 앱 위에 표시를 허용하고 돌아오세요"
                } else {
                    context.startService(Intent(context, JoystickService::class.java))
                    status = "조이스틱을 밀어 이동하세요"
                }
            }
            NeonButton("모의 위치 설정", Modifier.weight(1f), accent = NeonCyan, fontSize = 14) {
                try { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                catch (e: Exception) { status = "설정에서 개발자 옵션을 켜주세요" }
                status = "개발자 옵션에서 '모의 위치 앱 선택' → FlyMove 선택"
            }
        }
    }
}

@Composable
private fun NeonButton(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = NeonCyan,
    solid: Boolean = false,
    fontSize: Int = 15,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (solid) accent else PanelColor,
            contentColor = if (solid) BgColor else accent
        ),
        border = BorderStroke(1.dp, accent.copy(alpha = if (solid) 1f else 0.65f)),
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)
    ) {
        Text(
            text,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
    }
}

@Composable
private fun SpeedBtn(text: String, modifier: Modifier = Modifier, accent: Color = NeonCyan, onClick: () -> Unit) {
    NeonButton(text, modifier, accent = accent, solid = false, fontSize = 14, onClick = onClick)
}

// (5) "위도, 경도" 직접 입력 파싱
fun parseLatLng(input: String): Pair<Double, Double>? {
    val parts = input.trim().replace("，", ",").split(Regex("[,\\s]+")).filter { it.isNotEmpty() }
    if (parts.size != 2) return null
    val lat = parts[0].toDoubleOrNull() ?: return null
    val lng = parts[1].toDoubleOrNull() ?: return null
    if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
    return lat to lng
}

private fun Address.toPlace(fallback: String): Place =
    Place(getAddressLine(0) ?: fallback, latitude, longitude)

private const val NOMINATIM_SEARCH_URL = "https://nominatim.openstreetmap.org/search"
private const val SEARCH_USER_AGENT = "com.silk.flymove"

// OSM Nominatim 검색 (지하철역·상호명 등 한글 장소 검색 정확도 보완). 타임아웃 5초.
private fun nominatimSearch(query: String): List<Place> {
    var conn: HttpURLConnection? = null
    return try {
        val url = URL(
            "$NOMINATIM_SEARCH_URL?format=json&limit=8&accept-language=ko&q=" +
                URLEncoder.encode(query, "UTF-8")
        )
        val c = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 5000
            setRequestProperty("User-Agent", SEARCH_USER_AGENT)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Language", "ko")
        }
        conn = c
        if (c.responseCode !in 200..299) return emptyList()
        val body = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val arr = JSONArray(body)
        val out = ArrayList<Place>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val lat = o.optString("lat").toDoubleOrNull() ?: continue
            val lng = o.optString("lon").toDoubleOrNull() ?: continue
            val display = o.optString("display_name").takeIf { it.isNotBlank() }
            val shortName = o.optString("name").takeIf { it.isNotBlank() }
            out.add(Place(display ?: shortName ?: query, lat, lng))
        }
        out
    } catch (e: Exception) {
        emptyList()
    } finally {
        conn?.disconnect()
    }
}

// Geocoder 검색 (API 33+ 비동기 리스너 / 하위 버전 동기 호출)
private suspend fun geocoderSearch(ctx: Context, trimmed: String): List<Place> {
    if (!Geocoder.isPresent()) return emptyList()
    return try {
        val geocoder = Geocoder(ctx, Locale.KOREA)
        if (Build.VERSION.SDK_INT >= 33) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocationName(trimmed, 8, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (cont.isActive) cont.resume(addresses.map { it.toPlace(trimmed) })
                    }
                    override fun onError(errorMessage: String?) {
                        if (cont.isActive) cont.resume(emptyList())
                    }
                })
            }
        } else {
            @Suppress("DEPRECATION")
            val results = geocoder.getFromLocationName(trimmed, 8) ?: emptyList()
            results.map { it.toPlace(trimmed) }
        }
    } catch (e: Exception) { emptyList() }
}

// 앞선 목록(Nominatim)을 우선 두고, 같은 좌표(약 20m 이내)는 중복으로 제거한다.
private fun mergePlaces(primary: List<Place>, secondary: List<Place>): List<Place> {
    val out = ArrayList<Place>()
    for (p in primary + secondary) {
        val dup = out.any { o -> abs(o.lat - p.lat) < 0.0002 && abs(o.lng - p.lng) < 0.0002 }
        if (!dup) out.add(p)
    }
    return out
}

// 장소 검색: 위도·경도 직접 입력 → Nominatim(OSM) + Geocoder 병행 조회 후 중복 좌표 제거
suspend fun searchPlaces(ctx: Context, q: String): List<Place> {
    val trimmed = q.trim()
    if (trimmed.isEmpty()) return emptyList()
    parseLatLng(trimmed)?.let { return listOf(Place(String.format(Locale.US, "%.5f, %.5f", it.first, it.second), it.first, it.second)) }
    return withContext(Dispatchers.IO) {
        coroutineScope {
            val nominatim = async {
                try { nominatimSearch(trimmed) } catch (e: Exception) { emptyList() }
            }
            val geocoded = async {
                try { withTimeoutOrNull(6000L) { geocoderSearch(ctx, trimmed) } ?: emptyList() }
                catch (e: Exception) { emptyList() }
            }
            mergePlaces(nominatim.await(), geocoded.await())
        }
    }
}

// 위치 권한이 있으면 마지막으로 알려진 위치(GPS/네트워크)를 초기 위치로 사용한다.
fun applyLastKnownLocation(ctx: Context): Boolean {
    try {
        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return false
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (p in providers) {
            val loc = try { lm.getLastKnownLocation(p) } catch (e: Exception) { null } ?: continue
            val cur = best
            if (cur == null || loc.time > cur.time) best = loc
        }
        val loc = best ?: return false
        Loc.lat = loc.latitude
        Loc.lng = loc.longitude
        return true
    } catch (e: Exception) {
        return false
    }
}
