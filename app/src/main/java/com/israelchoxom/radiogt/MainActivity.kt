package com.israelchoxom.radiogt

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.text.Normalizer
import kotlin.concurrent.thread

const val CUSTOM = "Agregada por ti"
val CATS = listOf("Todas", "Favoritas", "Recientes", "Cristianas", "Católicas", "Música", "Noticias")

private val RX_CATH = Regex("cat[oó]lic|catholic|\\bmar[ií]a\\b|parroqui|di[oó]cesis|virgen|guadalupe", RegexOption.IGNORE_CASE)
private val RX_CHR = Regex(
    "crist|christ|evang|gospel|jes[uú]s|\\bdios\\b|biblia|alabanz|bendici|religio|ministeri|iglesia|se[ñn]or|esp[ií]ritu|gloria|aleluya|shalom|ebenezer|" +
        "emman?uel|\\bsi[oó]n\\b|redenci|restauraci|manantial|felove|renuevo|profet|pentecost|adoraci|apost|salvaci|ungid|unci[oó]n|rhema|peniel|trompeta|celestial|nazar",
    RegexOption.IGNORE_CASE
)
private val RX_NEWS = Regex("news|noticia|talk|periodis|informativ|deport|sport|opini[oó]n|emisoras unidas|punto 90", RegexOption.IGNORE_CASE)

/** Categoría por nombre y género (el catálogo no trae una categoría propia). */
fun catOf(s: Station): String {
    val b = "${s.name} ${s.tags}"
    return when {
        RX_CATH.containsMatchIn(b) -> "Católicas"
        RX_CHR.containsMatchIn(b) -> "Cristianas"
        RX_NEWS.containsMatchIn(b) -> "Noticias"
        else -> "Música"
    }
}

/** Minúsculas y sin tildes, para que "estereo" encuentre "Estéreo". */
fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

