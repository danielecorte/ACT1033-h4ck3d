package it.ledpanel;

import java.util.Arrays;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Fa andare un gioco: tempo, tasti, suoni e invio ai pannelli. */
final class Partita {
    interface Ascolto {
        void fotogramma(Grafica.Animazione a, String stato);
        /** Il punteggio finale, appena si perde. */
        void punteggio(int punti);
        /** errore = null se la partita è finita da sé. */
        void finita(int punti, String errore);
    }

    private static final int PASSO = 50;

    private final Gioco gioco;
    private final Muro muro;
    private final int su;
    private final boolean suiPannelli;
    private final Suoni suoni;
    private final Ascolto ascolto;
    private final Queue<Integer> premuti = new ConcurrentLinkedQueue<>();
    private volatile int tenuti;
    private volatile boolean attiva = true;
    private volatile boolean inInvio;
    private volatile String errore;
    /** Durata media di un invio, in millisecondi. */
    private volatile int ritardo;
    private byte[] inviato = {};

    Partita(int quale, Muro muro, int su, boolean suiPannelli, Suoni suoni, Ascolto ascolto) {
        int[] m = muro.misura(su);
        gioco = Gioco.crea(quale, m[0], m[1], new Random());
        this.muro = muro;
        this.su = su;
        this.suiPannelli = suiPannelli;
        this.suoni = suoni;
        this.ascolto = ascolto;
    }

    void avvia() {
        new Thread(this::gira, "partita").start();
    }

    void ferma() {
        attiva = false;
    }

    void tasto(int tasto, boolean giu) {
        if (giu) {
            tenuti |= tasto;
            premuti.add(tasto);
        } else {
            tenuti &= ~tasto;
        }
    }

    static Grafica.Animazione immagine(Gioco g) {
        Grafica.Animazione a = Grafica.Animazione.vuota(g.larg, g.alt);
        a.tavolozza = Gioco.TAVOLOZZA;
        a.fotogrammi.set(0, g.schermo.clone());
        return a;
    }

    private void gira() {
        long prossimo = System.nanoTime();
        try {
            while (attiva && !gioco.finito && errore == null) {
                int colpi = 0;  // un tocco più breve di un passo conta lo stesso
                for (Integer t; (t = premuti.poll()) != null; ) {
                    gioco.premi(t);
                    colpi |= t;
                }
                gioco.ritardo = Math.min(400, ritardo);
                gioco.passo(PASSO, tenuti | colpi);
                gioco.disegna();
                for (int s : gioco.prendiSuoni()) suoni.suona(s);
                Grafica.Animazione a = immagine(gioco);
                ascolto.fotogramma(a, stato());
                if (suiPannelli && !inInvio && !Arrays.equals(inviato, a.fotogrammi.get(0))) {
                    inviato = a.fotogrammi.get(0);
                    invia(a);
                }
                prossimo = Math.max(prossimo + PASSO * 1_000_000L, System.nanoTime());
                Thread.sleep((prossimo - System.nanoTime()) / 1_000_000 + 1);
            }
            if (!attiva) return;
            if (errore == null) {
                ascolto.punteggio(gioco.punti);
                Thread.sleep(900);  // il tempo di vedere com'è finita
                if (!attiva) return;
                Grafica.Animazione a = Passo.piuGrande("PUNTI " + gioco.punti, 0xFFB400, gioco.larg, gioco.alt);
                ascolto.fotogramma(a, stato());
                if (suiPannelli) invia(a);
                if (gioco.saluto() != null) {
                    Thread.sleep(2000);
                    saluta();
                    if (!attiva) return;
                    ascolto.fotogramma(a, stato());
                    if (suiPannelli) invia(a);
                }
            }
            ascolto.finita(gioco.punti, errore);
        } catch (InterruptedException e) {
            // nessuno interrompe questo thread
        } finally {
            attiva = false;
        }
    }

    /** Fa scorrere una volta il saluto del gioco; un tasto qualsiasi lo salta. */
    private void saluta() throws InterruptedException {
        Grafica.Scritta s = new Grafica.Scritta();
        s.testo = gioco.saluto();
        s.colore = 0xFFB400;
        Grafica.Animazione tutta = Grafica.crea(s, gioco.larg, gioco.alt);
        int salto = Math.max(2, gioco.alt / 12);
        premuti.clear();
        for (int i = 0; i < tutta.fotogrammi.size() && attiva && errore == null && premuti.isEmpty(); i += salto) {
            Grafica.Animazione a = Grafica.Animazione.vuota(gioco.larg, gioco.alt);
            a.tavolozza = tutta.tavolozza;
            a.fotogrammi.set(0, tutta.fotogrammi.get(i));
            ascolto.fotogramma(a, gioco.saluto());
            if (suiPannelli && !inInvio) invia(a);
            Thread.sleep(PASSO);
        }
    }

    private String stato() {
        String s = "Punti " + gioco.punti + "   Livello " + gioco.livello;
        if (!(gioco instanceof Snake || gioco instanceof Corsa)) s += "   Vite " + gioco.vite;
        if (gioco instanceof Bulloni) s += "   Scariche " + ((Bulloni) gioco).cariche;
        return ritardo > 0 ? s + "   (" + ritardo + " ms)" : s;
    }

    /** Un invio alla volta: chi arriva mentre il pannello è occupato viene saltato. */
    private void invia(Grafica.Animazione a) {
        inInvio = true;
        Pannello.CODA.execute(() -> {
            try {
                long inizio = System.nanoTime();
                muro.inviaImmagine(a, su, (n, tot) -> {});
                int ms = (int) ((System.nanoTime() - inizio) / 1_000_000);
                ritardo = ritardo == 0 ? ms : (ritardo * 4 + ms) / 5;
            } catch (Exception e) {
                errore = e.getMessage() == null ? e.toString() : e.getMessage();
            } finally {
                inInvio = false;
            }
        });
    }
}
