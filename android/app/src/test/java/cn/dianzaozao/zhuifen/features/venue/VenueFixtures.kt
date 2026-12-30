package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.platform.LocationError
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray
import org.json.JSONObject

/** 球馆模块单测夹具，1:1 对齐 iOS `VenueFixtures.swift`。 */
internal object VenueFixtures {
    fun venueObj(
        id: Long = 1L,
        name: String = "星轨台球俱乐部",
        address: String = "科苑路 8 号",
        city: String = "深圳市",
        district: String = "南山区",
        latitude: Double = 22.540796,
        longitude: Double = 113.917176,
        phone: String = "0755-12345678",
        images: List<String> = emptyList(),
        businessHours: String = "10:00-23:00",
        tableCount: Int = 18,
        priceRange: String = "30-60 元/小时",
        description: String = "社区球房",
        distance: Double? = null,
        checkinCount: Int = 0,
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("address", address)
        .put("city", city)
        .put("district", district)
        .put("latitude", latitude)
        .put("longitude", longitude)
        .put("phone", phone)
        .put("images", JSONArray(images))
        .put("business_hours", businessHours)
        .put("table_count", tableCount)
        .put("price_range", priceRange)
        .put("description", description)
        .put("checkin_count", checkinCount)
        .put("status", 1)
        .apply {
            if (distance != null) {
                put("distance", distance)
            }
        }

    fun listResponseJson(venues: List<JSONObject>, total: Int? = null): String = JSONObject()
        .put("success", true)
        .put("total", total ?: venues.size)
        .put("list", JSONArray(venues))
        .toString()

    fun recentCheckinObj(
        userId: Long = 101L,
        nickname: String = "阿伟",
        avatar: String = "",
        vipLevel: Int? = null,
        checkedInAt: String = "2026-12-10T12:00:00Z",
    ): JSONObject = JSONObject()
        .put("user_id", userId)
        .put("nickname", nickname)
        .put("avatar", avatar)
        .put("checked_in_at", checkedInAt)
        .apply {
            if (vipLevel != null) {
                put("vip_level", vipLevel)
            }
        }

    fun detailResponseJson(
        venue: JSONObject,
        hasCheckedIn: Boolean = false,
        recentCheckins: List<JSONObject> = emptyList(),
    ): String = JSONObject()
        .put("success", true)
        .put("venue", venue)
        .put("has_checked_in", hasCheckedIn)
        .put("recent_checkins", JSONArray(recentCheckins))
        .toString()

    fun areaJson(areas: List<Triple<Long, Long, String>>): String {
        val list = JSONArray()
        for ((id, parentId, name) in areas) {
            list.put(
                JSONObject()
                    .put("area_id", id)
                    .put("parent_id", parentId)
                    .put("name", name),
            )
        }
        return JSONObject()
            .put("success", true)
            .put("list", list)
            .toString()
    }

    fun makeGuestSession(server: StubHttpServer): SessionStore =
        server.makeSession(InMemoryCredentialStore())

    suspend fun makeSignedInSession(server: StubHttpServer): SessionStore {
        server.stub(
            "GET",
            "/api/user/info",
            StubHttpServer.json(AuthFixtures.userInfoResponseJson()),
        )
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }
}

internal class StubLocationProvider(
    @Volatile var outcome: Outcome,
    @Volatile var accuracyMeters: Double = 25.0,
) : LocationProviding {
    sealed interface Outcome {
        data class Success(val coordinate: Coordinate) : Outcome
        data class Failure(val error: LocationError) : Outcome
    }

    private val calls = AtomicInteger(0)
    private val preciseCalls = AtomicInteger(0)
    val callCount: Int get() = calls.get()
    val preciseCallCount: Int get() = preciseCalls.get()

    override suspend fun currentLocation(): Coordinate {
        calls.incrementAndGet()
        return when (val current = outcome) {
            is Outcome.Success -> current.coordinate
            is Outcome.Failure -> throw current.error
        }
    }

    override suspend fun preciseLocation(): cn.dianzaozao.zhuifen.core.platform.LocationFix {
        preciseCalls.incrementAndGet()
        return when (val current = outcome) {
            is Outcome.Success -> cn.dianzaozao.zhuifen.core.platform.LocationFix(
                coordinate = current.coordinate,
                accuracyMeters = accuracyMeters,
            )
            is Outcome.Failure -> throw current.error
        }
    }
}
