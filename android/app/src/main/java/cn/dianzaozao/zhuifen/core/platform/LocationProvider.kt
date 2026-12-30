package cn.dianzaozao.zhuifen.core.platform

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 定位失败分类，1:1 对齐 iOS `LocationError`。 */
sealed class LocationError(message: String) : Exception(message) {
    /** 未授予系统定位权限或权限被拒绝。 */
    data object Denied : LocationError("定位权限未开启")

    /** 定位服务未开启、无可用定位源或超时未返回有效坐标。 */
    data object Unavailable : LocationError("暂时无法获取当前位置")
}

/** 一次性定位结果，包含 GCJ-02 坐标与水平误差（米）。 */
data class LocationFix(
    val coordinate: Coordinate,
    val accuracyMeters: Double = 0.0,
)

/** 一次性定位抽象；页面通过它读取当前 GCJ-02 位置，单测与快照可注入替身。 */
interface LocationProviding {
    suspend fun currentLocation(): Coordinate

    /** 请求新鲜的高精度定位结果，供到店签到核距与到店添加球馆使用。 */
    suspend fun preciseLocation(): LocationFix = LocationFix(currentLocation(), 0.0)
}

/** WGS-84 ↔ GCJ-02 公开算法实现，1:1 对齐 iOS `GCJ02`；境外坐标不转换。 */
object Gcj02 {
    private const val AXIS = 6378245.0
    private const val ECCENTRICITY_SQ = 0.00669342162296594323

    fun transform(coordinate: Coordinate): Coordinate {
        if (isOutOfChina(coordinate)) return coordinate

        val latitude = coordinate.latitude
        val longitude = coordinate.longitude
        var dLat = latitudeOffset(longitude - 105.0, latitude - 35.0)
        var dLon = longitudeOffset(longitude - 105.0, latitude - 35.0)
        val radLat = latitude / 180.0 * PI
        var magic = sin(radLat)
        magic = 1.0 - ECCENTRICITY_SQ * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = dLat * 180.0 / ((AXIS * (1.0 - ECCENTRICITY_SQ)) / (magic * sqrtMagic) * PI)
        dLon = dLon * 180.0 / (AXIS / sqrtMagic * cos(radLat) * PI)
        return Coordinate(latitude = latitude + dLat, longitude = longitude + dLon)
    }

    /** GCJ-02 → WGS-84 三次迭代反算；境外坐标不转换。 */
    fun inverse(coordinate: Coordinate): Coordinate {
        if (isOutOfChina(coordinate)) return coordinate

        var wgs = coordinate
        repeat(3) {
            val gcj = transform(wgs)
            wgs = Coordinate(
                latitude = wgs.latitude - (gcj.latitude - coordinate.latitude),
                longitude = wgs.longitude - (gcj.longitude - coordinate.longitude),
            )
        }
        return wgs
    }

    fun isOutOfChina(coordinate: Coordinate): Boolean =
        !(coordinate.longitude > 73.66 && coordinate.longitude < 135.05 &&
            coordinate.latitude > 3.86 && coordinate.latitude < 53.55)

    private fun latitudeOffset(x: Double, y: Double): Double {
        var result = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        result += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        result += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        result += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return result
    }

    private fun longitudeOffset(x: Double, y: Double): Double {
        var result = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        result += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        result += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        result += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return result
    }
}

/**
 * 零 GMS 依赖的 Android 系统框架定位实现：
 * - 基于 [LocationManager] 与 [LocationManagerCompat.getCurrentLocation] 请求一次性位置；
 * - 未授权抛 [LocationError.Denied]，无可用定位源或超时抛 [LocationError.Unavailable]；
 * - 取得的 WGS-84 坐标统一经 [Gcj02.transform] 换算为 GCJ-02 后返回。
 */
