package cn.dianzaozao.zhuifen

import android.app.Application
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppRealtime
import cn.dianzaozao.zhuifen.core.domain.GameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.domain.SharedPreferencesGameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.network.QiniuUploader
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.platform.ConnectivityNetworkMonitor
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.platform.SystemLocationProvider
import cn.dianzaozao.zhuifen.core.session.KeystoreDataStoreCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.entry.EntryFunnelAgreementStore
import cn.dianzaozao.zhuifen.features.entry.SharedPreferencesEntryFunnelAgreementStore
import cn.dianzaozao.zhuifen.features.gear.GearStore
import cn.dianzaozao.zhuifen.features.match.start.QuickScanFlow
import cn.dianzaozao.zhuifen.features.news.WstAvatarPrefetcher
import cn.dianzaozao.zhuifen.features.news.fetchWstPlayerAvatarUrls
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
    val gearStore: GearStore,
    val networkMonitor: ConnectivityNetworkMonitor,
    val realtime: AppRealtime,
    val locationProvider: LocationProviding,
    val themePreference: ThemePreferenceStore,
    val imageLoader: ImageLoader,
    val qiniuUploader: QiniuUploading,
    val gameTypePreference: GameTypePreferenceStore,
    val entryAgreementStore: EntryFunnelAgreementStore,
    val quickScanFlow: QuickScanFlow,
    val wstAvatarPrefetcher: WstAvatarPrefetcher,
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
        val gearStore = GearStore(session = session)
        val networkMonitor = ConnectivityNetworkMonitor(applicationContext)
        val realtime = AppRealtime(session = session, activity = activity)
        val locationProvider = SystemLocationProvider(applicationContext)
        val themePreference = ThemePreference(applicationContext)
        val qiniuUploader = QiniuUploader()
        val gameTypePreference = SharedPreferencesGameTypePreferenceStore(applicationContext)
        val entryAgreementStore = SharedPreferencesEntryFunnelAgreementStore(applicationContext)
        val quickScanFlow = QuickScanFlow(session = session)
        val wstAvatarPrefetcher = WstAvatarPrefetcher(
            context = applicationContext,
            imageLoader = appImageLoader,
            fetchUrls = { fetchWstPlayerAvatarUrls(apiClient) },
        )
        AppDependencies(
            session = session,
            activity = activity,
            gearStore = gearStore,
            networkMonitor = networkMonitor,
            realtime = realtime,
            locationProvider = locationProvider,
            themePreference = themePreference,
            imageLoader = appImageLoader,
            qiniuUploader = qiniuUploader,
            gameTypePreference = gameTypePreference,
            entryAgreementStore = entryAgreementStore,
            quickScanFlow = quickScanFlow,
            wstAvatarPrefetcher = wstAvatarPrefetcher,
        )
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = appImageLoader
}
