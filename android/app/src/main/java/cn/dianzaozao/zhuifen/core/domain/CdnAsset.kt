package cn.dianzaozao.zhuifen.core.domain

import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import java.net.URI

object CdnAsset {
    /** 这些资源存放在 CDN，后端仍返回 `/static/images/...` 形式的路径。 */
    private val CDN_PATH_REGEX = Regex(
        "^/static/images/(?:(?:achievements|ranks|avatar-frames|gear)/[^/]+|(?:wst-)?default-event-cover\\.png)$",
    )

    /** 后端返回的 `/static/images/...` 路径是否属于 CDN 资源（规则与小程序/iOS 一致）。 */
    fun isCdnPath(path: String): Boolean {
        if (path.isEmpty()) return false
        return CDN_PATH_REGEX.matches(path)
    }

    /** CDN 路径 → CDN 地址；http(s) 绝对地址原样返回；其他（空串、小程序本地路径）返回 null。 */
    fun urlFor(path: String, cdnBaseUrl: String = AppConfiguration.cdnBaseUrl): String? {
        if (isCdnPath(path)) {
            return cdnBaseUrl + path
        }
        if (path.startsWith("http://") || path.startsWith("https://")) {
            return runCatching { URI(path) }
                .getOrNull()
                ?.takeIf { !it.host.isNullOrEmpty() }
                ?.toString()
        }
        return null
    }
}
