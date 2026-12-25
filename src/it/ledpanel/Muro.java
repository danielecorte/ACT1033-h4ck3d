package it.ledpanel;

import android.bluetooth.BluetoothDevice;
import android.content.Context;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Uno o più pannelli trattati come uno schermo solo.
 * Dove c'è "su": 0 = tutti insieme, 1, 2, 3… = solo quel pannello.
 */
final class Muro {
    static final String[] DISPOSIZIONI = {"Uno solo", "Affiancati", "Sovrapposti"};
    static final int UNO = 0, AFFIANCATI = 1, SOVRAPPOSTI = 2;
    private static Muro unico;

    static synchronized Muro unico(Context c) {
        if (unico == null) unico = new Muro(c.getApplicationContext());
        return unico;
    }

    private interface Compito {
        void esegui(Pannello p, int posto) throws IOException, InterruptedException;
    }

    private final Context contesto;
    private final ExecutorService paralleli = Executors.newCachedThreadPool();
    private final Map<String, BluetoothDevice> visti = new HashMap<>();
    private volatile List<Pannello> pannelli = List.of();
    private volatile int disposizione;

    private Muro(Context contesto) {
        this.contesto = contesto;
    }

    // --------------------------------------------------------- configurazione

    /** Pannelli nell'ordine da sinistra a destra, o dall'alto in basso. */
    void imposta(List<String> indirizzi, int nuovaDisposizione) {
        List<Pannello> nuovi = new ArrayList<>();
        List<Pannello> tolti = new ArrayList<>(pannelli);
        for (String indirizzo : indirizzi) {
            Pannello p = null;
            for (Pannello q : pannelli) if (q.indirizzo.equals(indirizzo)) p = q;
            nuovi.add(p == null ? new Pannello(contesto, indirizzo) : p);
            tolti.remove(p);
        }
        pannelli = List.copyOf(nuovi);
        disposizione = nuovaDisposizione;
        if (nuovaDisposizione == UNO && nuovi.size() > 1) tolti.addAll(nuovi.subList(1, nuovi.size()));
        Pannello.CODA.execute(() -> {
            for (Pannello p : tolti) p.disconnetti();
        });
    }

    List<String> indirizzi() {
        List<String> r = new ArrayList<>();
        for (Pannello p : pannelli) r.add(p.indirizzo);
        return r;
    }

    int disposizione() {
        return disposizione;
    }

    /** Quelli in uso con la disposizione scelta. */
    private List<Pannello> attivi() {
        List<Pannello> tutti = pannelli;
        return disposizione == UNO && tutti.size() > 1 ? tutti.subList(0, 1) : tutti;
    }

    /** Vero se quel contenuto copre più pannelli. */
    boolean esteso(int su) {
        return scelti(su).size() > 1;
    }

    int quanti() {
        return attivi().size();
    }

    /** I pannelli indicati; se quel numero non c'è più, tutti. */
    private List<Pannello> scelti(int su) {
        List<Pannello> a = attivi();
        return su > 0 && su <= a.size() ? a.subList(su - 1, su) : a;
    }

    // ---------------------------------------------------------------- misure

    int[] misura(int su) {
        int larg = 0, alt = 0;
        for (Pannello p : scelti(su)) {
            larg = disposizione == SOVRAPPOSTI ? Math.max(larg, p.larg) : larg + p.larg;
            alt = disposizione == SOVRAPPOSTI ? alt + p.alt : Math.max(alt, p.alt);
        }
        return larg == 0 ? new int[] {64, 16} : new int[] {larg, alt};
    }

    int[] misuraDiUno(int su) {
        List<Pannello> s = scelti(su);
        return s.isEmpty() ? new int[] {64, 16} : new int[] {s.get(0).larg, s.get(0).alt};
    }

    /** Angolo in alto a sinistra di ogni pannello nello schermo unico. */
    private int[][] angoli(List<Pannello> s) {
        int[][] r = new int[s.size()][];
        int avanti = 0;
        for (int i = 0; i < r.length; i++) {
            boolean sotto = disposizione == SOVRAPPOSTI;
            r[i] = sotto ? new int[] {0, avanti} : new int[] {avanti, 0};
            avanti += sotto ? s.get(i).alt : s.get(i).larg;
        }
        return r;
    }

    /** Il numero di ogni pannello, al suo posto. */
    Grafica.Animazione numeri() {
        List<Pannello> s = attivi();
        int[] m = misura(0);
        Grafica.Animazione a = Grafica.Animazione.vuota(m[0], m[1]);
        int[][] angoli = angoli(s);
        for (int i = 0; i < Math.max(1, s.size()); i++) {
            Grafica.Scritta t = new Grafica.Scritta();
            t.testo = String.valueOf(i + 1);
            t.effetto = Grafica.FISSA;
            int[] uno = misuraDiUno(i + 1);
            a.sovrapponi(Grafica.crea(t, uno[0], uno[1]),
                s.isEmpty() ? 0 : angoli[i][0], s.isEmpty() ? 0 : angoli[i][1]);
        }
        return a;
    }

