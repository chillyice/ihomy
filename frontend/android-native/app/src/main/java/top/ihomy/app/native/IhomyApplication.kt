package top.ihomy.app.nativeclient

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import okhttp3.OkHttpClient

class IhomyApplication : Application(), ImageLoaderFactory {
    lateinit var environment: AppEnvironment
        private set

    override fun onCreate() {
        super.onCreate()
        environment = AppEnvironment(this)
    }

    override fun newImageLoader(): ImageLoader {
        val client: OkHttpClient = if (::environment.isInitialized) {
            environment.imageOkHttpClient
        } else {
            OkHttpClient()
        }
        return ImageLoader.Builder(this)
            .okHttpClient { client }
            .crossfade(true)
            .build()
    }
}
