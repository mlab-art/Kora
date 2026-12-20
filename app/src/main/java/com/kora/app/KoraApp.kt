package com.kora.app

import android.app.Application
import coil.Coil
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import com.kora.app.data.downloads.VideoDownloadManager
import com.kora.app.data.network.HttpClient
import com.kora.app.data.settings.AppSettings
import com.kora.app.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.ConnectionSpec
import okhttp3.Dispatcher
import okhttp3.Protocol
import java.util.concurrent.TimeUnit

class KoraApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var settingsState: StateFlow<AppSettings?>
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(applicationContext)
        VideoDownloadManager.init(applicationContext)
        // Eagerly start reading DataStore on IO immediately so PIN & settings are ready on frame 1
        settingsState = settingsRepository.settings.stateIn(
            scope = appScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

        // Initialize Coil ImageLoader asynchronously on IO so cold startup & PIN entry stay snappy
        appScope.launch {
            val imageDispatcher = Dispatcher().apply {
                maxRequests = 16
                maxRequestsPerHost = 4
            }
            val imageOkHttp = HttpClient.client.newBuilder()
                .dispatcher(imageDispatcher)
                .protocols(listOf(Protocol.HTTP_1_1))
                .connectionSpecs(
                    listOf(
                        ConnectionSpec.MODERN_TLS,
                        ConnectionSpec.COMPATIBLE_TLS,
                        ConnectionSpec.CLEARTEXT
                    )
                )
                .retryOnConnectionFailure(true)
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    val req = chain.request().newBuilder()
                        .header("User-Agent", HttpClient.DEFAULT_USER_AGENT)
                        .header("Accept", "image/jpeg,image/png,image/webp,*/*;q=0.8")
                        .build()
                    chain.proceed(req)
                }
                .build()

            Coil.setImageLoader(
                ImageLoader.Builder(this@KoraApp)
                    .okHttpClient(imageOkHttp)
                    .components {
                        add(VideoFrameDecoder.Factory())
                    }
                    .crossfade(true)
                    .build()
            )
        }
    }
}