class SystemLocationProvider(
    private val context: Context,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) : LocationProviding {
    private val appContext = context.applicationContext ?: context

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    override suspend fun currentLocation(): Coordinate {
        if (!hasLocationPermission()) {
            throw LocationError.Denied
        }
        val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: throw LocationError.Unavailable

        val providers = selectEnabledProviders(manager)
        if (providers.isEmpty()) {
            throw LocationError.Unavailable
        }

        val location = withContext(Dispatchers.Main.immediate) {
            requestBestLocation(manager, providers)
        } ?: throw LocationError.Unavailable

        val raw = Coordinate(latitude = location.latitude, longitude = location.longitude)
        return Gcj02.transform(raw)
    }

    override suspend fun preciseLocation(): LocationFix {
        if (!hasLocationPermission()) {
            throw LocationError.Denied
        }
        val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: throw LocationError.Unavailable

        val providers = selectPreciseEnabledProviders(manager)
        if (providers.isEmpty()) {
            throw LocationError.Unavailable
        }

        val location = withContext(Dispatchers.Main.immediate) {
            requestFreshLocation(manager, providers)
        } ?: throw LocationError.Unavailable

        val raw = Coordinate(latitude = location.latitude, longitude = location.longitude)
        val accuracyMeters = if (location.hasAccuracy() && location.accuracy.isFinite() && location.accuracy > 0f) {
            location.accuracy.toDouble()
        } else {
            0.0
        }
        return LocationFix(
            coordinate = Gcj02.transform(raw),
            accuracyMeters = accuracyMeters,
        )
    }

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    private fun selectEnabledProviders(manager: LocationManager): List<String> {
        val preferred = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
        }
        val enabled = preferred.filter { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }
        if (enabled.isNotEmpty()) return enabled
        return runCatching { manager.getProviders(true) }
            .getOrDefault(emptyList())
            .filter { it != LocationManager.PASSIVE_PROVIDER }
    }

    private fun selectPreciseEnabledProviders(manager: LocationManager): List<String> {
        val hasFine = hasFineLocationPermission()
        val preferred = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (hasFine) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
        }
        val enabled = preferred.filter { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }
        if (enabled.isNotEmpty()) return enabled
        return runCatching { manager.getProviders(true) }
            .getOrDefault(emptyList())
            .filter { it != LocationManager.PASSIVE_PROVIDER && (hasFine || it != LocationManager.GPS_PROVIDER) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFreshLocation(
        manager: LocationManager,
        providers: List<String>,
    ): Location? {
        val perProviderTimeout = (timeoutMs / providers.size.coerceAtLeast(1)).coerceAtLeast(3_000L)
        for (provider in providers) {
            val fresh = try {
                requestSingleLocation(manager, provider, perProviderTimeout)
            } catch (e: SecurityException) {
                throw LocationError.Denied
            }
            if (fresh != null && isUsableLocation(fresh)) {
                return fresh
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestBestLocation(
        manager: LocationManager,
        providers: List<String>,
    ): Location? {
        val perProviderTimeout = (timeoutMs / providers.size.coerceAtLeast(1)).coerceAtLeast(3_000L)
        for (provider in providers) {
            val fresh = try {
                requestSingleLocation(manager, provider, perProviderTimeout)
            } catch (e: SecurityException) {
                throw LocationError.Denied
            }
            if (fresh != null && isUsableLocation(fresh)) {
                return fresh
            }
        }
        return findBestLastKnown(manager, providers)
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleLocation(
        manager: LocationManager,
        provider: String,
        providerTimeoutMs: Long,
    ): Location? = withTimeoutOrNull(providerTimeoutMs) {
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager,
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(appContext),
                ) { location ->
                    if (continuation.isActive) {
                        continuation.resume(location)
                    }
                }
            } catch (e: SecurityException) {
                if (continuation.isActive) {
                    continuation.resume(null)
                }
            } catch (_: Throwable) {
                if (continuation.isActive) {
                    continuation.resume(null)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun findBestLastKnown(
        manager: LocationManager,
        providers: List<String>,
    ): Location? {
        val now = System.currentTimeMillis()
        var best: Location? = null
        for (provider in providers) {
            val candidate = runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
                ?: continue
            if (!isUsableLocation(candidate)) continue
            if (now - candidate.time > MAX_LAST_KNOWN_AGE_MS) continue
            if (best == null || candidate.time > best.time) {
                best = candidate
            }
        }
        return best
    }

    private fun isUsableLocation(location: Location): Boolean {
        val lat = location.latitude
        val lon = location.longitude
        return lat.isFinite() && lon.isFinite() && (lat != 0.0 || lon != 0.0)
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS: Long = 10_000L
        private const val MAX_LAST_KNOWN_AGE_MS: Long = 10L * 60L * 1000L
    }
}
