package mx.musicoffline.app

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** Busca y descarga una canción real, corta el internet, apaga la pantalla y comprueba que siga sonando. */
@RunWith(AndroidJUnit4::class)
class SinInternetTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val c: Context = inst.targetContext
    private fun shell(cmd: String) = ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(cmd)).bufferedReader().use { it.readText() }
    private fun <T> main(f: () -> T): T { val t = FutureTask(Callable { f() }); inst.runOnMainSync(t); return t.get() }
    private fun log(s: String) = Log.i("PRUEBA", s)

    @After fun restaurar() { shell("svc wifi enable"); shell("svc data enable"); shell("input keyevent KEYCODE_WAKEUP") }

    @Test fun lee_un_album_enorme_sin_agotar_memoria() {
        val l = runBlocking { Archive.search("free music charts archive 2011").last() }
        log("álbum enorme: ${l.size} canciones")
        assertTrue(l.isNotEmpty())
    }

    @Test fun suena_sin_internet_y_con_pantalla_apagada() {
        val dao = Db.get(c).songs()
        val found = runBlocking { Archive.search("guitarra").last() }
        log("resultados de búsqueda: ${found.size}")
        assertTrue("la búsqueda no dio resultados", found.isNotEmpty())
        val song = found.filter { it.durationMs in 60_000..400_000 }.minBy { it.durationMs }
        log("elegida: ${song.title} / ${song.artist} / ${song.durationMs} ms / ${song.license}")

        runBlocking { Downloads.start(c, song) }
        val limit = SystemClock.elapsedRealtime() + 180_000
        while (runBlocking { dao.get(song.id)!!.state } != Estado.LISTA && SystemClock.elapsedRealtime() < limit) SystemClock.sleep(500)
        val saved = runBlocking { dao.get(song.id)!! }
        assertEquals("no se descargó", Estado.LISTA, saved.state)
        assertEquals(saved.size, File(saved.file!!).length())
        log("descargada: ${saved.size} bytes")

        shell("svc wifi disable"); shell("svc data disable")
        SystemClock.sleep(5_000)
        val online = try { Archive.open("https://archive.org/services/img/x").run { connectTimeout = 5000; responseCode }; true } catch (_: Exception) { false }
        assertFalse("el internet sigue activo", online)
        log("internet cortado")

        ActivityScenario.launch(MainActivity::class.java)
        SystemClock.sleep(3_000)
        val future = main { MediaController.Builder(c, SessionToken(c, ComponentName(c, PlaybackService::class.java))).buildAsync() }
        val p = future.get(20, TimeUnit.SECONDS)
        main { p.setMediaItem(saved.toMediaItem()); p.prepare(); p.play() }
        SystemClock.sleep(6_000)
        val a = main { p.currentPosition }
        assertNull(main { p.playerError })
        assertTrue("no avanzó: $a", a > 2_000)
        log("sonando sin internet en $a ms")
        val notes = c.getSystemService(NotificationManager::class.java).activeNotifications.size
        log("notificaciones activas: $notes")
        assertTrue("no hay controles en la notificación", notes > 0)

        shell("input keyevent KEYCODE_HOME"); SystemClock.sleep(2_000)
        shell("input keyevent KEYCODE_SLEEP"); SystemClock.sleep(2_000)
        assertFalse("la pantalla sigue encendida", c.getSystemService(PowerManager::class.java).isInteractive)
        val b = main { p.currentPosition }
        SystemClock.sleep(20_000)
        val d = main { p.currentPosition }
        log("pantalla apagada: de $b a $d ms")
        assertTrue("se detuvo con la pantalla apagada: $b a $d", d - b > 15_000)
        main { p.seekTo(1_000); p.pause() }
        SystemClock.sleep(1_000)
        assertEquals(song.id, LastQueue.load(c)!!.ids[0])
        main { MediaController.releaseFuture(future) }
        log("TODO BIEN")
    }
}
