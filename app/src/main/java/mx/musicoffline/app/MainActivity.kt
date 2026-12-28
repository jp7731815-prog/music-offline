package mx.musicoffline.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import java.io.File

private val Negro = Color(0xFF07070D)
private val Azul = Color(0xFF111A3A)
private val Panel = Color(0xFF141830)
private val Morado = Color(0xFF9B6BFF)
private val Suave = Color(0xFFA9AEC9)

class MainActivity : ComponentActivity() {
    private val vm: Vm by viewModels()
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Morado, onPrimary = Color.White, background = Negro, onBackground = Color.White, surface = Negro, onSurface = Color.White,
                    surfaceVariant = Panel, onSurfaceVariant = Suave, surfaceContainer = Panel, surfaceContainerHigh = Panel, surfaceContainerHighest = Panel,
                    secondaryContainer = Morado.copy(alpha = .28f), onSecondaryContainer = Color.White, error = Color(0xFFFF8A8A),
                )
            ) { CompositionLocalProvider(LocalContentColor provides Color.White) { Root(vm) } }
        }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    INICIO("Inicio", Icons.Filled.Home), BUSCAR("Buscar", Icons.Filled.Search),
    DESCARGAS("Descargas", Icons.Filled.Download), BIBLIOTECA("Biblioteca", Icons.Filled.LibraryMusic)
}

private fun time(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private fun megas(b: Long) = if (b >= 1_000_000_000) "%.2f GB".format(b / 1e9) else "%.1f MB".format(b / 1e6)

@Composable
private fun Root(vm: Vm) {
    var tab by rememberSaveable { mutableStateOf(Tab.INICIO) }
    var open by rememberSaveable { mutableStateOf(false) }
    var list by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by remember { mutableStateOf<Song?>(null) }
    val snack = remember { SnackbarHostState() }

    if (Build.VERSION.SDK_INT >= 33) {
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        var asked by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) { if (!asked) { asked = true; ask.launch(Manifest.permission.POST_NOTIFICATIONS) } }
    }
    LaunchedEffect(vm.message) { vm.message?.let { vm.message = null; snack.showSnackbar(it) } }
    BackHandler(tab != Tab.INICIO || list != null) { if (list != null) list = null else tab = Tab.INICIO }

    Box(Modifier.fillMaxSize().background(Negro)) {
        Scaffold(
            containerColor = Color.Transparent, contentColor = Color.White,
            modifier = Modifier.background(Brush.verticalGradient(0f to Azul, .45f to Negro)),
            snackbarHost = { SnackbarHost(snack) },
            bottomBar = {
                Column(Modifier.background(Negro)) {
                    if (vm.now.song != null) Mini(vm) { open = true }
                    NavigationBar(containerColor = Negro, tonalElevation = 0.dp) {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(tab == t, { tab = t; list = null }, { Icon(t.icon, null) }, label = { Text(t.label, maxLines = 1) })
                        }
                    }
                }
            },
        ) { pad ->
            AnimatedContent(tab, Modifier.padding(pad).consumeWindowInsets(pad), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "pantalla") { t ->
                when (t) {
                    Tab.INICIO -> Home(vm) { adding = it }
                    Tab.BUSCAR -> Search(vm) { adding = it }
                    Tab.DESCARGAS -> DownloadsScreen(vm) { adding = it }
                    Tab.BIBLIOTECA -> Library(vm, list, { list = it }) { adding = it }
                }
            }
        }
        AnimatedVisibility(open && vm.now.song != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            BackHandler { open = false }
            Full(vm, { open = false }) { adding = it }
        }
    }
    adding?.let { AddDialog(vm, it) { adding = null } }
}

@Composable
private fun Cover(s: Song?, size: Dp, round: Dp = 8.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(round)).background(Brush.linearGradient(listOf(Color(0xFF5B35C9), Azul))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(alpha = .7f), modifier = Modifier.size(size * .45f))
        if (s != null && s.art.isNotEmpty())
            AsyncImage(s.coverFile?.let(::File) ?: s.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun Title(text: String) = Text(text, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 20.dp, 16.dp, 8.dp))

