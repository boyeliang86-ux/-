package com.scarletia.feiyuefanlu

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.scarletia.feiyuefanlu.data.local.AppDatabase
import com.scarletia.feiyuefanlu.data.local.DetailCache
import com.scarletia.feiyuefanlu.data.remote.ApiClients
import com.scarletia.feiyuefanlu.data.remote.FeedRemoteClient
import com.scarletia.feiyuefanlu.data.repository.FeedRepository
import com.scarletia.feiyuefanlu.data.repository.SeasonRepository
import com.scarletia.feiyuefanlu.data.repository.WatchRepository
import com.scarletia.feiyuefanlu.data.settings.NetworkSettings
import com.scarletia.feiyuefanlu.data.settings.SettingsStore
import com.scarletia.feiyuefanlu.ui.landscape.AniListLandscapeProvider
import com.scarletia.feiyuefanlu.ui.landscape.BangumiPosterProvider
import com.scarletia.feiyuefanlu.ui.landscape.BilibiliLandscapeProvider
import com.scarletia.feiyuefanlu.ui.landscape.DiskLandscapeCoverCache
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeCoverResolver
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeIdMap
import com.scarletia.feiyuefanlu.usagelog.UsageLogConfig
import com.scarletia.feiyuefanlu.usagelog.UsageLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

class FeiyueApp : Application(), ImageLoaderFactory {
    lateinit var database: AppDatabase
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var apiClients: ApiClients
        private set
    lateinit var seasonRepository: SeasonRepository
        private set
    lateinit var watchRepository: WatchRepository
        private set
    lateinit var feedRepository: FeedRepository
        private set
    lateinit var detailCache: DetailCache
        private set

    private val _landscapeCoverResolver = MutableStateFlow(LandscapeCoverResolver.Local)
    val landscapeCoverResolver: StateFlow<LandscapeCoverResolver> = _landscapeCoverResolver.asStateFlow()

    @Volatile
    var currentNetworkSettings: NetworkSettings = NetworkSettings()
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        UsageLogger.init(
            this,
            UsageLogConfig(
                maxFileBytes = 512 * 1024,
                retentionDays = 7,
                maxTotalBytes = 5L * 1024 * 1024,
                recordSearchQueries = true,
            ),
        )
        UsageLogger.installCrashHandler()
        UsageLogger.logAppStart(coldStart = true)

        database = AppDatabase.create(this)
        settingsStore = SettingsStore(this)
        apiClients = ApiClients { currentNetworkSettings }
        detailCache = DetailCache(this)
        seasonRepository = SeasonRepository(this, database.seasonCacheDao(), apiClients, detailCache)
        watchRepository = WatchRepository(database.watchRecordDao())
        feedRepository = FeedRepository(this, FeedRemoteClient(apiClients.okHttp), apiClients.json)

        val coverCache = DiskLandscapeCoverCache(File(cacheDir, "landscape_cover_cache"))
        val providers = listOf(
            AniListLandscapeProvider(),
            BilibiliLandscapeProvider(),
            BangumiPosterProvider(),
        )
        _landscapeCoverResolver.value = LandscapeCoverResolver(
            idMap = LandscapeIdMap.Empty,
            providers = providers,
            cache = coverCache,
            imageUrlTransform = apiClients::rewriteCoverUrl,
        )

        appScope.launch {
            val idMap = LandscapeIdMap.loadFromAssets(this@FeiyueApp)
            _landscapeCoverResolver.value = LandscapeCoverResolver(
                idMap = idMap,
                providers = providers,
                cache = coverCache,
                imageUrlTransform = apiClients::rewriteCoverUrl,
            )
        }

        appScope.launch {
            settingsStore.settingsFlow.collect { s ->
                currentNetworkSettings = s.network
            }
        }

        appScope.launch {
            feedRepository.loadCache()
        }
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient(apiClients.okHttp)
            .crossfade(true)
            .build()
}
