package mx.misapps;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

/** Mantiene la conexión con la nube para que los mensajes lleguen al momento, sin servidor de pago. */
public class Chat extends Service {
    private final List<ListenerRegistration> oidos = new ArrayList<>();
    private String escuchando = "";

    private SharedPreferences notas() { return getSharedPreferences("chat", MODE_PRIVATE); }

    @Override public IBinder onBind(Intent i) { return null; }

    private NotificationManager avisos() { return getSystemService(NotificationManager.class); }

    private PendingIntent abrir() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        avisos().createNotificationChannel(new NotificationChannel("fijo", "Conexión", NotificationManager.IMPORTANCE_MIN));
        avisos().createNotificationChannel(new NotificationChannel("mensajes", "Mensajes", NotificationManager.IMPORTANCE_HIGH));
        Notification n = new Notification.Builder(this, "fijo").setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("Mi Familia").setContentText("Lista para recibir mensajes").setContentIntent(abrir()).setOngoing(true).build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING);
            else startForeground(1, n);
        } catch (Exception e) { stopSelf(); return START_NOT_STICKY; }
        try { return empezar(i == null ? null : i.getStringExtra("conf")) ? START_STICKY : termina(); }
        catch (Exception e) { return termina(); }
    }

    private int termina() { calla(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY; }

    private void calla() { for (ListenerRegistration o : oidos) o.remove(); oidos.clear(); escuchando = ""; }

    private boolean empezar(String nuevo) throws Exception {
        JSONObject c = new JSONObject(notas().getString("conf", "{}"));
        String clave = "";
        if (nuevo != null) {
            JSONObject x = new JSONObject(nuevo);
            if (x.length() == 0) { // cerró sesión
                notas().edit().clear().apply();
                if (!FirebaseApp.getApps(this).isEmpty()) FirebaseAuth.getInstance().signOut();
                return false;
            }
            clave = x.optString("clave"); // solo se usa aquí, no se guarda
            x.remove("clave");
            for (Iterator<String> k = x.keys(); k.hasNext(); ) { String s = k.next(); c.put(s, x.get(s)); }
            notas().edit().putString("conf", c.toString()).apply();
        }
        if (c.optString("p").isEmpty()) return false;
        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(this, new FirebaseOptions.Builder().setApiKey(c.getString("k")).setProjectId(c.getString("p"))
                .setApplicationId(c.optString("a").isEmpty() ? "1:1:android:1" : c.getString("a")).build());
            String local = c.optString("local"); // pruebas
            if (!local.isEmpty()) { FirebaseAuth.getInstance().useEmulator(local, 9099); FirebaseFirestore.getInstance().useEmulator(local, 8080); }
        }
        FirebaseAuth a = FirebaseAuth.getInstance();
        String uid = c.optString("uid"), fam = c.optString("fam");
        if (a.getCurrentUser() != null && a.getCurrentUser().getUid().equals(uid)) { oye(uid, fam); return true; }
        if (clave.isEmpty()) { notas().edit().putBoolean("listo", false).apply(); return false; }
        a.signInWithEmailAndPassword(c.getString("correo"), clave).addOnCompleteListener(r -> {
            notas().edit().putBoolean("listo", r.isSuccessful()).apply();
            if (!r.isSuccessful()) { termina(); return; }
            // la familia pudo elegirse mientras entraba
            try { oye(uid, new JSONObject(notas().getString("conf", "{}")).optString("fam")); } catch (Exception e) { termina(); }
        });
        return true;
    }

    private void oye(String uid, String fam) {
        if (fam.isEmpty()) { calla(); return; }
        if (escuchando.equals(uid + fam)) return;
        calla();
        escuchando = uid + fam;
        DocumentReference f = FirebaseFirestore.getInstance().collection("familias").document(fam);
        // Primero espera a que lo acepten; después escucha sus conversaciones
        boolean[] dentro = {false};
        oidos.add(f.collection("miembros").document(uid).addSnapshotListener((d, e) -> {
            if (d == null || dentro[0] || !Boolean.TRUE.equals(d.getBoolean("ok"))) return;
            dentro[0] = true;
            oidos.add(f.collection("chats").document("grupo").addSnapshotListener((g, x) -> { if (g != null && g.exists()) llego(g, uid); }));
            oidos.add(f.collection("chats").whereArrayContains("m", uid).addSnapshotListener((q, x) -> { if (q != null) q.getDocumentChanges().forEach(k -> llego(k.getDocument(), uid)); }));
        }));
    }

    private void llego(DocumentSnapshot d, String uid) {
        Timestamp t = d.getTimestamp("ut");
        if (t == null || d.getMetadata().hasPendingWrites() || uid.equals(d.getString("ud"))) return;
        long ms = t.toDate().getTime();
        Object l = d.get("ls");
        Object v = l instanceof Map ? ((Map<?, ?>) l).get(uid) : null;
        int id = d.getId().hashCode();
        if (v instanceof Timestamp && ((Timestamp) v).compareTo(t) >= 0) { avisos().cancel(id); return; } // ya lo leyó
        if (ms <= notas().getLong("u" + d.getId(), 0)) return;
        notas().edit().putLong("u" + d.getId(), ms).apply();
        if (MainActivity.enPantalla) return;
        boolean g = "grupo".equals(d.getId());
        String quien = d.getString("un"), texto = d.getString("ult");
        avisos().notify(id, new Notification.Builder(this, "mensajes").setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(g ? quien + " (grupo)" : quien).setContentText(texto).setStyle(new Notification.BigTextStyle().bigText(texto))
            .setWhen(ms).setShowWhen(true).setCategory(Notification.CATEGORY_MESSAGE).setContentIntent(abrir()).setAutoCancel(true).build());
    }

    @Override public void onDestroy() { calla(); super.onDestroy(); }
}
