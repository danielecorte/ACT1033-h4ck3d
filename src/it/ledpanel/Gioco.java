package it.ledpanel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Un videogioco per uno schermo di qualsiasi misura. Java puro: si prova anche sul PC. */
abstract class Gioco {
    static final int SU = 1, GIU = 2, SINISTRA = 4, DESTRA = 8, AZIONE = 16;
    /** Suoni che il gioco chiede. */
    static final int PRESO = 0, SPARO = 1, COLPITO = 2, SCARICA = 3, DANNO = 4, LIVELLO = 5, FINE = 6,
        SALTO = 7;
    static final String[] NOMI = {"Snake", "Caccia ai bulloni", "Zanzare!", "Need for Forks: Panel Edition",
        "Spaccacasse"};
    static final String[] AIUTI = {
        "Mangia le mele e non morderti. Dai bordi si rientra dal lato opposto.",
        "Raccogli tutti i bulloni del labirinto e scappa dalle scintille. ● le blocca per un po' "
            + "se sono vicine; una scarica in più ogni 25 bulloni.",
        "◀ ▶ muovono la bomboletta, tieni premuto ● per spruzzare. Attento a chi scende in picchiata.",
        "● o ▲ per saltare casse e bidoni, tieni premuto ▼ per passare sotto i ganci. Si va sempre più veloci.",
        "◀ ▶ muovono la pedana, ● lancia la pallina. I bidoni rossi esplodono; prendi i bonus: "
            + "azzurro allarga la pedana, viola aggiunge una pallina."};

    static final int NERO = 0, BIANCO = 1, ROSSO = 2, VERDE = 3, VERDE_SCURO = 4, AMBRA = 5, MURO = 6,
        AZZURRO = 7, VIOLA = 8, SPENTO = 9, ARANCIO = 10;
    static final int[] TAVOLOZZA = {0, 0xFFFFFF, 0xFF1E1E, 0x32FF32, 0x009614, 0xFFB400, 0x0A3C46,
        0x00DCFF, 0xDC28FF, 0x283CA0, 0xFF6400};

    final int larg, alt;
    final byte[] schermo;
    final Random caso;
    int punti, vite = 1, livello = 1;
    boolean finito;
    /** Ogni quanto lo schermo riesce ad aggiornarsi: i giochi a caselle non vanno più svelti. */
    int ritardo;
    private final List<Integer> suoni = new ArrayList<>();

    Gioco(int larg, int alt, Random caso) {
        this.larg = larg;
        this.alt = alt;
        this.caso = caso;
        schermo = new byte[larg * alt];
    }

    static Gioco crea(int quale, int larg, int alt, Random caso) {
        switch (quale) {
            case 0: return new Snake(larg, alt, caso);
            case 1: return new Bulloni(larg, alt, caso);
            case 2: return new Zanzare(larg, alt, caso);
            case 3: return new Corsa(larg, alt, caso);
            default: return new Casse(larg, alt, caso);
        }
    }

    /** Un tasto appena premuto. */
    abstract void premi(int tasto);

    /** Fa passare il tempo; tenuti = i tasti premuti in questo momento. */
    abstract void passo(int ms, int tenuti);

    abstract void disegna();

    /** Scritta da far scorrere a fine partita, o null. */
    String saluto() {
        return null;
    }

    final void suona(int s) {
        suoni.add(s);
    }

    final List<Integer> prendiSuoni() {
        List<Integer> r = List.copyOf(suoni);
        suoni.clear();
        return r;
    }

    final void perdiVita() {
        vite--;
        finito = vite <= 0;
        suona(finito ? FINE : DANNO);
    }

    final void pulisci() {
        Arrays.fill(schermo, (byte) NERO);
    }

    final void quadro(int x, int y, int l, int a, int colore) {
        for (int j = Math.max(0, y); j < Math.min(alt, y + a); j++) {
            for (int i = Math.max(0, x); i < Math.min(larg, x + l); i++) schermo[j * larg + i] = (byte) colore;
        }
    }
}
