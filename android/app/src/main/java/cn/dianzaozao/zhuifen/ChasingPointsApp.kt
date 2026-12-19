package cn.dianzaozao.zhuifen

import android.app.Application
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.session.KeystoreDataStoreCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.createAppImageLoader
import cn.dianzaozao.zhuifen.ui.theme.ThemePreference
import cn.dianzaozao.zhuifen.ui.theme.ThemePreferenceStore
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader

/**
 * 进程级单例依赖集合；惰性初始化，避免单测宿主启动时自动触发 Keystore 或网络请求。
 */
class AppDependencies(
    val session: SessionStore,
    val activity: ActivityStore,
    val themePreference: ThemePreferenceStore,
    val imageLoader: ImageLoader,
)

class ChasingPointsApp : Application(), SingletonImageLoader.Factory {

    private val appImageLoader: ImageLoader by lazy {
        createAppImageLoader(applicationContext)
    }

    val dependencies: AppDependencies by lazy {
        val apiClient = ApiClient()
        val credentialStore = KeystoreDataStoreCredentialStore(applicationContext)
        val session = SessionStore(
            api = apiClient,
            credentialStore = credentialStore,
        )
        val activity = ActivityStore(session = session)
        val themePreference = ThemePreference(applicationContext)
        AppDependencies(
            session = session,
            activity = activity,
            themePreference = themePreference,
            imageLoader = appImageLoader,
        )
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = appImageLoader
}
