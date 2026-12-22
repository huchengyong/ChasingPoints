package cn.dianzaozao.zhuifen.core.config

import cn.dianzaozao.zhuifen.BuildConfig

object AppConfiguration {
    val apiBaseUrl: String
        get() = BuildConfig.API_BASE_URL

    val wsBaseUrl: String
        get() = BuildConfig.WS_BASE_URL

    val cdnBaseUrl: String
        get() = BuildConfig.CDN_BASE_URL

    val credentialSlot: String
        get() = BuildConfig.CREDENTIAL_SLOT

    val imageUserAgent: String
        get() {
            val version = BuildConfig.VERSION_NAME.trim().ifEmpty { "1.0" }
            return "ChasingPoints-Android/$version"
        }
}
