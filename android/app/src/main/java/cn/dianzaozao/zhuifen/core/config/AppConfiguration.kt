package cn.dianzaozao.zhuifen.core.config

import cn.dianzaozao.zhuifen.BuildConfig

object AppConfiguration {
    /** 本 App 的 ICP 备案号（与官网备案号不同），须在应用内展示并链接到备案系统。 */
    const val ICP_RECORD_NUMBER = "沪ICP备2021037913号-12A"
    const val ICP_QUERY_HOST = "beian.miit.gov.cn"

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
