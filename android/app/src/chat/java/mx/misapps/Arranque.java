package mx.misapps;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Vuelve a escuchar mensajes cuando se reinicia el celular o se actualiza la app. */
public class Arranque extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        try { if (c.getSharedPreferences("chat", Context.MODE_PRIVATE).getBoolean("listo", false)) c.startForegroundService(new Intent(c, Chat.class)); }
        catch (Exception e) { /* Android no lo permitió: arranca al abrir la app */ }
    }
}
