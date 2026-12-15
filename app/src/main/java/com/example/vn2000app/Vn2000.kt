package com.example.vn2000app

import kotlin.math.*

/** Một "hệ tọa độ" để chọn: tên, kinh tuyến trục (độ), hệ số tỷ lệ k0 */
data class Vn2000Zone(val name: String, val centralMeridian: Double, val k0: Double)

/** Quy ước VN2000: X = hướng Bắc (Northing), Y = hướng Đông (Easting) */
data class Vn2000Point(val x: Double, val y: Double)

object Vn2000 {

    // ---- Danh sách hệ tọa độ (múi 3°, k0 = 0,9999 theo tỉnh; múi 6° UTM, k0 = 0,9996) ----
    // Kinh tuyến trục theo Thông tư 973/2001/TT-TCĐC. Hãy đối chiếu lại với văn bản đang có hiệu lực.
    val ZONES: List<Vn2000Zone> = listOf(
        "An Giang" to 104.75, "Bà Rịa - Vũng Tàu" to 107.75, "Bắc Giang" to 107.0,
        "Bắc Kạn" to 106.5, "Bạc Liêu" to 105.0, "Bắc Ninh" to 105.5, "Bến Tre" to 105.75,
        "Bình Định" to 108.25, "Bình Dương" to 105.75, "Bình Phước" to 106.25,
        "Bình Thuận" to 108.5, "Cà Mau" to 104.5, "Cần Thơ" to 105.0, "Cao Bằng" to 105.75,
        "Đà Nẵng" to 107.75, "Đắk Lắk" to 108.5, "Đắk Nông" to 107.5, "Điện Biên" to 103.0,
        "Đồng Nai" to 107.75, "Đồng Tháp" to 105.0, "Gia Lai" to 108.5, "Hà Giang" to 105.5,
        "Hà Nam" to 105.0, "Hà Nội" to 105.0, "Hà Tĩnh" to 105.5, "Hải Dương" to 105.5,
        "Hải Phòng" to 105.75, "Hậu Giang" to 105.0, "Hòa Bình" to 106.0, "Hưng Yên" to 105.5,
        "Khánh Hòa" to 108.25, "Kiên Giang" to 104.5, "Kon Tum" to 107.5, "Lai Châu" to 103.0,
        "Lâm Đồng" to 107.75, "Lạng Sơn" to 107.25, "Lào Cai" to 104.75, "Long An" to 105.75,
        "Nam Định" to 105.5, "Nghệ An" to 104.75, "Ninh Bình" to 105.0, "Ninh Thuận" to 108.25,
        "Phú Thọ" to 104.75, "Phú Yên" to 108.5, "Quảng Bình" to 106.0, "Quảng Nam" to 107.75,
        "Quảng Ngãi" to 108.0, "Quảng Ninh" to 107.75, "Quảng Trị" to 106.25, "Sóc Trăng" to 105.5,
        "Sơn La" to 104.0, "Tây Ninh" to 105.5, "Thái Bình" to 105.5, "Thái Nguyên" to 106.5,
        "Thanh Hóa" to 105.0, "Thừa Thiên Huế" to 107.0, "Tiền Giang" to 105.75,
        "TP. Hồ Chí Minh" to 105.75, "Trà Vinh" to 105.5, "Tuyên Quang" to 106.0,
        "Vĩnh Long" to 105.5, "Vĩnh Phúc" to 105.0, "Yên Bái" to 104.75
    ).map { (name, cm) -> Vn2000Zone(name, cm, 0.9999) } + listOf(
        Vn2000Zone("UTM 6° - Múi 48 (105°)", 105.0, 0.9996),
        Vn2000Zone("UTM 6° - Múi 49 (111°)", 111.0, 0.9996)
    )

    // ---- Elipsoid WGS-84 ----
    private const val A = 6378137.0
    private const val F = 1.0 / 298.257223563
    private val E2 = F * (2 - F)
    private val E = sqrt(E2)

    // ---- 7 tham số chuyển WGS-84 -> VN-2000 (toàn quốc) ----
    // Là bộ tham số VN-2000 -> WGS-84 (EPSG:4756 / QĐ 05/2007/QĐ-BTNMT) đã đảo dấu.
    private const val TX = 191.90441429
    private const val TY = 39.30318279
    private const val TZ = 111.45032835
    private const val ARC = PI / 648000.0 // giây cung -> radian
    private const val RX = 0.00928836 * ARC
    private const val RY = -0.01975479 * ARC
    private const val RZ = 0.00427372 * ARC
    private const val SC = -0.252906278e-6 // -0,2529 ppm