@Composable
private fun Row(vm: Vm, s: Song, list: List<Song>, onAdd: (Song) -> Unit, onRemove: ((Song) -> Unit)? = null) {
    val states by vm.states.collectAsStateWithLifecycle()
    val saved = states[s.id]
    val current = vm.now.song?.id == s.id
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { vm.play(list, s) }.padding(start = 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(saved ?: s, 52.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, color = if (current) Morado else Color.White)
            val parts = listOfNotNull(s.artist, if (s.durationMs > 0) time(s.durationMs) else null)
            Text(parts.joinToString("  ·  "), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Suave, fontSize = 14.sp)
        }
        DownloadButton(vm, s, saved) { confirm = true }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "Más opciones", tint = Suave) }
            DropdownMenu(menu, { menu = false }) {
                val c = LocalContext.current
                DropdownMenuItem({ Text("Agregar a una lista") }, { menu = false; onAdd(s) })
                if (onRemove != null) DropdownMenuItem({ Text("Quitar de esta lista") }, { menu = false; onRemove(s) })
                if (saved?.state == Estado.LISTA) DropdownMenuItem({ Text("Eliminar del teléfono") }, { menu = false; confirm = true })
                if (s.license.isNotEmpty()) DropdownMenuItem({ Text("Ver licencia (${Archive.licenseName(s.license)})") }, { menu = false; c.open(s.license) })
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("¿Eliminar del teléfono?") },
        text = { Text(if (s.local) "Se borrará la copia de la app. Tu archivo original no se toca." else "“${s.title}” dejará de sonar sin internet. Puedes volver a descargarla.") },
        confirmButton = { TextButton({ confirm = false; vm.remove(s) }) { Text("Eliminar") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } },
    )
}

private fun android.content.Context.open(url: String) {
    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) { }
}

@Composable
private fun DownloadButton(vm: Vm, s: Song, saved: Song?, onDelete: () -> Unit) {
    val progress by Downloads.progress.collectAsStateWithLifecycle()
    when (saved?.state ?: Estado.NADA) {
        Estado.EN_COLA, Estado.BAJANDO -> IconButton({ vm.remove(s) }) {
            val p = progress[s.id] ?: -1f
            if (p < 0) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            else {
                val shown by animateFloatAsState(p, label = "avance")
                CircularProgressIndicator({ shown }, Modifier.size(28.dp), strokeWidth = 3.dp, trackColor = Panel)
            }
            Icon(Icons.Filled.Close, "Cancelar descarga", Modifier.size(14.dp))
        }
        Estado.LISTA -> IconButton(onDelete) { Icon(Icons.Filled.CheckCircle, "Descargada. Tocar para eliminar", tint = Morado) }
        Estado.ERROR -> IconButton({ vm.download(s) }) { Icon(Icons.Filled.Refresh, "Falló. Reintentar descarga", tint = MaterialTheme.colorScheme.error) }
        else -> IconButton({ vm.download(s) }) { Icon(Icons.Filled.Download, "Descargar", tint = Color.White) }
    }
}

private fun LazyListScope.results(vm: Vm, r: Results, empty: String, onAdd: (Song) -> Unit, retry: () -> Unit) {
    items(r.songs, key = { it.id }) { Row(vm, it, r.songs, onAdd) }
    if (r.loading) item(key = "cargando") {
        Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else if (r.error) item(key = "error") {
        Notice(Icons.Filled.WifiOff, "No hay conexión con el catálogo", "Tus descargas siguen disponibles sin internet.") { Button(retry) { Text("Reintentar") } }
    } else if (r.asked && r.songs.isEmpty()) item(key = "vacio") {
        Notice(Icons.Filled.SearchOff, "Sin resultados", empty)
    }
}

@Composable
private fun Notice(icon: ImageVector, title: String, text: String, action: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(32.dp, 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(48.dp), tint = Morado)
        Text(title, fontWeight = FontWeight.Bold, fontSize = 19.sp, textAlign = TextAlign.Center)
        Text(text, color = Suave, textAlign = TextAlign.Center)
        action()
    }
}

private val generos = listOf("Rock" to "rock", "Electrónica" to "electronic", "Jazz" to "jazz", "Hip hop" to "\"hip hop\"", "Ambiental" to "ambient", "Acústica" to "acoustic", "Clásica" to "classical", "Latina" to "latin")

@Composable
private fun Home(vm: Vm, onAdd: (Song) -> Unit) = LazyColumn(Modifier.fillMaxSize()) {
    item {
        Title("Para escuchar hoy")
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(vm.genre == null, { vm.loadHome(null) }, { Text("Recomendadas") })
            generos.forEach { (n, q) -> FilterChip(vm.genre == q, { vm.loadHome(q) }, { Text(n) }) }
        }
        Spacer(Modifier.height(8.dp))
    }
    results(vm, vm.home, "Prueba con otro género.", onAdd) { vm.loadHome(vm.genre) }
}

@Composable
private fun Search(vm: Vm, onAdd: (Song) -> Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val go = { focus.clearFocus(); keyboard?.hide(); vm.search() }
    LazyColumn(Modifier.fillMaxSize().imePadding()) {
        item {
            Title("Buscar")
            OutlinedTextField(
                vm.query, { vm.query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("buscador"),
                placeholder = { Text("Canción, artista o álbum") }, singleLine = true, shape = RoundedCornerShape(14.dp),
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (vm.query.isNotEmpty()) IconButton({ vm.query = "" }) { Icon(Icons.Filled.Close, "Borrar") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go() }),
            )
            Spacer(Modifier.height(8.dp))
        }
        if (!vm.found.asked) item {
            Notice(Icons.Filled.LibraryMusic, "Música libre para descargar", "Aquí encuentras canciones que sus autores comparten con licencia Creative Commons o de dominio público. La música comercial no aparece.")
        }
        results(vm, vm.found, "Este catálogo solo tiene música libre. Prueba con otra palabra, por ejemplo “guitarra”.", onAdd, vm::search)
    }
}

