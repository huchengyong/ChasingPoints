package cn.dianzaozao.zhuifen.core.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/** 网络状态监听的可注入抽象：测试不依赖真实网络。 */
interface NetworkStatusMonitor {
    var onStatusChange: ((Boolean) -> Unit)?
    fun start()
    fun stop()
}

/** 基于 Android 框架 `ConnectivityManager.registerDefaultNetworkCallback` 的网络状态监听器（零 GMS 依赖）。 */
class ConnectivityNetworkMonitor(
    context: Context,
) : NetworkStatusMonitor {
    private val appContext = context.applicationContext
    private val lock = Any()

    @Volatile
    override var onStatusChange: ((Boolean) -> Unit)? = null

    private var started: Boolean = false
    private var lastOnline: Boolean? = null
    private var registeredCallback: ConnectivityManager.NetworkCallback? = null

    override fun start() {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return

        val callback: ConnectivityManager.NetworkCallback
        synchronized(lock) {
            if (started) return
            started = true
            callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    notifyStatus(isCurrentlyOnline(manager))
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    notifyStatus(hasInternet)
                }

                override fun onLost(network: Network) {
                    notifyStatus(isCurrentlyOnline(manager))
                }
            }
            registeredCallback = callback
        }

        val registered = runCatching {
            manager.registerDefaultNetworkCallback(callback)
        }.isSuccess
        if (!registered) {
            synchronized(lock) {
                started = false
                registeredCallback = null
            }
        }
    }

    override fun stop() {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val callback = synchronized(lock) {
            if (!started) return
            started = false
            val cb = registeredCallback
            registeredCallback = null
            lastOnline = null
            cb
        }
        if (manager != null && callback != null) {
            runCatching { manager.unregisterNetworkCallback(callback) }
        }
    }

    private fun isCurrentlyOnline(manager: ConnectivityManager): Boolean = runCatching {
        val active = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(active) ?: return false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)

    private fun notifyStatus(online: Boolean) {
        val shouldEmit = synchronized(lock) {
            if (!started || lastOnline == online) {
                false
            } else {
                lastOnline = online
                true
            }
        }
        if (shouldEmit) {
            onStatusChange?.invoke(online)
        }
    }
}
