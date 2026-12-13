package dev.skyplanner.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Object preview images: DSS2 colour cut-outs from the CDS hips2fits service
 * (Digitized Sky Survey, STScI/Caltech; served by CDS Strasbourg). Cached on disk
 * so previews keep working at a site with no signal.
 */
object Thumbs {
    const val ATTRIBUTION = "Previews: DSS2 colour via CDS hips2fits"

    fun url(raDeg: Double, decDeg: Double, sizeArcmin: Double?): String {
        // Frame the object at ~2x its catalogued size, 6'..180'.
        val fovDeg = ((sizeArcmin ?: 8.0) * 2.0 / 60.0).coerceIn(0.1, 3.0)
        return "https://alasky.cds.unistra.fr/hips-image-services/hips2fits?hips=CDS%2FP%2FDSS2%2Fcolor" +
            "&width=256&height=256&projection=TAN&coordsys=icrs&format=jpg" +
            "&fov=%.4f&ra=%.5f&dec=%.5f".format(Locale.US, fovDeg, raDeg, decDeg)
    }

    private fun file(context: Context, id: String) = File(File(context.filesDir, "thumbs").apply { mkdirs() }, "$id.jpg")

    fun cached(context: Context, id: String): Bitmap? =
        file(context, id).takeIf { it.exists() && it.length() > 0 }?.let { BitmapFactory.decodeFile(it.absolutePath) }

    fun isCached(context: Context, id: String) = file(context, id).let { it.exists() && it.length() > 0 }

    /** Blocking; call on Dispatchers.IO. Returns null on any failure (the row just shows no image). */
    fun load(context: Context, id: String, raDeg: Double, decDeg: Double, sizeArcmin: Double?): Bitmap? {
        cached(context, id)?.let { return it }
        return runCatching {
            val c = URL(url(raDeg, decDeg, sizeArcmin)).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000; c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "SkyPlanner/0.2 (Android)")
            try {
                if (c.responseCode != 200) return null
                val bytes = c.inputStream.use { it.readBytes() }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
                file(context, id).writeBytes(bytes)
                bmp
            } finally { c.disconnect() }
        }.getOrNull()
    }
}