class Radio(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("radio", 0)
    private var base by mutableStateOf(Stations.load(app, "stations.json"))
    private var extras by mutableStateOf(Stations.load(app, "extras.json"))
    private var more by mutableStateOf(Stations.load(app, "more.json"))
    var custom by mutableStateOf(loadCustom())
    val stations: List<Station> by derivedStateOf { (custom + extras + base + more).distinctBy { it.url } }
    val cats: Map<String, String> by derivedStateOf { stations.associate { it.url to catOf(it) } }
    val counts: Map<String, Int> by derivedStateOf { cats.values.groupingBy { it }.eachCount() }
    val blobs: Map<String, String> by derivedStateOf { stations.associate { it.url to fold("${it.name} ${it.state} ${it.tags}") } }
    var current by mutableStateOf<Station?>(null)
    var playing by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var song by mutableStateOf("")
    var favs by mutableStateOf(prefs.getStringSet("f", emptySet())!!.toSet())
    var recents by mutableStateOf(prefs.getString("r", "")!!.split('\n').filter { it.isNotEmpty() })
    var sleepAt by mutableLongStateOf(0L)
    var update by mutableStateOf<Pair<String, String>?>(null)
    var downloading by mutableStateOf(false)
    val version: String = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
    var checking by mutableStateOf(false)
    var updateMsg by mutableStateOf("")

    private var ctl: MediaController? = null
    private var pending: Station? = null
    private var errors = 0
    private var sleepStep = -1
    private var cleared = false
    private val handler = Handler(Looper.getMainLooper())
    private val sleepRun = Runnable { sleepAt = 0; sleepStep = -1; stop(); if (cleared) MediaController.releaseFuture(fut) }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying; if (isPlaying) { errors = 0; failed = false } }
        override fun onPlaybackStateChanged(state: Int) { loading = state == Player.STATE_BUFFERING || (errors in 1..MAX_RETRIES && failed.not() && ctl?.playWhenReady == true) }
        override fun onPlayerError(error: PlaybackException) {
            playing = false
            if (++errors > MAX_RETRIES) { failed = true; loading = false } else loading = true // el servicio ya está reintentando
        }
        override fun onMediaMetadataChanged(m: MediaMetadata) { song = m.title?.toString().orEmpty() }
    }
    private val fut = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlayerService::class.java))).buildAsync()

    init {
        prefs.getString("last", null)?.let { u -> current = stations.firstOrNull { it.url == u } }
        fut.addListener({
            val c = fut.get(); ctl = c; c.addListener(listener)
            // si el servicio ya estaba sonando (app reabierta), recupera la emisora actual
            val u = c.currentMediaItem?.localConfiguration?.uri?.toString()
            if (u != null && c.playbackState != Player.STATE_IDLE) { current = stations.firstOrNull { it.url == u } ?: current; playing = c.isPlaying }
            pending?.let { start(it); pending = null }
        }, ContextCompat.getMainExecutor(app))
        thread {
            Stations.refresh(app)?.let { base = it }
            Stations.remote(app, "more.json")?.let { more = it }
            Stations.remote(app, "extras.json")?.let { extras = it }
            update = Update.check(version)
        }
    }

    /** Revisión manual desde "Acerca de". */
    fun checkUpdate() {
        if (checking) return
        checking = true; updateMsg = ""
        thread {
            updateMsg = try {
                Update.fetch(version)?.let { update = it; "Hay una versión nueva: ${it.first}" } ?: "Estás al día · v$version"
            } catch (_: Exception) { "No pude revisar: sin conexión" }
            checking = false
        }
    }

    /** Descarga e instala la versión nueva sin salir de la app. */
    fun install() {
        val u = update ?: return
        if (downloading) return
        downloading = Update.install(getApplication(), u.first, u.second) { downloading = false }
    }

    /** Al tocar la notificación de actualización: busca la versión y la instala sin pasos extra. */
    fun installLatest() {
        thread {
            val u = update ?: Update.check(version)?.also { update = it }
            if (u != null) install()
        }
    }

    fun play(s: Station) {
        errors = 0
        prefs.edit().putString("last", s.url).apply()
        recents = (listOf(s.url) + recents.filter { it != s.url }).take(20)
        prefs.edit().putString("r", recents.joinToString("\n")).apply()
        start(s)
    }

    private fun start(s: Station) {
        current = s; failed = false; song = ""
        val c = ctl ?: run { pending = s; return }
        c.setMediaItem(
            MediaItem.Builder().setUri(s.url).setMediaMetadata(
                MediaMetadata.Builder().setTitle(s.name).setArtist("Radio Guatemala")
                    .apply { if (s.logo.isNotEmpty()) setArtworkUri(Uri.parse(s.logo)) }.build()
            ).build()
        )
        c.prepare(); c.play()
    }

    fun stop() { ctl?.stop(); playing = false; loading = false; errors = 0 }

    /** En vivo no se "pausa": se detiene y al volver se reconecta al directo. */
    fun toggle() {
        val s = current ?: return
        val c = ctl
        if (c != null && c.playWhenReady && c.playbackState != Player.STATE_IDLE || loading) stop() else play(s)
    }

    fun step(d: Int, list: List<Station>) {
        if (list.isEmpty()) return
        val i = list.indexOfFirst { it.url == current?.url }
        play(list[(i + d + list.size) % list.size])
    }

    /** Temporizador para dormir: cada toque pasa a 15, 30, 60, 90 min y luego se apaga. */
    fun sleepNext() {
        val steps = listOf(15, 30, 60, 90)
        handler.removeCallbacks(sleepRun)
        sleepStep++
        if (sleepStep >= steps.size) { sleepStep = -1; sleepAt = 0; return }
        sleepAt = System.currentTimeMillis() + steps[sleepStep] * 60_000L
        handler.postDelayed(sleepRun, steps[sleepStep] * 60_000L)
    }

    private fun loadCustom() = runCatching {
        val a = org.json.JSONArray(prefs.getString("c", "[]"))
        List(a.length()) { Station(a.getJSONObject(it).getString("n"), a.getJSONObject(it).getString("u"), "", 0, CUSTOM, "") }
    }.getOrDefault(emptyList())

    private fun saveCustom() = prefs.edit().putString("c", org.json.JSONArray(custom.map { org.json.JSONObject().put("n", it.name).put("u", it.url) }).toString()).apply()

    /** Emisoras que no están en el catálogo: el usuario pone nombre y enlace del stream. */
    fun add(name: String, url: String) {
        custom = listOf(Station(name.trim(), url.trim(), "", 0, CUSTOM, "")) + custom.filter { it.url != url.trim() }
        saveCustom()
    }

    fun remove(s: Station) { custom = custom - s; saveCustom() }

    fun fav(s: Station) {
        favs = if (s.url in favs) favs - s.url else favs + s.url
        prefs.edit().putStringSet("f", favs).apply()
    }

    override fun onCleared() {
        cleared = true
        ctl?.removeListener(listener)
        if (sleepAt == 0L) MediaController.releaseFuture(fut) // con temporizador activo, el control sigue vivo hasta apagar
    }
}