    // ----------------------------------------------------------- collegamento

    /** Cerca i pannelli accesi; si ferma appena ha visto tutti quelli voluti. */
    List<BluetoothDevice> cerca(Collection<String> voluti) throws IOException, InterruptedException {
        List<BluetoothDevice> trovati = Pannello.cerca(contesto, voluti);
        for (BluetoothDevice d : trovati) visti.put(d.getAddress(), d);
        return trovati;
    }

    boolean collegato() {
        List<Pannello> a = attivi();
        for (Pannello p : a) if (!p.collegato()) return false;
        return !a.isEmpty();
    }

    /** Collega chi manca. La ricerca serve solo la prima volta: a schermo spento non è permessa. */
    void collega() throws IOException, InterruptedException {
        List<String> daCercare = new ArrayList<>();
        for (Pannello p : attivi()) {
            if (!p.collegato() && !visti.containsKey(p.indirizzo)) daCercare.add(p.indirizzo);
        }
        if (!daCercare.isEmpty()) cerca(daCercare);
        List<Pannello> a = attivi();
        for (int i = 0; i < a.size(); i++) {
            Pannello p = a.get(i);
            if (p.collegato()) continue;
            BluetoothDevice d = visti.get(p.indirizzo);
            String quale = a.size() > 1 ? "Pannello " + (i + 1) : "Pannello";
            if (d == null) throw new IOException(quale + " non trovato: è acceso e libero da altre app?");
            try {
                p.connetti(d);
            } catch (IOException e) {
                throw new IOException(quale + ": " + e.getMessage(), e);
            }
        }
    }

    void disconnetti() {
        for (Pannello p : pannelli) p.disconnetti();
    }

    // ----------------------------------------------------------------- invio

    /** Esegue lo stesso compito su ogni pannello nello stesso momento. */
    private void insieme(List<Pannello> s, Partenza via, Compito compito)
            throws IOException, InterruptedException {
        List<Future<Void>> lavori = new ArrayList<>();
        for (int i = 0; i < s.size(); i++) {
            int posto = i;
            Callable<Void> c = () -> {
                try {
                    compito.esegui(s.get(posto), posto);
                    return null;
                } catch (Exception e) {
                    if (via != null) via.annulla();
                    throw e;
                }
            };
            lavori.add(paralleli.submit(c));
        }
        IOException errore = null;
        for (int i = 0; i < lavori.size(); i++) {
            try {
                lavori.get(i).get();
            } catch (ExecutionException e) {
                Throwable causa = e.getCause();
                boolean soloAttesa = causa.getCause() instanceof BrokenBarrierException;
                if (errore == null || errore.getCause() instanceof BrokenBarrierException && !soloAttesa) {
                    String quale = s.size() > 1 ? "Pannello " + (i + 1) + ": " : "";
                    errore = new IOException(quale + causa.getMessage(),
                        soloAttesa ? causa.getCause() : causa);
                }
            }
        }
        if (errore != null) throw errore;
    }

    void comando(byte[] messaggio) throws IOException, InterruptedException {
        insieme(attivi(), null, (p, i) -> p.comando(messaggio));
    }

    void orologio(int su, int stile, boolean ore24, boolean data) throws IOException, InterruptedException {
        insieme(scelti(su), null, (p, i) -> p.orologio(stile, ore24, data));
    }

    /** Divide l'animazione fra i pannelli e la fa partire su tutti nello stesso istante. */
    void inviaImmagine(Grafica.Animazione a, int su, Pannello.Avanzamento avanzamento)
            throws IOException, InterruptedException {
        List<Pannello> s = scelti(su);
        int[][] angoli = angoli(s);
        Partenza via = new Partenza(Math.max(1, s.size()));
        insieme(s, via, (p, i) -> p.inviaImmagine(
            a.ritaglia(angoli[i][0], angoli[i][1], p.larg, p.alt).codifica(),
            i == 0 ? avanzamento : (n, tot) -> {}, via));
    }

    /** Fa ripartire i pannelli insieme; se uno fallisce libera subito gli altri. */
    private static final class Partenza implements Pannello.Ritrovo {
        private final CyclicBarrier barriera;
        private volatile boolean annullata;

        Partenza(int quanti) {
            barriera = new CyclicBarrier(quanti);
        }

        void annulla() {
            annullata = true;
            barriera.reset();
        }

        @Override public void aspetta() throws IOException, InterruptedException {
            try {
                if (annullata) throw new BrokenBarrierException();
                barriera.await(60, TimeUnit.SECONDS);
            } catch (BrokenBarrierException | TimeoutException e) {
                throw new IOException("invio interrotto perché un altro pannello non risponde",
                    new BrokenBarrierException());
            }
        }
    }
}
