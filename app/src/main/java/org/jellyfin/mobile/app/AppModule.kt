package org.jellyfin.mobile.app

import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.util.Util
import androidx.media3.database.DatabaseProvider
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.TsExtractor
import androidx.work.WorkManager
import coil3.ImageLoader
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.kt.withAssMkvSupport
import io.github.peerless2012.ass.media.parser.AssSubtitleParserFactory
import io.github.peerless2012.ass.media.type.AssRenderType
import kotlinx.coroutines.channels.Channel
import okhttp3.OkHttpClient
import org.jellyfin.mobile.MainViewModel
import org.jellyfin.mobile.bridge.MediaSegments
import org.jellyfin.mobile.bridge.NativePlayer
import org.jellyfin.mobile.downloads.DownloadManager
import org.jellyfin.mobile.downloads.DownloadNotificationManager
import org.jellyfin.mobile.downloads.DownloadQueue
import org.jellyfin.mobile.downloads.DownloadsViewModel
import org.jellyfin.mobile.downloads.FileDownloader
import org.jellyfin.mobile.events.ActivityEventHandler
import org.jellyfin.mobile.player.FailoverLoadErrorPolicy
import org.jellyfin.mobile.player.deviceprofile.DeviceProfileBuilder
import org.jellyfin.mobile.player.interaction.PlayerEvent
import org.jellyfin.mobile.player.mediasegments.MediaSegmentRepository
import org.jellyfin.mobile.player.qualityoptions.QualityOptionsProvider
import org.jellyfin.mobile.player.source.MediaSourceResolver
import org.jellyfin.mobile.player.ui.PlayerFragment
import org.jellyfin.mobile.setup.ConnectionHelper
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.PermissionRequestHelper
import org.jellyfin.mobile.utils.extractId
import org.jellyfin.mobile.utils.isLowRamDevice
import org.jellyfin.mobile.webapp.RemoteVolumeProvider
import org.jellyfin.mobile.webapp.WebViewFragment
import org.jellyfin.mobile.webapp.WebappFunctionChannel
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.util.AuthorizationHeaderBuilder
import org.koin.android.ext.koin.androidApplication
import org.jellyfin.mobile.nflix.NflixAuthRepository
import org.jellyfin.mobile.nflix.NflixSession
import org.jellyfin.mobile.nflix.NflixUpdater
import org.jellyfin.mobile.nflix.NflixNavViewModel
import org.jellyfin.mobile.nflix.data.HorusRepository
import org.jellyfin.mobile.nflix.data.JellyfinRepository
import org.jellyfin.mobile.nflix.data.NflixApi
import org.jellyfin.mobile.nflix.data.PluginRepository
import org.jellyfin.mobile.nflix.music.MusicController
import org.koin.androidx.fragment.dsl.fragment
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module
import java.io.File

const val PLAYER_EVENT_CHANNEL = "PlayerEventChannel"
private const val TS_SEARCH_PACKETS = 1800