class MainActivity : ComponentActivity() {
    private val radio: Radio by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        UpdateWorker.schedule(this)
        if (intent?.getBooleanExtra(UpdateWorker.EXTRA_INSTALL, false) == true) radio.installLatest()
        setContent { App(radio) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(UpdateWorker.EXTRA_INSTALL, false)) radio.installLatest()
    }
}

fun Modifier.desc(text: String) = semantics { contentDescription = text }

@Composable
fun App(r: Radio) {
    var query by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("Todas") }
    var open by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    val list = remember(r.stations, query, cat, r.favs, r.recents) {
        val byCat = when (cat) {
            "Todas" -> r.stations
            "Favoritas" -> r.stations.filter { it.url in r.favs }
            "Recientes" -> r.recents.mapNotNull { u -> r.stations.firstOrNull { it.url == u } }
            else -> r.stations.filter { r.cats[it.url] == cat }
        }
        val q = fold(query.trim())
        if (q.isEmpty()) byCat else byCat.filter { r.blobs[it.url]?.contains(q) == true }
    }
    BackHandler(open) { open = false }
    Box(Modifier.fillMaxSize().background(Ink)) {
        LazyColumn(contentPadding = PaddingValues(bottom = if (r.current != null) 110.dp else 24.dp)) {
            item { Header(r.stations.size) { about = true } }
            item { HuipilBand() }
            r.update?.let { u -> item { UpdateBanner(r, u.first) } }
            item {
                Column(Modifier.padding(vertical = 14.dp)) {
                    Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp)).background(CardBg).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text("Buscar emisora, ciudad o género…", color = Color.White.copy(alpha = 0.4f), fontSize = 15.sp)
                        BasicTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Gold))
                    }
                    Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (c in CATS) {
                            val n = when (c) { "Todas" -> r.stations.size; "Favoritas" -> r.favs.size; "Recientes" -> r.recents.size; else -> r.counts[c] ?: 0 }
                            Pill((if (c == "Favoritas") "♥ " else "") + "$c · $n", cat == c) { cat = c }
                        }
                        Pill("＋ Agregar", false) { adding = true }
                    }
                }
            }
            items(list, key = { it.url }) { s ->
                StationRow(r, s, s.url == r.current?.url, onPlay = { r.play(s) })
            }
            if (list.isEmpty()) item {
                Text(when {
                    query.isNotBlank() -> "Sin resultados para \"$query\"."
                    cat == "Favoritas" -> "Aún no tienes favoritas.\nToca el corazón en una emisora."
                    cat == "Recientes" -> "Aquí aparecerán las emisoras que escuches."
                    else -> "Sin resultados."
                }, color = Color.White.copy(alpha = 0.5f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(40.dp))
            }
            item { Footer() }
        }
        if (adding) AddDialog(r) { adding = false }
        if (about) AboutDialog(r) { about = false }
        r.current?.let { s ->
            Box(Modifier.align(Alignment.BottomCenter)) { Mini(r, s) { open = true } }
            AnimatedVisibility(open, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                Full(r, s, list.ifEmpty { r.stations }) { open = false }
            }
        }
    }
}

