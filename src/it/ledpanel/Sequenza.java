package it.ledpanel;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.os.PowerManager;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** Alterna i contenuti sul pannello, anche con l'app in secondo piano o lo schermo spento. */
public final class Sequenza extends Service {
    private static final String FERMA = "ferma";
    private static final String CANALE = "sequenza";
    /** Dopo un errore si aspetta un po' prima di ritentare. */
    private static final int PAUSA_ERRORE = 15;

    static volatile boolean attiva;
    /** Riceve i messaggi di stato; null se la finestra non c'è. */
    static volatile Consumer<String> ascolto;
    private static volatile List<Passo> passi = List.of();

    private Thread giro;
    private PowerManager.WakeLock sveglia;

    static void avvia(Context c, List<Passo> nuovi) {
        passi = List.copyOf(nuovi);
        c.startForegroundService(new Intent(c, Sequenza.class));
        attiva = true;
    }

    static void ferma(Context c) {
        attiva = false;
        c.stopService(new Intent(c, Sequenza.class));
    }

    private static void avvisa(String messaggio) {
        Consumer<String> a = ascolto;
        if (a != null) a.accept(messaggio);
    }

    @Override public IBinder onBind(Intent i) {
        return null;
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && FERMA.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CANALE, "Sequenza in corso", NotificationManager.IMPORTANCE_LOW));
        PendingIntent apri = PendingIntent.getActivity(this, 0,
            new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
            new Intent(this, Sequenza.class).setAction(FERMA), PendingIntent.FLAG_IMMUTABLE);
        startForeground(1, new Notification.Builder(this, CANALE)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Pannello LED in funzione")
            .setContentText(passi.size() == 1 ? "Orologio su tutti i pannelli" : passi.size() + " contenuti in rotazione")
            .setContentIntent(apri).setOngoing(true)
            .addAction(new Notification.Action.Builder(null, "Ferma", stop).build())
            .build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        if (sveglia == null) {
            sveglia = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ledpanel:sequenza");
            sveglia.acquire();
        }
        if (giro != null) giro.interrupt();
        attiva = true;
        List<Passo> daMostrare = passi;
        giro = new Thread(() -> gira(daMostrare), "sequenza");
        giro.start();
        return START_NOT_STICKY;
    }

    private static boolean mostra(Muro m, Passo passo) throws InterruptedException {
        try {
            Pannello.CODA.submit(() -> {
                if (!attiva) return null;
                if (!m.collegato()) m.collega();
                passo.invia(m, (n, tot) -> {});
                return null;
            }).get();
            avvisa(passo.orologioEsteso(m)
                ? "Orologio aggiornato alle " + java.time.LocalTime.now().withNano(0)
                : "In sequenza: " + passo.nome());
            return true;
        } catch (ExecutionException e) {
            avvisa("Riprovo tra poco: " + e.getCause().getMessage());
            return false;
        }
    }

    private void gira(List<Passo> daMostrare) {
        Muro m = Muro.unico(this);
        try {
            for (int i = 0; ; i = (i + 1) % daMostrare.size()) {
                Passo passo = daMostrare.get(i);
                boolean riuscito = mostra(m, passo);
                // Un contenuto da solo (l'orologio esteso) resta finché non si ferma.
                long fine = daMostrare.size() == 1 ? Long.MAX_VALUE
                    : System.currentTimeMillis() + passo.secondi() * 1000L;
                while (riuscito && passo.orologioEsteso(m)) {
                    long ora = System.currentTimeMillis();
                    long prossimoMinuto = ora - ora % 60_000 + 60_050;
                    if (prossimoMinuto >= fine) break;
                    Thread.sleep(prossimoMinuto - ora);
                    riuscito = mostra(m, passo);
                }
                Thread.sleep(riuscito ? Math.max(0, fine - System.currentTimeMillis())
                    : PAUSA_ERRORE * 1000L);
            }
        } catch (InterruptedException e) {
            // sequenza fermata o sostituita
        }
    }

    @Override public void onDestroy() {
        attiva = false;
        if (giro != null) giro.interrupt();
        if (sveglia != null) sveglia.release();
        avvisa("Sequenza fermata");
        if (!MainActivity.visibile) Pannello.CODA.execute(Muro.unico(this)::disconnetti);
        super.onDestroy();
    }
}
