package cn.dianzaozao.zhuifen.app

import cn.dianzaozao.zhuifen.core.domain.ScanRematch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 五个主 Tab：首页 / 赛讯 / 扫码 / 消息 / 我的。扫码不对应页面，仅触发扫码流程。
 */
enum class MainTab(val title: String) {
    HOME("首页"),
    NEWS("赛讯"),
    SCAN("扫码"),
    MESSAGES("消息"),
    ME("我的"),
}

/**
 * 导航状态快照，纯 Kotlin 不可变数据类，便于 JVM 单测与 Compose 订阅。
 */
data class NavigationState(
    val selectedTab: MainTab = MainTab.HOME,
    val stacks: Map<MainTab, List<AppRoute>> = emptyMap(),
    val isScanPresented: Boolean = false,
    val scanStartsManual: Boolean = false,
    /** 赛果页「再来一局」带入的上下文，扫码流程取走后立即清空。 */
    val pendingRematch: ScanRematch? = null,
) {
    fun stackFor(tab: MainTab): List<AppRoute> =
        if (tab == MainTab.SCAN) emptyList() else stacks[tab].orEmpty()

    val currentStack: List<AppRoute>
        get() = stackFor(selectedTab)

    val currentRoute: AppRoute?
        get() = currentStack.lastOrNull()

    val canPop: Boolean
        get() = currentStack.isNotEmpty()
}

/**
 * 主 Tab 选中态与各 Tab 独立返回栈，1:1 复刻 `iOS/iOS/App/AppNavigator.swift`。
 */
class AppNavigator {
    private val _state = MutableStateFlow(NavigationState())
    val state: StateFlow<NavigationState> = _state.asStateFlow()

    val selectedTab: MainTab
        get() = _state.value.selectedTab

    val isScanPresented: Boolean
        get() = _state.value.isScanPresented

    val scanStartsManual: Boolean
        get() = _state.value.scanStartsManual

    var pendingRematch: ScanRematch?
        get() = _state.value.pendingRematch
        set(value) {
            _state.update { it.copy(pendingRematch = value) }
        }

    fun path(tab: MainTab): List<AppRoute> = _state.value.stackFor(tab)

    /**
     * 点击 Tab：`SCAN` 走 [requestScan]（不切 Tab），其余切换选中态；
     * 已选中的 Tab 再次点击回到该 Tab 根页面。
     */
    fun select(tab: MainTab, isSignedIn: Boolean) {
        if (tab == MainTab.SCAN) {
            requestScan(isSignedIn = isSignedIn)
            return
        }
        if (_state.value.selectedTab == tab) {
            popToRoot(tab)
        } else {
            _state.update { it.copy(selectedTab = tab) }
        }
    }

    /** 在当前选中的 Tab 里压入页面。 */
    fun open(route: AppRoute) {
        _state.update { current ->
            if (current.selectedTab == MainTab.SCAN) return@update current
            val updatedStack = current.stackFor(current.selectedTab) + route
            current.copy(stacks = current.stacks + (current.selectedTab to updatedStack))
        }
    }

    /** 替换当前选中 Tab 栈顶页面（栈为空时直接压入），避免中转页残留在返回栈中。 */
    fun replaceTop(route: AppRoute) {
        _state.update { current ->
            if (current.selectedTab == MainTab.SCAN) return@update current
            val existing = current.stackFor(current.selectedTab)
            val updatedStack = existing.dropLast(1) + route
            current.copy(stacks = current.stacks + (current.selectedTab to updatedStack))
        }
    }

    /** 切到指定 Tab 并清空该 Tab 原有返回栈后打开页面（用于跨 Tab 跳转）。 */
    fun openInTab(route: AppRoute, tab: MainTab) {
        if (tab == MainTab.SCAN) return
        _state.update { current ->
            current.copy(
                selectedTab = tab,
                stacks = current.stacks + (tab to listOf(route)),
            )
        }
    }

    /** 切到「我的」、清空原有栈并打开登录页。 */
    fun openLogin() {
        openInTab(AppRoute.Login, MainTab.ME)
    }

    /** 扫码入口：未登录 → [openLogin]；已登录 → 打开扫码层（可选直接进入手动输入匹配码）。 */
    fun requestScan(isSignedIn: Boolean, manual: Boolean = false) {
        if (isSignedIn) {
            _state.update {
                it.copy(
                    scanStartsManual = manual,
                    isScanPresented = true,
                )
            }
        } else {
            _state.update { it.copy(scanStartsManual = false) }
            openLogin()
        }
    }

    /** 关闭扫码层；取消扫码时清空「再来一局」上下文，避免影响下一次普通扫码。 */
    fun dismissScan(clearRematch: Boolean = true) {
        _state.update {
            it.copy(
                isScanPresented = false,
                scanStartsManual = false,
                pendingRematch = if (clearRematch) null else it.pendingRematch,
            )
        }
    }

    /** 弹出当前选中 Tab 的栈顶页面；栈为空时返回 `false`。 */
    fun pop(): Boolean {
        var popped = false
        _state.update { current ->
            if (current.selectedTab == MainTab.SCAN) return@update current
            val existing = current.stackFor(current.selectedTab)
            if (existing.isEmpty()) return@update current
            popped = true
            val updatedStack = existing.dropLast(1)
            val updatedStacks = if (updatedStack.isEmpty()) {
                current.stacks - current.selectedTab
            } else {
                current.stacks + (current.selectedTab to updatedStack)
            }
            current.copy(stacks = updatedStacks)
        }
        return popped
    }

    /** 清空指定 Tab 的返回栈。 */
    fun popToRoot(tab: MainTab) {
        if (tab == MainTab.SCAN) return
        _state.update { current ->
            current.copy(stacks = current.stacks - tab)
        }
    }

    /** 退出登录、会话失效或切换账号后调用：清空所有 Tab 的导航栈、关闭扫码并清空再来一局上下文。 */
    fun reset() {
        _state.update { current ->
            current.copy(
                stacks = emptyMap(),
                isScanPresented = false,
                scanStartsManual = false,
                pendingRematch = null,
            )
        }
    }
}