@Composable
private fun Header(n: Int, onAbout: () -> Unit) = Box(Modifier.fillMaxWidth().height(290.dp)) {
    Skyline(Modifier.fillMaxSize())
    Text("i", color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp, textAlign = TextAlign.Center,
        modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(14.dp).size(36.dp).clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.3f)).desc("Acerca de y actualizaciones").clickable(onClick = onAbout).padding(top = 7.dp))
    Column(Modifier.statusBarsPadding().padding(horizontal = 22.dp, vertical = 14.dp)) {
        Text("EN VIVO · GUATEMALA", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        Text("Radio\nGuatemala", color = Color.White, fontSize = 40.sp, lineHeight = 42.sp, fontWeight = FontWeight.Black)
        Text("$n emisoras · por Israel Choxom", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
    }
}

@Composable
private fun UpdateBanner(r: Radio, tag: String) {
    Text(if (r.downloading) "Descargando la actualización…" else "Nueva versión $tag · toca para instalar", color = Ink, fontWeight = FontWeight.Bold, fontSize = 13.sp,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().background(Gold).clickable { r.install() }.padding(12.dp))
}

@Composable
private fun Pill(text: String, on: Boolean, click: () -> Unit) = Text(
    text, color = if (on) Ink else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Gold else CardBg).clickable(onClick = click).padding(horizontal = 16.dp, vertical = 9.dp)
)

@Composable
private fun StationRow(r: Radio, s: Station, current: Boolean, onPlay: () -> Unit) {
    val (a, _) = pal(s.name)
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp).clip(RoundedCornerShape(20.dp))
            .background(if (current) Brush.horizontalGradient(listOf(a.copy(alpha = 0.45f), CardBg)) else SolidColor(CardBg))
            .clickable(onClick = onPlay).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(s, 56.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOf(s.state.ifEmpty { "Guatemala" }, s.tags, if (s.bitrate > 0) "${s.codec} ${s.bitrate}k" else "").filter { it.isNotEmpty() }.joinToString(" · ")
            Text(sub, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (current) { Eq(r.playing, a.copy(alpha = 1f), Modifier.padding(horizontal = 8.dp)) }
        if (s.state == CUSTOM) Text("✕", color = Color.White.copy(alpha = 0.5f), fontSize = 16.sp,
            modifier = Modifier.clip(CircleShape).clickable { r.remove(s) }.padding(8.dp))
        Box(Modifier.size(42.dp).clip(CircleShape).desc("Favorita").clickable { r.fav(s) }, contentAlignment = Alignment.Center) {
            HeartIcon(s.url in r.favs, Modifier.size(22.dp))
        }
    }
}

private fun status(r: Radio, s: Station) = when {
    r.failed -> "Sin señal · toca ▶ para reintentar"
    r.loading -> "Conectando…"
    r.playing -> r.song.takeIf { it.isNotBlank() && it != s.name } ?: "En vivo"
    else -> "Detenida"
}

@Composable
private fun Mini(r: Radio, s: Station, onOpen: () -> Unit) {
    val (a, b) = pal(s.name)
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(10.dp).clip(RoundedCornerShape(24.dp))
            .background(Brush.horizontalGradient(listOf(a, b))).clickable(onClick = onOpen).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(s, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status(r, s), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlayButton(r, 46)
    }
}

@Composable
private fun PlayButton(r: Radio, size: Int) = Box(
    Modifier.size(size.dp).clip(CircleShape).background(Color.White).desc(if (r.playing) "Detener" else "Reproducir").clickable { r.toggle() }, contentAlignment = Alignment.Center
) {
    if (r.loading) CircularProgressIndicator(Modifier.size((size / 2).dp), color = Ink, strokeWidth = 2.5.dp)
    else PlayIcon(r.playing, Ink, Modifier.size((size / 1.8f).dp))
}

