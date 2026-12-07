package work.flamme.wouahmail.avatars

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateMapOf
import com.caverock.androidsvg.SVG
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Pictures of senders found in public places (Gravatar, BIMI logo, company website
 * icon), looked up once in the background and kept on the phone. Reading [photo]
 * from a composable recomposes it when the picture arrives.
 */
/** A brand or company logo (rounded square, never cropped), not a person's photo. */
fun isLogoPicture(path: String?) = path?.endsWith(".logo.png") == true

class PublicAvatars(context: Context, private val enabled: () -> Boolean) {
    private val dir = File(context.filesDir, "avatars").apply {
        mkdirs()
        // v2 tells photos from logos: forget pictures cached before that.
        if (!File(this, "v2").exists()) { listFiles()?.forEach { it.delete() }; File(this, "v2").writeText("") }
    }
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())
    /** address → picture path, "" when nothing was found. Snapshot state on purpose. */
    private val resolved = mutableStateMapOf<String, String>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    /** Logo per company domain, shared by all its senders. */
    private val domainLogos = ConcurrentHashMap<String, String>()

    /** Pictures already on disk, found without touching Compose state. */
    private val memo = ConcurrentHashMap<String, String>()

    fun photo(address: String?): String? {
        val key = address?.trim()?.lowercase()?.takeIf { '@' in it } ?: return null
        if (!enabled()) return null
        // Read first: the composable recomposes when a background lookup lands here.
        resolved[key]?.let { return it.ifEmpty { null } }
        memo[key]?.let { return it.ifEmpty { null } }
        val photo = file("p_$key")
        val logo = file("p_$key", LOGO_EXT)
        val none = file("p_$key", ".none")
        val found = listOf(photo, logo).firstOrNull { it.exists() }
        when {
            found != null && fresh(found, POSITIVE_TTL) -> { memo[key] = found.path; return found.path }
            none.exists() && fresh(none, NEGATIVE_TTL) -> { memo[key] = ""; return null }
        }
        if (pending.add(key)) pool.execute {
            try { lookup(key, photo, logo, none) } finally { pending.remove(key) }
        }
        return found?.path
    }

    /** Forget everything (setting turned off, cache cleared). */
    fun clear() {
        main.post { resolved.clear() }
        memo.clear()
        domainLogos.clear()
        dir.listFiles()?.forEach { it.delete() }
    }

    fun sizeBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0

    private fun lookup(address: String, photo: File, logo: File, none: File) {
        val domain = AvatarSources.domainOf(address)
        var network = true
        var file = photo
        val bitmap = try {
            fetchImage(AvatarSources.gravatarUrl(address))
                ?: domain?.takeUnless { AvatarSources.isFreeMail(it) }?.let { companyLogo(it) }?.also { file = logo }
        } catch (e: java.io.IOException) {
            network = false // offline or blocked: try again next time, remember nothing
            null
        } catch (e: Throwable) {
            null
        }
        if (bitmap != null) {
            if (save(bitmap, file)) { none.delete(); (if (file === photo) logo else photo).delete(); publish(address, file.path) }
        } else if (network) {
            runCatching { none.writeText("") }
            publish(address, "")
        }
    }

    /** BIMI logo of the brand, else the website icon; one lookup per domain. */
    private fun companyLogo(domain: String): Bitmap? {
        val org = AvatarSources.domainCandidates(domain).first()
        val cached = file("d_$org")
        val none = file("d_$org", ".none")
        if (cached.exists() && fresh(cached, POSITIVE_TTL)) return BitmapFactory.decodeFile(cached.path)
        if (none.exists() && fresh(none, NEGATIVE_TTL)) return null
        domainLogos[org]?.let { return if (it.isEmpty()) null else BitmapFactory.decodeFile(it) }
        val logo = listOf(domain, org).distinct().firstNotNullOfOrNull { bimiLogo(it) } ?: siteIcon(org)
        if (logo != null && save(logo, cached)) domainLogos[org] = cached.path
        else { domainLogos[org] = ""; runCatching { none.writeText("") } }
        return logo
    }

    private fun bimiLogo(domain: String): Bitmap? {
        // DNS over HTTPS: Android has no TXT lookup below API 29.
        val json = get("https://cloudflare-dns.com/dns-query?name=default._bimi.$domain&type=TXT", accept = "application/dns-json")?.decodeToString() ?: return null
        val answers = JSONObject(json).optJSONArray("Answer") ?: return null
        val url = (0 until answers.length()).mapNotNull { AvatarSources.parseBimi(answers.getJSONObject(it).optString("data")) }.firstOrNull() ?: return null
        val svg = get(url, maxBytes = 64 * 1024) ?: return null
        return runCatching {
            val doc = SVG.getFromString(svg.decodeToString())
            doc.documentWidth = SIZE.toFloat(); doc.documentHeight = SIZE.toFloat()
            Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).also { doc.renderToCanvas(Canvas(it)) }
        }.getOrNull()
    }

    private fun siteIcon(domain: String): Bitmap? {
        for (host in listOf(domain, "www.$domain")) {
            fetchImage("https://$host/apple-touch-icon.png", minSize = 48)?.let { return framed(it) }
        }
        val home = runCatching { get("https://$domain/", maxBytes = 256 * 1024) ?: get("https://www.$domain/", maxBytes = 256 * 1024) }.getOrNull()
        if (home != null) {
            for (link in AvatarSources.iconLinks(home.decodeToString(), "https://$domain").take(3)) {
                fetchImage(link, minSize = 32)?.let { return framed(it) }
            }
        }
        return fetchImage("https://$domain/favicon.ico", minSize = 32)?.let { framed(it) }
    }

    private fun fetchImage(url: String, minSize: Int = 1): Bitmap? {
        val bytes = get(url, maxBytes = 512 * 1024) ?: return null
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        return b.takeIf { it.width >= minSize && it.height >= minSize }
    }

    /** null for anything but a 200; IOException when the network is not there. */
    private fun get(url: String, accept: String? = null, maxBytes: Int = 512 * 1024): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 8000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "WouahMail")
        accept?.let { c.setRequestProperty("Accept", it) }
        return try {
            if (c.responseCode != 200 || !c.url.protocol.equals("https", true)) return null
            c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); if (out.size() > maxBytes) return null
                }
                out.toByteArray()
            }
        } catch (e: java.net.UnknownHostException) {
            null // the company has no such site: not a network problem
        } catch (e: javax.net.ssl.SSLException) {
            null
        } finally { c.disconnect() }
    }

    /** Small or transparent icons sit on white with a margin, so the circle crop keeps them whole. */
    private fun framed(icon: Bitmap): Bitmap {
        val transparent = icon.hasAlpha() && Color.alpha(icon.getPixel(0, 0)) < 200
        val small = icon.width < 120
        if (!transparent && !small) return icon
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val inner = (SIZE * 0.6f).toInt()
        val left = (SIZE - inner) / 2
        canvas.drawBitmap(icon, null, Rect(left, left, left + inner, left + inner), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun save(bitmap: Bitmap, file: File): Boolean = runCatching {
        val scaled = if (bitmap.width > SIZE || bitmap.height > SIZE) Bitmap.createScaledBitmap(bitmap, SIZE, SIZE, true) else bitmap
        val tmp = File(file.path + ".tmp")
        tmp.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
        tmp.renameTo(file)
    }.getOrDefault(false)

    private fun publish(address: String, path: String) {
        memo[address] = path
        main.post { resolved[address] = path }
    }

    private fun file(key: String, ext: String = ".png") = File(dir, AvatarSources.sha256(key).take(32) + ext)
    private fun fresh(f: File, ttl: Long) = System.currentTimeMillis() - f.lastModified() < ttl

    private companion object {
        const val SIZE = 192
        const val LOGO_EXT = ".logo.png"
        const val POSITIVE_TTL = 30L * 24 * 3600 * 1000
        const val NEGATIVE_TTL = 7L * 24 * 3600 * 1000
    }
}