val applicationModule = module {
    single { AppPreferences(androidApplication()) }
    single { OkHttpClient() }
    single { ImageLoader(androidApplication()) }
    single { PermissionRequestHelper() }
    single { RemoteVolumeProvider(get()) }
    single(named(PLAYER_EVENT_CHANNEL)) { Channel<PlayerEvent>() }
    factory { WorkManager.getInstance(get()) }
    single { AssHandler(AssRenderType.OVERLAY_OPEN_GL) }

    // Controllers
    single { ApiClientController(get(), get(), get(), get(), get()) }

    // Event handlers and channels
    single { ActivityEventHandler(get()) }
    single { WebappFunctionChannel() }

    // Bridge interfaces
    single { NativePlayer(get(), get(), get(named(PLAYER_EVENT_CHANNEL))) }
    single { MediaSegments(get()) }

    // ViewModels
    viewModel { MainViewModel(get(), get(), get()) }

    // Nflix
    single { NflixSession(androidApplication()) }
    single { NflixAuthRepository(get()) }
    single { NflixUpdater(androidApplication()) }
    single { NflixApi(androidApplication().cacheDir, get(), get()) }
    single { JellyfinRepository(get()) }
    single { PluginRepository(androidApplication(), get(), get()) { get<org.jellyfin.mobile.nflix.NflixSession>().miraGroups } }
    single { HorusRepository(get()).also { repo -> val app = androidApplication(); repo.afterRequest = { org.jellyfin.mobile.nflix.alerts.NflixAlerts.followUp(app) } } }
    single { org.jellyfin.mobile.nflix.alerts.AlertsClient(org.jellyfin.mobile.nflix.alerts.AlertsClient.defaultHttp()) }
    single { org.jellyfin.mobile.nflix.alerts.AlertsRepository(get(), get()) }
    single { org.jellyfin.mobile.nflix.alerts.AlertPrefs(androidApplication()) }
    single {
        val api = get<org.jellyfin.mobile.nflix.data.NflixApi>()
        val session = get<org.jellyfin.mobile.nflix.NflixSession>()
        val chromecast = org.jellyfin.mobile.nflix.cast.CastBackends.chromecast(
            androidApplication(),
            { org.jellyfin.mobile.nflix.cast.CastReceiver.id },
            {
                val user = session.userId
                val token = session.accessToken
                if (user == null || token == null) null
                else org.jellyfin.mobile.nflix.cast.CastProtocol.Credentials(user, api.deviceId, token, org.jellyfin.mobile.BuildConfig.NFLIX_SERVER_URL.trimEnd('/'), session.serverId, null)
            },
            { session.serverId },
        )
        org.jellyfin.mobile.nflix.cast.CastManager(listOfNotNull(chromecast, org.jellyfin.mobile.nflix.cast.JellyfinSessionsBackend(api) { api.deviceId }))
    }
    single {
        org.jellyfin.mobile.nflix.alerts.LocalAlertSources(
            listOf(org.jellyfin.mobile.nflix.alerts.AchievementAlertSource(get(), { runCatching { get<org.jellyfin.mobile.nflix.data.NflixApi>().deviceId }.getOrNull() }) { user, token -> org.jellyfin.mobile.nflix.data.AchievementHub(get(), user, token) },
                org.jellyfin.mobile.nflix.alerts.ChatAlertSource { runCatching { get<org.jellyfin.mobile.nflix.data.NflixApi>() }.getOrNull() },
                org.jellyfin.mobile.nflix.alerts.EpisodeAlertSource { runCatching { get<org.jellyfin.mobile.nflix.data.NflixApi>() }.getOrNull() },
                org.jellyfin.mobile.nflix.alerts.HorusAlertSource({ runCatching { get<HorusRepository>() }.getOrNull() }) { runCatching { get<org.jellyfin.mobile.nflix.NflixSession>().userName }.getOrNull() }),
        )
    }
    single { MusicController(androidApplication(), get(), get(), get()) }
    viewModel { NflixNavViewModel() }
    viewModel { DownloadsViewModel() }

    // Fragments
    fragment { WebViewFragment() }
    fragment { PlayerFragment() }

    // Connection helper
    single { ConnectionHelper(get(), get()) }

    // Media player helpers
    single { MediaSourceResolver(get()) }
    single { DeviceProfileBuilder(get()) }
    single { QualityOptionsProvider() }
    single { MediaSegmentRepository() }

    // ExoPlayer factories
    single<DatabaseProvider> {
        val dbProvider = StandaloneDatabaseProvider(get<Context>())
        dbProvider
    }
    single<Cache> {
        val downloadPath = File(get<Context>().filesDir, Constants.DOWNLOAD_PATH)
        if (!downloadPath.exists()) {
            downloadPath.mkdirs()
        }
        val cache = SimpleCache(downloadPath, NoOpCacheEvictor(), get())
        cache
    }

    single<DataSource.Factory> {
        val context: Context = get()
        val apiClient: ApiClient = get()

        val baseDataSourceFactory = DefaultHttpDataSource.Factory().apply {
            setUserAgent(Util.getUserAgent(context, Constants.APP_INFO_NAME))
            setConnectTimeoutMs(15_000)
            setReadTimeoutMs(50_000)
        }

        val dataSourceFactory = DefaultDataSource.Factory(context, baseDataSourceFactory)

        // Add authorization header. This is needed as we don't pass the
        // access token in the URL for Android Auto.
        ResolvingDataSource.Factory(dataSourceFactory) { dataSpec: DataSpec ->
            // Only send authorization header if URI matches the jellyfin server
            val baseUrlAuthority = apiClient.baseUrl?.toUri()?.authority

            if (dataSpec.uri.authority == baseUrlAuthority) {
                val authorizationHeaderString = AuthorizationHeaderBuilder.buildHeader(
                    clientName = apiClient.clientInfo.name,
                    clientVersion = apiClient.clientInfo.version,
                    deviceId = apiClient.deviceInfo.id,
                    deviceName = apiClient.deviceInfo.name,
                    accessToken = apiClient.accessToken,
                )

                dataSpec.withRequestHeaders(hashMapOf("Authorization" to authorizationHeaderString))
            } else {
                dataSpec
            }
        }
    }

    single<CacheDataSource.Factory> {
        // Create a read-only cache data source factory using the download cache.
        CacheDataSource.Factory()
            .setCache(get())
            .setUpstreamDataSourceFactory(get<DataSource.Factory>())
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .setCacheWriteDataSinkFactory(null)
            .setCacheKeyFactory { spec ->
                spec.key ?: spec.uri.extractId()
            }
    }

    factory<MediaSource.Factory> {
        val context: Context = get()
        val extractorsFactory = DefaultExtractorsFactory().apply {
            // https://github.com/google/ExoPlayer/issues/8571
            setTsExtractorTimestampSearchBytes(
                when {
                    !context.isLowRamDevice -> TS_SEARCH_PACKETS * TsExtractor.TS_PACKET_SIZE // 3x default
                    else -> TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES
                },
            )
        }

        val appPreferences: AppPreferences = get()
        if (appPreferences.exoPlayerDirectPlayAss) {
            val assHandler: AssHandler = get()
            val assSubtitleParserFactory = AssSubtitleParserFactory(assHandler)
            val assExtractorsFactory = extractorsFactory.withAssMkvSupport(assSubtitleParserFactory, assHandler)
            DefaultMediaSourceFactory(get<CacheDataSource.Factory>(), assExtractorsFactory)
                .setSubtitleParserFactory(assSubtitleParserFactory)
                .setLoadErrorHandlingPolicy(FailoverLoadErrorPolicy())
        } else {
            DefaultMediaSourceFactory(get<CacheDataSource.Factory>(), extractorsFactory)
                .setLoadErrorHandlingPolicy(FailoverLoadErrorPolicy())
        }
    }

    single(createdAtStart = true) { StorageManager(get(), get()) }
    single { DownloadManager(get(), get(), get(), get(), get()) }
    single { DownloadNotificationManager(get()) }
    single { DownloadQueue(get(), get(), get(), get(), get(), get()) }
    single { FileDownloader(get()) }
}