@Composable
private fun Full(r: Radio, s: Station, list: List<Station>, onClose: () -> Unit) {
    val (_, b) = pal(s.name)
    val blink by rememberInfiniteTransition(label = "live").animateFloat(0.3f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(b, Ink, Ink)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HuipilBand(Modifier.statusBarsPadding())
        Box(Modifier.fillMaxWidth().padding(8.dp)) {
            Box(Modifier.size(48.dp).clip(CircleShape).desc("Cerrar").clickable(onClick = onClose), contentAlignment = Alignment.Center) { ChevronDown(Color.White, Modifier.size(30.dp)) }
            Text("REPRODUCIENDO", color = Gold, fontSize = 12.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.weight(1f))
        Box(contentAlignment = Alignment.Center) {
            Disc(s, r.playing, Modifier.size(270.dp))
            if (s.logo.isNotEmpty()) Cover(s, 96.dp)
        }
        Spacer(Modifier.height(26.dp))
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).alpha(if (r.playing) blink else 0.4f).clip(CircleShape).background(Huipil))
            Spacer(Modifier.width(7.dp))
            Text("EN VIVO", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        }
        Text(s.name, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2,
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp))
        Text(status(r, s), color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2,
            modifier = Modifier.padding(horizontal = 28.dp))
        Spacer(Modifier.height(10.dp))
        Eq(r.playing, Gold)
        Spacer(Modifier.weight(1f))
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Box(Modifier.size(46.dp).clip(CircleShape).desc("Favorita").clickable { r.fav(s) }, contentAlignment = Alignment.Center) { HeartIcon(s.url in r.favs, Modifier.size(26.dp)) }
            Box(Modifier.size(52.dp).clip(CircleShape).desc("Anterior").clickable { r.step(-1, list) }, contentAlignment = Alignment.Center) { SkipIcon(false, Color.White, Modifier.size(32.dp)) }
            PlayButton(r, 76)
            Box(Modifier.size(52.dp).clip(CircleShape).desc("Siguiente").clickable { r.step(1, list) }, contentAlignment = Alignment.Center) { SkipIcon(true, Color.White, Modifier.size(32.dp)) }
            Spacer(Modifier.size(46.dp))
        }
        Spacer(Modifier.height(18.dp))
        Pill(if (r.sleepAt > 0) "☾ Se apaga ${java.text.SimpleDateFormat("h:mm a", java.util.Locale("es", "GT")).format(java.util.Date(r.sleepAt))}" else "☾ Dormir", r.sleepAt > 0) { r.sleepNext() }
        Spacer(Modifier.height(16.dp))
        Text("Creado por Israel Choxom", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
            modifier = Modifier.navigationBarsPadding().padding(bottom = 18.dp))
    }
}

@Composable
private fun Footer() = Column(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    HuipilBand()
    Text("Hecho con ♥ en Guatemala", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 18.dp))
    Text("Creado por Israel Choxom", color = Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 4.dp))
    Text("Catálogo de emisoras: radio-browser.info", color = Color.White.copy(alpha = 0.35f), fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun AddDialog(r: Radio, onClose: () -> Unit) = androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val ok = name.isNotBlank() && url.trim().startsWith("http")
    Column(Modifier.clip(RoundedCornerShape(24.dp)).background(CardBg).padding(22.dp)) {
        Text("Agregar emisora", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
        Text("Para una radio que no esté en la lista, pega el enlace de su transmisión en vivo (el que empieza con http).",
            color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
        for ((v, hint) in listOf("n" to "Nombre (ej. La Voz de la Trompeta)", "u" to "Enlace del stream (http…)")) {
            val value = if (v == "n") name else url
            Box(Modifier.fillMaxWidth().padding(bottom = 10.dp).height(46.dp).clip(RoundedCornerShape(23.dp)).background(Ink).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, color = Color.White.copy(alpha = 0.35f), fontSize = 14.sp, maxLines = 1)
                BasicTextField(value, { if (v == "n") name = it else url = it }, Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp), cursorBrush = SolidColor(Gold))
            }
        }
        Text("Guardar", color = Ink, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(50)).background(if (ok) Gold else Gold.copy(alpha = 0.3f))
                .clickable(enabled = ok) { r.add(name, url); onClose() }.padding(12.dp))
    }
}

@Composable
private fun AboutDialog(r: Radio, onClose: () -> Unit) = androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
    Column(Modifier.clip(RoundedCornerShape(24.dp)).background(CardBg).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Radio Guatemala", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
        Text("Versión ${r.version}", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
        Text("Creado por Israel Choxom", color = Gold, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp))
        val up = r.update
        Text(if (r.checking) "Buscando…" else "Buscar actualización", color = Ink, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Gold).clickable(enabled = !r.checking) { r.checkUpdate() }.padding(12.dp))
        if (r.updateMsg.isNotEmpty()) Text(r.updateMsg, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
        if (up != null) Text(if (r.downloading) "Descargando…" else "Instalar ${up.first}", color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(50)).background(Quetzal)
                .clickable(enabled = !r.downloading) { r.install() }.padding(12.dp))
        if (up != null) Text("Se descarga aquí mismo y se abre el instalador. La primera vez Android pide permitir instalar desde Radio Guatemala.",
            color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}
