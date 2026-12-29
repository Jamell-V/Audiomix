package com.music.bitchord.data

import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.size.Dimension
import com.music.bitchord.data.settings.AppSettings

/**
 * On mobile data with the data saver on, covers are asked for no bigger than they are drawn,
 * so they arrive sooner. After Prism's DataSaverInterceptor (github.com/Yigder/Prism, GPL-3.0-or-later).
 */
class SmallCoversOnMobile : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        val on = AppSettings.mobileDataSaver.value && AppSettings.meteredConnection.value == true
        if (!on || !url.startsWith("http") || !(url.contains("googleusercontent.com") || url.contains("ggpht.com"))) {
            return chain.proceed()
        }
        val px = ((chain.size.width as? Dimension.Pixels)?.px ?: MAX_PX).coerceIn(96, MAX_PX)
        val small = url.substringBefore('=') + "=w$px-h$px-l70-rj"
        return chain.withRequest(chain.request.newBuilder().data(small).build()).proceed()
    }

    private companion object {
        const val MAX_PX = 400
    }
}
