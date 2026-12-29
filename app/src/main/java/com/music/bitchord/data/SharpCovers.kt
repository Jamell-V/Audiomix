package com.music.bitchord.data

import coil3.intercept.Interceptor
import coil3.request.ImageResult
import com.music.bitchord.data.model.artworkAt

/**
 * Every cover is asked for sharp, however small a copy the list it came from named: at least
 * [FLOOR] pixels and at high quality, on any connection.
 */
class SharpCovers : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        val sharp = sharpened(url)
        if (sharp == url) return chain.proceed()
        return chain.withRequest(chain.request.newBuilder().data(sharp).build()).proceed()
    }

    private fun sharpened(url: String): String {
        if (!url.startsWith("http")) return url
        if (url.contains("ytimg.com") || url.contains("img.youtube.com")) return url.artworkAt(FLOOR) ?: url
        if (!url.contains("googleusercontent.com") && !url.contains("ggpht.com")) return url
        SQUARE.find(url)?.let { m ->
            val size = maxOf(m.groupValues[1].toInt(), FLOOR)
            return url.replaceRange(m.range, "=s$size" + m.groupValues[2])
        }
        val m = BOX.find(url) ?: return url
        val width = m.groupValues[1].toInt()
        val height = m.groupValues[2].toInt()
        if (width <= 0 || height <= 0) return url
        // The shape is kept: a wide banner stays a wide banner.
        val grow = maxOf(1f, FLOOR.toFloat() / maxOf(width, height))
        val rest = m.groupValues[3].replace(QUALITY, "-l90")
        return url.replaceRange(m.range, "=w${(width * grow).toInt()}-h${(height * grow).toInt()}$rest")
    }

    private companion object {
        const val FLOOR = 720
        val SQUARE = Regex("""=s(\d+)([^/?=]*)$""")
        val BOX = Regex("""=w(\d+)-h(\d+)([^/?=]*)$""")
        val QUALITY = Regex("""-l\d+""")
    }
}
