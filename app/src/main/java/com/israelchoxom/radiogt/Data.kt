package com.israelchoxom.radiogt

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Station(val name: String, val url: String, val codec: String, val bitrate: Int, val state: String, val tags: String, val logo: String = "")

/** Reintentos automáticos de reconexión (los usa el servicio y la pantalla, para mostrar "Sin señal" solo al final). */
const val MAX_RETRIES = 4

private fun get(url: String, ms: Int = 15000): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 8000; c.readTimeout = ms
    c.setRequestProperty("User-Agent", "RadioGuatemala/1.0")
    return c.inputStream.bufferedReader().readText()
}

/**
 * Catálogo de emisoras. Tres fuentes:
 *  - stations.json: radio-browser.info, se refresca en cada arranque.
 *  - more.json / extras.json: lista propia verificada, vive en este repo de GitHub; la app baja la última versión
 *    en cada arranque, así que se pueden agregar emisoras sin publicar un APK nuevo.
 * Cada archivo tiene copia en assets (primer uso / sin internet).
 */
object Stations {
    private val HOSTS = listOf("de1", "nl1", "at1")
    private const val RAW = "https://raw.githubusercontent.com/${Update.REPO}/main/app/src/main/assets/"

    fun parse(json: String): List<Station> {
        val a = JSONArray(json)
        return List(a.length()) {
            val o = a.getJSONObject(it)
            Station(o.getString("n"), o.getString("u"), o.optString("c"), o.optInt("b"), o.optString("s"), o.optString("t"), o.optString("f"))
        }
    }

    /** La copia descargada solo vale si es más nueva que la instalación de la app (si no, manda la de assets). */
    fun load(ctx: Context, name: String): List<Station> {
        val f = File(ctx.filesDir, name)
        val installed = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime
        if (f.exists() && f.lastModified() > installed) runCatching { return parse(f.readText()) }
        return parse(ctx.assets.open(name).bufferedReader().readText())
    }

    /** Baja la última lista propia desde GitHub (null si no hay red o viene vacía). */
    fun remote(ctx: Context, name: String): List<Station>? = try {
        val txt = get(RAW + name)
        val l = parse(txt)
        if (l.isEmpty()) null else { File(ctx.filesDir, name).writeText(txt); l }
    } catch (_: Exception) {
        null
    }

    fun refresh(ctx: Context): List<Station>? {
        for (h in HOSTS) {
            try {
                val src = JSONArray(get("https://$h.api.radio-browser.info/json/stations/search?countrycode=GT&hidebroken=true&order=clickcount&reverse=true&limit=500"))
                val seen = HashSet<String>()
                val out = JSONArray()
                for (i in 0 until src.length()) {
                    val o = src.getJSONObject(i)
                    val u = o.optString("url_resolved").ifEmpty { o.optString("url") }
                    val n = o.optString("name").replace(Regex("\\s+"), " ").trim(' ', '.', '-')
                    if (u.isEmpty() || n.isEmpty() || !seen.add(u)) continue
                    out.put(
                        JSONObject().put("n", n).put("u", u).put("c", o.optString("codec")).put("b", o.optInt("bitrate"))
                            .put("s", o.optString("state").trim()).put("f", o.optString("favicon").trim().takeIf { it.startsWith("http") } ?: "")
                            .put("t", o.optString("tags").split(',').filter { it.isNotBlank() }.take(3).joinToString(", "))
                    )
                }
                if (out.length() < 20) continue // respuesta sospechosamente corta: conserva lo que ya hay
                val txt = out.toString()
                File(ctx.filesDir, "stations.json").writeText(txt)
                return parse(txt)
            } catch (_: Exception) {
            }
        }
        return null
    }
}

/** Actualizaciones: consulta el último Release de GitHub; si hay un APK más nuevo, la app lo descarga e instala. */
object Update {
    const val REPO = "Mcisaiashack/radio-guatemala"

    fun isNewer(tag: String, cur: String): Boolean {
        fun p(v: String) = v.trimStart('v', 'V').split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val a = p(tag); val b = p(cur)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** (etiqueta, url del APK) si hay versión más nueva que [cur]; null si no o sin red. */
    fun check(cur: String): Pair<String, String>? = runCatching { fetch(cur) }.getOrNull()

    /** Igual que [check] pero lanza excepción si no hay red (para distinguir "al día" de "sin conexión"). */
    fun fetch(cur: String): Pair<String, String>? {
        val o = JSONObject(get("https://api.github.com/repos/$REPO/releases/latest", 8000))
        val tag = o.getString("tag_name")
        val assets = o.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk") }?.getString("browser_download_url")
        return if (apk != null && isNewer(tag, cur)) tag to apk else null
    }

    /**
     * Descarga el APK dentro de la app y abre el instalador. Devuelve false si primero hay que dar el permiso
     * "instalar apps desconocidas" (se abre su pantalla; al volver, se toca de nuevo).
     */
    fun install(ctx: Context, tag: String, url: String, onDone: () -> Unit): Boolean {
        val app = ctx.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) {
            app.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val f = File(app.getExternalFilesDir(null), "RadioGuatemala-$tag.apk").also { it.delete() }
        val dm = app.getSystemService(DownloadManager::class.java)
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(url)).setTitle("Radio Guatemala $tag").setDestinationUri(Uri.fromFile(f))
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        )
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return
                app.unregisterReceiver(this)
                onDone()
                if (f.exists() && f.length() > 100_000) app.startActivity(
                    Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(app, "${app.packageName}.files", f), "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_NOT_EXPORTED)
        return true
    }
}
