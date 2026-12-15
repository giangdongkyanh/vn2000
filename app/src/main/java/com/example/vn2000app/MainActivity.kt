package com.example.vn2000app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var map: MapView
    private lateinit var tvResult: TextView
    private lateinit var spinner: Spinner
    private lateinit var etX: EditText
    private lateinit var etY: EditText
    private lateinit var btnLayer: Button

    private var marker: Marker? = null
    private var lastPoint: GeoPoint? = null
    private var listener: LocationListener? = null

    private val locationManager by lazy { getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    private val zone: Vn2000Zone get() = Vn2000.ZONES[spinner.selectedItemPosition]

    /** Nguồn tile của Esri (miễn phí cho mục đích cá nhân/phi thương mại, cần ghi nguồn) */
    private class EsriSource(name: String, service: String, ext: String) : OnlineTileSourceBase(
        name, 0, 19, 256, ext,
        arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/$service/MapServer/tile/"),
        "Esri, HERE, Garmin, Maxar, OpenStreetMap contributors"
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String =
            baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" +
                MapTileIndex.getY(pMapTileIndex) + "/" + MapTileIndex.getX(pMapTileIndex)
    }

    // Các lớp bản đồ nền, bấm nút để chuyển lần lượt
    private val layers: List<Pair<String, ITileSource>> by lazy {
        listOf(
            "🗺 Bản đồ" to EsriSource("EsriStreet", "World_Street_Map", ".png"),
            "🛰 Vệ tinh" to EsriSource("EsriImagery", "World_Imagery", ".jpg"),
            "🌐 OSM" to TileSourceFactory.MAPNIK
        )
    }
    private var layerIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Cấu hình osmdroid: user-agent + thư mục cache nằm trong bộ nhớ ứng dụng (không cần quyền lưu trữ)
        val cfg = Configuration.getInstance()
        cfg.userAgentValue = "VN2000App/1.0 (Android; $packageName)"
        val base = File(cacheDir, "osmdroid")
        cfg.osmdroidBasePath = base
        cfg.osmdroidTileCache = File(base, "tiles")

        setContentView(buildUi())
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }

        // 1) Chọn hệ tọa độ
        spinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                Vn2000.ZONES.map { z ->
                    if (z.k0 == 0.9999) "VN-2000 · ${z.name} (KTT ${fmtCm(z.centralMeridian)})" else "VN-2000 · ${z.name}"
                }
            )
            setSelection(Vn2000.ZONES.indexOfFirst { it.name == "Hà Tĩnh" }.coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    lastPoint?.let { showPoint(it, false) } // tính lại theo hệ mới
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        panel.addView(spinner, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // 2) Hàng nút: vị trí hiện tại + đổi lớp bản đồ
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnLoc = Button(this).apply { text = "📍 Vị trí của tôi"; setOnClickListener { requestLocation() } }
        btnLayer = Button(this).apply { text = layers[0].first; setOnClickListener { toggleLayer() } }
        val btnMenu = Button(this).apply {
            text = "⋮"
            setOnClickListener { v ->
                PopupMenu(this@MainActivity, v).apply {
                    menu.add(0, 1, 0, "Giới thiệu ứng dụng")
                    menu.add(0, 2, 1, "Hướng dẫn sử dụng")
                    setOnMenuItemClickListener { item ->
                        when (item.itemId) {
                            1 -> showAbout()
                            2 -> showHelp()
                        }
                        true
                    }
                }.show()
            }
        }
        row1.addView(btnLoc, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row1.addView(btnLayer, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row1.addView(btnMenu, LinearLayout.LayoutParams(dp(52), WRAP_CONTENT))
        panel.addView(row1)

        // 3) Nhập X, Y VN2000 để hiện lên bản đồ
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val numType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        etX = EditText(this).apply { hint = "X (Bắc)"; inputType = numType; textSize = 14f }
        etY = EditText(this).apply { hint = "Y (Đông)"; inputType = numType; textSize = 14f }
        val btnGo = Button(this).apply { text = "Hiện"; setOnClickListener { goToXY() } }
        row2.addView(etX, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row2.addView(etY, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row2.addView(btnGo, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        panel.addView(row2)

        // 4) Kết quả (chạm giữ để sao chép)
        tvResult = TextView(this).apply {
            text = "Chạm vào bản đồ để lấy tọa độ VN2000"
            textSize = 14f
            setTextIsSelectable(true)
        }
        panel.addView(tvResult)
        root.addView(panel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // 5) Bản đồ
        map = MapView(this).apply {
            setTileSource(layers[0].second)
            setMultiTouchControls(true)
            controller.setZoom(14.0)
            controller.setCenter(GeoPoint(18.65, 105.77)) // vị trí mặc định (Hà Tĩnh)
        }
        val tapReceiver = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                stopLocation() // dừng bám GPS để xem điểm vừa chọn
                showPoint(p, false)
                return true
            }
            override fun longPressHelper(p: GeoPoint): Boolean = false
        }
        map.overlays.add(0, MapEventsOverlay(tapReceiver))
        root.addView(map, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        return root
    }

    private fun fmtCm(deg: Double): String {
        val d = deg.toInt()
        val m = Math.round((deg - d) * 60).toInt()
        return "${d}°${"%02d".format(m)}'"
    }

    /** Đặt marker, tính VN2000 của điểm WGS84 và hiển thị kết quả */
    private fun showPoint(p: GeoPoint, center: Boolean, extra: String = "") {
        lastPoint = p
        val z = zone
        val v = Vn2000.fromWgs84(p.latitude, p.longitude, z)

        if (marker == null) {
            marker = Marker(map).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                setOnMarkerClickListener { _, _ -> true }
            }
            map.overlays.add(marker)
        }
        marker!!.position = p
        if (center) map.controller.animateTo(p)
        map.invalidate()

        val loc = Locale.US
        tvResult.text = buildString {
            append("X (Bắc): ").append(String.format(loc, "%.2f", v.x)).append(" m\n")
            append("Y (Đông): ").append(String.format(loc, "%.2f", v.y)).append(" m\n")
            append("WGS84: ").append(String.format(loc, "%.6f, %.6f", p.latitude, p.longitude))
            if (extra.isNotEmpty()) append("\n").append(extra)
        }
    }

    /** Nhập X, Y VN2000 -> đổi sang WGS84 -> hiện trên bản đồ */
    private fun goToXY() {
        val x = etX.text.toString().replace(',', '.').toDoubleOrNull()
        val y = etY.text.toString().replace(',', '.').toDoubleOrNull()
        if (x == null || y == null) {
            Toast.makeText(this, "Hãy nhập đủ X và Y", Toast.LENGTH_SHORT).show(); return
        }
        val (lat, lon) = Vn2000.toWgs84(x, y, zone)
        if (lat !in 5.0..25.0 || lon !in 100.0..115.0) {
            Toast.makeText(this, "Điểm nằm ngoài Việt Nam – kiểm tra lại X/Y (X là Bắc, ~ 1–2 triệu) và hệ tọa độ", Toast.LENGTH_LONG).show()
            return
        }
        stopLocation()
        map.controller.setZoom(17.0)
        showPoint(GeoPoint(lat, lon), true)
    }

    private fun toggleLayer() {
        layerIndex = (layerIndex + 1) % layers.size
        map.setTileSource(layers[layerIndex].second)
        btnLayer.text = layers[layerIndex].first
    }

    // ---------------- Giới thiệu / Hướng dẫn ----------------

    private fun showAbout() {
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "1.0" }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }
        box.addView(ImageView(this).apply { setImageResource(R.drawable.logo_about) }, LinearLayout.LayoutParams(dp(72), dp(72)))
        box.addView(TextView(this).apply {
            text = "Tọa độ VN2000\nPhiên bản $version"
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(12))
        })
        box.addView(TextView(this).apply {
            textSize = 14f
            text = """
                Ứng dụng đổi và hiển thị tọa độ giữa WGS84 (GPS) và hệ tọa độ quốc gia VN-2000.

                Chức năng:
                • Chọn hệ VN-2000 theo tỉnh (múi 3°) hoặc UTM 6°
                • Lấy tọa độ VN-2000 tại vị trí hiện tại
                • Chạm bản đồ để lấy tọa độ điểm bất kỳ
                • Nhập X, Y VN-2000 để hiện điểm lên bản đồ

                Độ chính xác: dùng bộ 7 tham số toàn quốc, sai số khoảng vài mét. Chỉ mang tính tham khảo, không dùng cho công tác trắc địa, địa chính chính xác hay mục đích pháp lý.

                Dữ liệu bản đồ: Esri, HERE, Garmin, Maxar; © OpenStreetMap contributors. Thư viện bản đồ: osmdroid.
            """.trimIndent()
        })
        AlertDialog.Builder(this)
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Đóng", null)
            .show()
    }

    private fun showHelp() {
        AlertDialog.Builder(this)
            .setTitle("Hướng dẫn sử dụng")
            .setMessage(
                """
                1. Chọn tỉnh/hệ tọa độ ở ô trên cùng (Hà Tĩnh: kinh tuyến trục 105°30').
                2. Bấm "Vị trí của tôi" (cần bật GPS) để lấy tọa độ nơi bạn đang đứng.
                3. Chạm vào bản đồ để lấy tọa độ của điểm đó.
                4. Nhập X (Bắc) và Y (Đông) rồi bấm "Hiện" để xem điểm trên bản đồ.
                5. Bấm nút lớp bản đồ để chuyển giữa Bản đồ, Vệ tinh và OSM.

                X là hướng Bắc (khoảng 1–2 triệu mét), Y là hướng Đông (khoảng 500.000 m). Chạm giữ vào kết quả để sao chép.
                """.trimIndent()
            )
            .setPositiveButton("Đóng", null)
            .show()
    }

    // ---------------- Vị trí hiện tại ----------------

    private fun requestLocation() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) startLocation()
        else ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            100
        )
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) startLocation()
        else Toast.makeText(this, "Chưa được cấp quyền vị trí", Toast.LENGTH_SHORT).show()
    }

    @SuppressLint("MissingPermission")
    private fun startLocation() {
        stopLocation()
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { locationManager.isProviderEnabled(it) }
        if (providers.isEmpty()) {
            Toast.makeText(this, "Hãy bật Vị trí (GPS) trong cài đặt điện thoại", Toast.LENGTH_LONG).show()
            return
        }
        var centered = false
        providers.mapNotNull { locationManager.getLastKnownLocation(it) }
            .maxByOrNull { it.time }
            ?.let { onLocation(it, true); centered = true }

        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                onLocation(location, !centered)
                centered = true
            }
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        listener = l
        providers.forEach { locationManager.requestLocationUpdates(it, 1000L, 1f, l) }
        Toast.makeText(this, "Đang lấy vị trí…", Toast.LENGTH_SHORT).show()
    }

    private fun onLocation(loc: Location, center: Boolean) {
        val extra = if (loc.hasAccuracy()) String.format(Locale.US, "Sai số GPS: ±%.0f m", loc.accuracy) else ""
        if (center) map.controller.setZoom(17.0)
        showPoint(GeoPoint(loc.latitude, loc.longitude), center, extra)
    }

    private fun stopLocation() {
        listener?.let { locationManager.removeUpdates(it) }
        listener = null
    }

    override fun onResume() { super.onResume(); map.onResume() }
    override fun onPause() { super.onPause(); map.onPause(); stopLocation() }
}
