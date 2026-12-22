package cn.dianzaozao.zhuifen.features.reputation

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.state.PageResult
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import cn.dianzaozao.zhuifen.core.state.ResourceLoader
import cn.dianzaozao.zhuifen.features.profile.ReputationStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking

/** 信誉明细页：信誉状态与变更流水各自独立读取，互不阻塞，1:1 复刻 iOS `ReputationModel.swift`。 */
class ReputationModel(
    private val session: SessionStore,
    loadStatus: (suspend () -> ReputationStatus)? = null,
    loadLogsPage: (suspend (Int) -> PageResult<ReputationLog>)? = null,
) {
    private val api = ReputationApi(session)

    val status: ResourceLoader<ReputationStatus> = ResourceLoader(session = session) {
        loadStatus?.invoke() ?: api.status()
    }

    val logs: PagedHistoryList<ReputationLog> = PagedHistoryList(session = session) { page ->
        loadLogsPage?.invoke(page) ?: api.logsPage(page)
    }

    suspend fun onAppear() {
        if (session.currentIdentity == null) {
            status.syncIdentity()
            logs.syncIdentity()
            return
        }
        coroutineScope {
            val statusLoad = async { status.loadIfNeeded() }
            val logsLoad = async { logs.loadIfNeeded() }
            statusLoad.await()
            logsLoad.await()
        }
    }

    suspend fun refresh() {
        if (session.currentIdentity == null) return
        coroutineScope {
            val statusRefresh = async { status.refresh() }
            val logsRefresh = async { logs.refresh() }
            statusRefresh.await()
            logsRefresh.await()
        }
    }

    suspend fun onIdentityChanged() {
        status.syncIdentity()
        logs.syncIdentity()
        onAppear()
    }

    suspend fun retryStatus() {
        status.retry()
    }

    suspend fun retryLogs() {
        if (logs.state.value.items.isEmpty()) {
            logs.retry()
        } else {
            logs.refresh()
        }
    }

    /** 与小程序 `displayScore` 一致：没有数值时显示 `--`。 */
    val displayScore: String
        get() = status.value?.score?.toString() ?: "--"

    val displayStatusText: String
        get() {
            val text = status.value?.statusText
            if (!text.isNullOrEmpty()) return text
            return if (status.isLoading) "加载中" else "暂不可用"
        }

    val isRestricted: Boolean
        get() = status.value?.status == "restricted"

    val banUntilText: String?
        get() {
            val banUntil = status.value?.banUntil ?: return null
            val formatted = AppFormat.dateTime(banUntil)
            return formatted.ifEmpty { null }
        }

    val statusFeedback: LoadFailure.Feedback?
        get() {
            val current = status.state.value
            if (current.phase !is ResourceLoader.Phase.Failed) return null
            return current.failure?.feedback(resource = "信誉状态")
        }

    /** 首页失败时用分类提示；`PagedHistoryList` 只保留文案，这里按业务失败补分类。 */
    fun logsFeedback(message: String): LoadFailure.Feedback =
        LoadFailure(category = LoadFailure.Category.BUSINESS, message = message)
            .feedback(resource = "信誉记录")

    companion object {
        /** 供快照与预览直接注入已加载好的信誉状态与记录，不触发真实网络请求。 */
        fun preloaded(
            session: SessionStore,
            status: ReputationStatus,
            logs: List<ReputationLog>,
            total: Int = logs.size,
        ): ReputationModel {
            val model = ReputationModel(
                session = session,
                loadStatus = { status },
                loadLogsPage = { PageResult(items = logs, total = total) },
            )
            runBlocking { model.onAppear() }
            return model
        }
    }
}