@Composable
private fun PlayButtons(vm: Vm, list: List<Song>) = Row(Modifier.padding(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Button({ vm.play(list, list.first()) }) { Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Reproducir") }
    OutlinedButton({ vm.shuffleAll(list) }) { Icon(Icons.Filled.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Al azar") }
}

@Composable
private fun DownloadsScreen(vm: Vm, onAdd: (Song) -> Unit) {
    val all by vm.downloads.collectAsStateWithLifecycle()
    val ready = all.filter { it.state == Estado.LISTA }
    val pending = all.filter { it.state != Estado.LISTA }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Title("Descargas")
            if (all.isNotEmpty()) Text(
                "${ready.size} ${if (ready.size == 1) "canción" else "canciones"}  ·  ${megas(ready.sumOf { it.size })} usados",
                color = Suave, modifier = Modifier.padding(horizontal = 16.dp),
            )
            if (ready.isNotEmpty()) PlayButtons(vm, ready)
        }
        if (all.isEmpty()) item { Notice(Icons.Filled.Download, "Aún no hay descargas", "Toca la flecha junto a una canción y podrás escucharla sin internet.") }
        items(pending, key = { it.id }) { Row(vm, it, listOf(it), onAdd) }
        items(ready, key = { it.id }) { Row(vm, it, ready, onAdd) }
    }
}

@Composable
private fun Library(vm: Vm, list: Long?, onOpen: (Long?) -> Unit, onAdd: (Song) -> Unit) {
    val lists by vm.playlists.collectAsStateWithLifecycle()
    val info = lists.find { it.id == list }
    if (list != null && info != null) {
        val songs by remember(list) { vm.songsOf(list) }.collectAsStateWithLifecycle(emptyList())
        var confirm by remember { mutableStateOf(false) }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(Modifier.padding(4.dp, 12.dp, 4.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ onOpen(null) }) { Icon(Icons.Filled.ChevronLeft, "Volver") }
                    Text(info.name, Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton({ confirm = true }) { Icon(Icons.Filled.Delete, "Eliminar lista", tint = Suave) }
                }
                if (songs.isNotEmpty()) PlayButtons(vm, songs)
                else Notice(Icons.AutoMirrored.Filled.QueueMusic, "Lista vacía", "Agrega canciones desde el menú de tres puntos.")
            }
            items(songs, key = { it.id }) { Row(vm, it, songs, onAdd) { s -> vm.removeFrom(list, s) } }
        }
        if (confirm) AlertDialog({ confirm = false }, title = { Text("¿Eliminar “${info.name}”?") }, text = { Text("Las canciones descargadas no se borran.") },
            confirmButton = { TextButton({ confirm = false; onOpen(null); vm.deletePlaylist(list) }) { Text("Eliminar") } },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } })
        return
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.import(it) }
    var create by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Title("Biblioteca")
            Item(Icons.Filled.Add, "Nueva lista", "Ordena tu música a tu manera") { create = true }
            Item(Icons.Filled.FolderOpen, "Agregar audios del teléfono", "Se copian a la app para oírlos sin internet") { pick.launch(arrayOf("audio/*")) }
            Text("Tus listas", Modifier.padding(16.dp, 18.dp, 16.dp, 6.dp), fontWeight = FontWeight.Bold, fontSize = 19.sp)
            if (lists.isEmpty()) Text("Todavía no tienes listas.", Modifier.padding(horizontal = 16.dp), color = Suave)
        }
        items(lists, key = { it.id }) { Item(Icons.AutoMirrored.Filled.QueueMusic, it.name, if (it.total == 1) "1 canción" else "${it.total} canciones") { onOpen(it.id) } }
    }
    if (create) NameDialog({ create = false }) { vm.createPlaylist(it, null) }
}

@Composable
private fun Item(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(Panel), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Morado) }
    Column(Modifier.padding(start = 12.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = Suave, fontSize = 14.sp)
    }
}

@Composable
private fun NameDialog(close: () -> Unit, ok: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(close, title = { Text("Nueva lista") }, text = { OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text("Nombre") }) },
        confirmButton = { TextButton({ ok(name); close() }, enabled = name.isNotBlank()) { Text("Crear") } }, dismissButton = { TextButton(close) { Text("Cancelar") } })
}