    // ---- Hệ số chuỗi Krüger cho phép chiếu Transverse Mercator ----
    private val n = F / (2 - F)
    private val aHat = A / (1 + n) * (1 + n * n / 4 + n.pow(4) / 64)
    private val alpha = doubleArrayOf(
        n / 2 - 2 * n * n / 3 + 5 * n.pow(3) / 16 + 41 * n.pow(4) / 180,
        13 * n * n / 48 - 3 * n.pow(3) / 5 + 557 * n.pow(4) / 1440,
        61 * n.pow(3) / 240 - 103 * n.pow(4) / 140,
        49561 * n.pow(4) / 161280
    )
    private val beta = doubleArrayOf(
        n / 2 - 2 * n * n / 3 + 37 * n.pow(3) / 96 - n.pow(4) / 360,
        n * n / 48 + n.pow(3) / 15 - 437 * n.pow(4) / 1440,
        17 * n.pow(3) / 480 - 37 * n.pow(4) / 840,
        4397 * n.pow(4) / 161280
    )
    private val delta = doubleArrayOf(
        2 * n - 2 * n * n / 3 - 2 * n.pow(3) + 116 * n.pow(4) / 45,
        7 * n * n / 3 - 8 * n.pow(3) / 5 - 227 * n.pow(4) / 45,
        56 * n.pow(3) / 15 - 136 * n.pow(4) / 35,
        4279 * n.pow(4) / 630
    )

    // ================== API công khai ==================

    /** WGS-84 (độ) -> VN-2000 phẳng (X Bắc, Y Đông, mét) */
    fun fromWgs84(latDeg: Double, lonDeg: Double, zone: Vn2000Zone): Vn2000Point {
        val (la, lo) = datumShift(latDeg, lonDeg, +1.0)
        return tmForward(la, lo, zone)
    }

    /** VN-2000 phẳng (X Bắc, Y Đông) -> WGS-84 (lat, lon độ) */
    fun toWgs84(x: Double, y: Double, zone: Vn2000Zone): Pair<Double, Double> {
        val (la, lo) = tmInverse(x, y, zone)
        return datumShift(la, lo, -1.0)
    }

    // ================== Chuyển datum (Helmert 7 tham số, dạng Position Vector) ==================

    /** dir = +1: WGS-84 -> VN-2000; dir = -1: VN-2000 -> WGS-84 */
    private fun datumShift(latDeg: Double, lonDeg: Double, dir: Double): Pair<Double, Double> {
        val p = Math.toRadians(latDeg)
        val l = Math.toRadians(lonDeg)
        val s = sin(p)
        val nu = A / sqrt(1 - E2 * s * s)
        val x = nu * cos(p) * cos(l)
        val y = nu * cos(p) * sin(l)
        val z = nu * (1 - E2) * s

        val tx = dir * TX; val ty = dir * TY; val tz = dir * TZ
        val rx = dir * RX; val ry = dir * RY; val rz = dir * RZ
        val sc = dir * SC

        val x2 = x + tx + sc * x - rz * y + ry * z
        val y2 = y + ty + rz * x + sc * y - rx * z
        val z2 = z + tz - ry * x + rx * y + sc * z

        val lon = atan2(y2, x2)
        val pp = hypot(x2, y2)
        var lat = atan2(z2, pp * (1 - E2))
        repeat(6) {
            val sl = sin(lat)
            val nn = A / sqrt(1 - E2 * sl * sl)
            lat = atan2(z2 + E2 * nn * sl, pp)
        }
        return Pair(Math.toDegrees(lat), Math.toDegrees(lon))
    }

    // ================== Phép chiếu Transverse Mercator ==================

    private fun tmForward(latDeg: Double, lonDeg: Double, z: Vn2000Zone): Vn2000Point {
        val phi = Math.toRadians(latDeg)
        val dl = Math.toRadians(lonDeg - z.centralMeridian)
        val s = sin(phi)
        val t = sinh(atanh(s) - E * atanh(E * s))
        val xi0 = atan2(t, cos(dl))
        val eta0 = atanh(sin(dl) / sqrt(1 + t * t))
        var xi = xi0
        var eta = eta0
        for (j in 1..4) {
            xi += alpha[j - 1] * sin(2 * j * xi0) * cosh(2 * j * eta0)
            eta += alpha[j - 1] * cos(2 * j * xi0) * sinh(2 * j * eta0)
        }
        val northing = z.k0 * aHat * xi
        val easting = 500000.0 + z.k0 * aHat * eta
        return Vn2000Point(northing, easting)
    }

    private fun tmInverse(x: Double, y: Double, z: Vn2000Zone): Pair<Double, Double> {
        val xi = x / (z.k0 * aHat)
        val eta = (y - 500000.0) / (z.k0 * aHat)
        var xi1 = xi
        var eta1 = eta
        for (j in 1..4) {
            xi1 -= beta[j - 1] * sin(2 * j * xi) * cosh(2 * j * eta)
            eta1 -= beta[j - 1] * cos(2 * j * xi) * sinh(2 * j * eta)
        }
        val chi = asin(sin(xi1) / cosh(eta1))
        var phi = chi
        for (j in 1..4) phi += delta[j - 1] * sin(2 * j * chi)
        val lam = Math.toRadians(z.centralMeridian) + atan2(sinh(eta1), cos(xi1))
        return Pair(Math.toDegrees(phi), Math.toDegrees(lam))
    }
}
