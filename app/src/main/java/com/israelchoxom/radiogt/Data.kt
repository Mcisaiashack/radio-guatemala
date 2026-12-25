package com.israelchoxom.radiogt

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Station(val name: String, val url: String, val codec: String, val bitrate: Int, val state: String, val tags: String, val logo: String = "")

/** Emisoras: copia incluida en assets, refrescada desde radio-browser.info (catálogo comunitario) en cada arranque. */
object Stations {
    private val HOSTS = listOf("de1", "nl1", "at1")

    fun parse(json: String): List<Station> {
        val a = JSONArray(json)
        return List(a.length()) {
            val o = a.getJSONObject(it)
            Station(o.getString("n"), o.getString("u"), o.optString("c"), o.optInt("b"), o.optString("s"), o.optString("t"), o.optString("f"))
        }
    }

    /** Emisoras verificadas a mano que el catálogo no trae (se suman siempre). */
    fun extras(ctx: Context): List<Station> = parse(ctx.assets.open("extras.json").bufferedReader().readText())

    /** Emisoras de Guatemala del directorio TuneIn, con la transmisión ya verificada al armar la app. */
    fun more(ctx: Context): List<Station> = parse(ctx.assets.open("more.json").bufferedReader().readText())

    fun load(ctx: Context): List<Station> {
        val f = File(ctx.filesDir, "stations.json")
        return parse(if (f.exists()) f.readText() else ctx.assets.open("stations.json").bufferedReader().readText())
    }

    fun refresh(ctx: Context): List<Station>? {
        for (h in HOSTS) {
            try {
                val c = URL("https://$h.api.radio-browser.info/json/stations/search?countrycode=GT&hidebroken=true&order=clickcount&reverse=true&limit=500")
                    .openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 15000
                c.setRequestProperty("User-Agent", "RadioGuatemala/1.0")
                val src = JSONArray(c.inputStream.bufferedReader().readText())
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

/** Actualizaciones: consulta el último Release de GitHub; si hay un APK más nuevo, la app lo ofrece. */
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
        val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        val o = JSONObject(c.inputStream.bufferedReader().readText())
        val tag = o.getString("tag_name")
        val assets = o.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk") }?.getString("browser_download_url")
        return if (apk != null && isNewer(tag, cur)) tag to apk else null
    }
}
