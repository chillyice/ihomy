package top.ihomy.app.nativeclient

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import okhttp3.OkHttpClient
import top.ihomy.app.nativeclient.platform.PlatformBootstrap

class IhomyApplication : Application(), ImageLoaderFactory {
    lateinit var environment: AppEnvironment
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        PlatformBootstrap.install(this)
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
            .components { add(SvgDecoder.Factory()) }
            .crossfade(true)
            .build()
    }
}
