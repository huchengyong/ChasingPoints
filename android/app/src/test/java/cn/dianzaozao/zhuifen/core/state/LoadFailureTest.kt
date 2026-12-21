package cn.dianzaozao.zhuifen.core.state

import cn.dianzaozao.zhuifen.core.network.ApiError
import org.junit.Assert.assertEquals
import org.junit.Test

class LoadFailureTest {
    @Test
    fun categoryFromApiErrorKindAndStatusCode() {
        assertEquals(LoadFailure.Category.NETWORK, LoadFailure(ApiError("断网", kind = ApiError.Kind.NETWORK)).category)
        assertEquals(LoadFailure.Category.SESSION, LoadFailure(ApiError("失效", kind = ApiError.Kind.SESSION_INVALID)).category)
        assertEquals(LoadFailure.Category.SESSION, LoadFailure(ApiError("未登录", kind = ApiError.Kind.UNAUTHORIZED)).category)
        assertEquals(LoadFailure.Category.SESSION, LoadFailure(ApiError("401", statusCode = 401)).category)
        assertEquals(LoadFailure.Category.PERMISSION, LoadFailure(ApiError("403", statusCode = 403)).category)
        assertEquals(LoadFailure.Category.NOT_FOUND, LoadFailure(ApiError("404", statusCode = 404)).category)
        assertEquals(LoadFailure.Category.RATE_LIMIT, LoadFailure(ApiError("429", statusCode = 429)).category)
        assertEquals(LoadFailure.Category.SERVER, LoadFailure(ApiError("503", statusCode = 503)).category)
        assertEquals(LoadFailure.Category.SERVER, LoadFailure(ApiError("挂了", kind = ApiError.Kind.SERVER)).category)
        assertEquals(LoadFailure.Category.BUSINESS, LoadFailure(ApiError("业务", statusCode = 400)).category)
        assertEquals(LoadFailure.Category.BUSINESS, LoadFailure(ApiError("格式", kind = ApiError.Kind.INVALID_RESPONSE)).category)
        assertEquals(LoadFailure.Category.BUSINESS, LoadFailure(IllegalStateException("其他错误")).category)
    }

    @Test
    fun feedbackMatchesAsyncPageErrorFeedback() {
        assertEquals(
            LoadFailure.Feedback(title = "网络连接失败", description = "请检查网络后重试", actionText = "重试", retryable = true),
            LoadFailure(LoadFailure.Category.NETWORK, "断网").feedback(),
        )
        assertEquals(
            LoadFailure.Feedback(title = "暂无访问权限", description = "你暂时无权查看这部分内容", actionText = "返回", retryable = false),
            LoadFailure(LoadFailure.Category.PERMISSION, "403").feedback(),
        )
        assertEquals(
            LoadFailure.Feedback(title = "资源不存在或已下线", description = "请返回上一页选择其他内容", actionText = "返回", retryable = false),
            LoadFailure(LoadFailure.Category.NOT_FOUND, "404").feedback(),
        )
        assertEquals(
            LoadFailure.Feedback(title = "请求过于频繁", description = "请稍后再试", actionText = "重试", retryable = true),
            LoadFailure(LoadFailure.Category.RATE_LIMIT, "429").feedback(),
        )
        assertEquals(
            LoadFailure.Feedback(title = "服务暂不可用", description = "请稍后重试", actionText = "重试", retryable = true),
            LoadFailure(LoadFailure.Category.SERVER, "503").feedback(),
        )
        assertEquals(
            LoadFailure.Feedback(title = "登录状态已失效", description = "正在返回登录入口", actionText = "返回", retryable = false),
            LoadFailure(LoadFailure.Category.SESSION, "401").feedback(),
        )
        assertEquals(
            LoadFailure.Feedback(title = "内容加载失败", description = "原始文案", actionText = "重试", retryable = true),
            LoadFailure(LoadFailure.Category.BUSINESS, "原始文案").feedback(),
        )
    }

    @Test
    fun businessFeedbackUsesResourceAndFallbackDescription() {
        assertEquals(
            LoadFailure.Feedback(title = "规则内容加载失败", description = "原始文案", actionText = "重试", retryable = true),
            LoadFailure(LoadFailure.Category.BUSINESS, "原始文案").feedback(resource = "规则内容"),
        )
        assertEquals(
            LoadFailure.Feedback(title = "规则搜索加载失败", description = "请稍后重试", actionText = "重试", retryable = true),
            LoadFailure(LoadFailure.Category.BUSINESS, "").feedback(resource = "规则搜索"),
        )
    }
}