@Composable
private fun AddDialog(vm: Vm, s: Song, close: () -> Unit) {
    val lists by vm.playlists.collectAsStateWithLifecycle()
    var create by remember { mutableStateOf(false) }
    if (create) NameDialog(close) { vm.createPlaylist(it, s) }
    else AlertDialog(close, title = { Text("Agregar a una lista") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Item(Icons.Filled.Add, "Nueva lista", "") { create = true }
            lists.forEach { l -> Item(Icons.AutoMirrored.Filled.QueueMusic, l.name, if (l.total == 1) "1 canción" else "${l.total} canciones") { vm.addTo(l.id, s); close() } }
        }
    }, confirmButton = { TextButton(close) { Text("Cerrar") } })
}

@Composable
private fun Mini(vm: Vm, onOpen: () -> Unit) {
    val n = vm.now
    val s = n.song ?: return
    Column(Modifier.padding(horizontal = 8.dp).clip(RoundedCornerShape(12.dp)).background(Panel).clickable(onClick = onOpen).testTag("mini")) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(s, 44.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Suave, fontSize = 13.sp)
            }
            IconButton(vm::toggle) { Icon(if (n.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (n.playing) "Pausar" else "Reproducir") }
            IconButton(vm::next) { Icon(Icons.Filled.SkipNext, "Siguiente") }
        }
        LinearProgressIndicator({ if (n.duration > 0) (n.position.toFloat() / n.duration).coerceIn(0f, 1f) else 0f }, Modifier.fillMaxWidth().height(2.dp), trackColor = Color.Transparent)
    }
}

@Composable
private fun Full(vm: Vm, close: () -> Unit, onAdd: (Song) -> Unit) {
    val n = vm.now
    val s = n.song ?: return
    val states by vm.states.collectAsStateWithLifecycle()
    var drag by remember { mutableStateOf<Float?>(null) }
    val total = if (n.duration > 0) n.duration else s.durationMs
    val scale by animateFloatAsState(if (n.playing) 1f else .9f, label = "portada")
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B1B66), Azul, Negro))).clickable(enabled = false) {}.systemBarsPadding()) {
        val art = minOf(maxWidth - 64.dp, maxHeight * .42f, 380.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(close) { Icon(Icons.Filled.KeyboardArrowDown, "Cerrar reproductor", Modifier.size(32.dp)) }
                Text(if (states[s.id]?.state == Estado.LISTA) "Sonando desde tu teléfono" else "Sonando en línea", Modifier.weight(1f), textAlign = TextAlign.Center, color = Suave, fontSize = 14.sp)
                IconButton({ onAdd(s) }) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Agregar a una lista") }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) { Cover(s, art, 18.dp) }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(s.artist, color = Suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!s.local) DownloadButton(vm, s, states[s.id]) { vm.remove(s) }
            }
            Slider(
                drag ?: if (total > 0) (n.position.toFloat() / total).coerceIn(0f, 1f) else 0f, { drag = it },
                Modifier.fillMaxWidth(), onValueChangeFinished = { drag?.let { vm.seek((it * total).toLong()) }; drag = null }, enabled = total > 0,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(time(drag?.let { (it * total).toLong() } ?: n.position), color = Suave, fontSize = 13.sp)
                Text(time(total), color = Suave, fontSize = 13.sp)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(vm::toggleShuffle) { Icon(Icons.Filled.Shuffle, if (n.shuffle) "Quitar orden al azar" else "Orden al azar", tint = if (n.shuffle) Morado else Suave) }
                IconButton(vm::previous, Modifier.size(56.dp)) { Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(40.dp)) }
                Box(Modifier.size(72.dp).clip(CircleShape).background(Morado).clickable(onClick = vm::toggle), contentAlignment = Alignment.Center) {
                    if (n.loading && n.playing) CircularProgressIndicator(Modifier.size(34.dp), color = Color.White)
                    else Icon(if (n.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (n.playing) "Pausar" else "Reproducir", Modifier.size(40.dp), tint = Color.White)
                }
                IconButton(vm::next, Modifier.size(56.dp)) { Icon(Icons.Filled.SkipNext, "Siguiente", Modifier.size(40.dp)) }
                IconButton(vm::cycleRepeat) {
                    Icon(
                        if (n.repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        when (n.repeat) { Player.REPEAT_MODE_ONE -> "Repitiendo la canción"; Player.REPEAT_MODE_ALL -> "Repitiendo la lista"; else -> "Repetir" },
                        tint = if (n.repeat == Player.REPEAT_MODE_OFF) Suave else Morado,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, "Volumen", tint = Suave)
                Slider(vm.volume, vm::changeVolume, Modifier.weight(1f).padding(start = 12.dp))
            }
            if (s.license.isNotEmpty()) Text("${s.album}  ·  ${Archive.licenseName(s.license)}  ·  Internet Archive", color = Suave, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 16.dp))
        }
    }
}
