package cn.dianzaozao.zhuifen.core.state

import cn.dianzaozao.zhuifen.core.network.ApiError

/** 读取失败的分类与界面提示，规则对应小程序 `utils/async-page-state.js` 与 iOS `LoadFailure`。 */
data class LoadFailure(
    val category: Category,
    val message: String,
) {
    enum class Category(val rawValue: String) {
        NETWORK("network"),
        SESSION("session"),
        PERMISSION("permission"),
        NOT_FOUND("not-found"),
        RATE_LIMIT("rate-limit"),
        SERVER("server"),
        BUSINESS("business"),
    }

    data class Feedback(
        val title: String,
        val description: String,
        val actionText: String,
        val retryable: Boolean,
    )

    constructor(error: Throwable) : this(
        category = classify(error),
        message = error.message.orEmpty(),
    )

    /** 界面提示。`resource` 是资源名（如「规则内容」），用于「{resource}加载失败」。 */
    fun feedback(resource: String = "内容"): Feedback = when (category) {
        Category.NETWORK -> Feedback(
            title = "网络连接失败",
            description = "请检查网络后重试",
            actionText = "重试",
            retryable = true,
        )
        Category.PERMISSION -> Feedback(
            title = "暂无访问权限",
            description = "你暂时无权查看这部分内容",
            actionText = "返回",
            retryable = false,
        )
        Category.NOT_FOUND -> Feedback(
            title = "资源不存在或已下线",
            description = "请返回上一页选择其他内容",
            actionText = "返回",
            retryable = false,
        )
        Category.RATE_LIMIT -> Feedback(
            title = "请求过于频繁",
            description = "请稍后再试",
            actionText = "重试",
            retryable = true,
        )
        Category.SERVER -> Feedback(
            title = "服务暂不可用",
            description = "请稍后重试",
            actionText = "重试",
            retryable = true,
        )
        Category.SESSION -> Feedback(
            title = "登录状态已失效",
            description = "正在返回登录入口",
            actionText = "返回",
            retryable = false,
        )
        Category.BUSINESS -> Feedback(
            title = "${resource}加载失败",
            description = message.ifEmpty { "请稍后重试" },
            actionText = "重试",
            retryable = true,
        )
    }

    companion object {
        private fun classify(error: Throwable): Category {
            if (error !is ApiError) return Category.BUSINESS
            return when {
                error.kind == ApiError.Kind.NETWORK -> Category.NETWORK
                error.kind == ApiError.Kind.SESSION_INVALID ||
                    error.kind == ApiError.Kind.UNAUTHORIZED ||
                    error.statusCode == 401 -> Category.SESSION
                error.statusCode == 403 -> Category.PERMISSION
                error.statusCode == 404 -> Category.NOT_FOUND
                error.statusCode == 429 -> Category.RATE_LIMIT
                error.kind == ApiError.Kind.SERVER || (error.statusCode ?: 0) >= 500 -> Category.SERVER
                else -> Category.BUSINESS
            }
        }
    }
}
