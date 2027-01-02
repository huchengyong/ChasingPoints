package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.features.help.FeedbackCategory
import cn.dianzaozao.zhuifen.features.help.FeedbackTarget

/** 球馆详情的展示与分享规则，1:1 对齐 iOS `VenueDetailRules.swift` 与小程序 `utils/venue-detail.js`。 */
object VenueDetailRules {
    data class Highlight(
        val key: String,
        val label: String,
    ) {
        val id: String
            get() = key
    }

    fun hasValidCoordinate(venue: VenueInfo): Boolean =
        venue.latitude.isFinite() && venue.longitude.isFinite() &&
            venue.latitude != 0.0 && venue.longitude != 0.0

    fun regionText(venue: VenueInfo): String {
        val city = venue.city.trim()
        val district = venue.district.trim()
        if (city.isNotEmpty() && district.isNotEmpty() && city != district) {
            return "$city · $district"
        }
        return city.ifEmpty { district }
    }

    fun fullAddress(venue: VenueInfo): String {
        val city = venue.city.trim()
        val district = venue.district.trim()
        val address = venue.address.trim()
        if (address.isEmpty()) {
            return city + if (district != city) district else ""
        }
        val parts = mutableListOf<String>()
        if (city.isNotEmpty() && !address.startsWith(city)) {
            parts.add(city)
        }
        if (district.isNotEmpty() && district != city && !address.contains(district)) {
            parts.add(district)
        }
        parts.add(address)
        return parts.joinToString("")
    }

    fun highlights(venue: VenueInfo): List<Highlight> {
        val items = mutableListOf<Highlight>()
        if (venue.tableCount > 0) {
            items.add(Highlight(key = "tables", label = "${venue.tableCount} 台球桌"))
        }
        val price = venue.priceRange.trim()
        if (price.isNotEmpty()) {
            items.add(Highlight(key = "price", label = price))
        }
        val hours = venue.businessHours.trim()
        if (hours.isNotEmpty()) {
            items.add(Highlight(key = "hours", label = hours))
        }
        return items
    }

    fun feedbackPrefill(venue: VenueInfo): String {
        val name = venue.name.trim()
        if (name.isEmpty()) return ""
        return "【球馆信息纠错】球馆：$name\n需更正的内容："
    }

    fun feedbackRoute(venue: VenueInfo): AppRoute = AppRoute.Feedback(
        prefill = feedbackPrefill(venue),
        category = FeedbackCategory.FEEDBACK,
        target = FeedbackTarget.venue(venue.id),
    )

    fun shareText(venue: VenueInfo): String {
        val name = venue.name.trim()
        if (name.isEmpty()) return "追分 · 发现身边好球馆"
        val region = regionText(venue)
        val address = fullAddress(venue)
        val lines = mutableListOf(if (region.isEmpty()) name else "$name（$region）")
        if (address.isNotEmpty()) {
            lines.add("地址：$address")
        }
        val hours = venue.businessHours.trim()
        if (hours.isNotEmpty()) {
            lines.add("营业时间：$hours")
        }
        return lines.joinToString("\n")
    }
}
