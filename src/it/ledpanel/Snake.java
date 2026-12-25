package it.ledpanel;

import java.util.ArrayDeque;
import java.util.Random;

/** Il serpente: caselle di 2x2 LED. */
final class Snake extends Gioco {
    private static final int LATO = 2;
    private final int colonne, righe;
    /** Caselle occupate, dalla testa alla coda. */
    final ArrayDeque<Integer> corpo = new ArrayDeque<>();
    private final ArrayDeque<Integer> svolte = new ArrayDeque<>();
    private int verso = DESTRA, daCrescere, attesa, mangiate;
    int mela;

    Snake(int larg, int alt, Random caso) {
        super(larg, alt, caso);
        colonne = larg / LATO;
        righe = alt / LATO;
        for (int i = 0; i < 3; i++) corpo.addLast(righe / 2 * colonne + colonne / 4 + 2 - i);
        nuovaMela();
    }

    private void nuovaMela() {
        int libere = colonne * righe - corpo.size();
        if (libere == 0) {  // schermo pieno: vittoria
            finito = true;
            suona(LIVELLO);
            return;
        }
        int n = caso.nextInt(libere);
        for (int c = 0; ; c++) {
            if (!corpo.contains(c) && n-- == 0) {
                mela = c;
                return;
            }
        }
    }

    private static boolean orizzontale(int v) {
        return v == SINISTRA || v == DESTRA;
    }

    @Override void premi(int tasto) {
        if (tasto == AZIONE || svolte.size() > 1) return;
        int ultimo = svolte.isEmpty() ? verso : svolte.getLast();
        if (orizzontale(tasto) != orizzontale(ultimo)) svolte.addLast(tasto);
    }

    int vicina(int c, int v) {
        int x = c % colonne, y = c / colonne;
        if (v == SINISTRA) x = (x + colonne - 1) % colonne;
        if (v == DESTRA) x = (x + 1) % colonne;
        if (v == SU) y = (y + righe - 1) % righe;
        if (v == GIU) y = (y + 1) % righe;
        return y * colonne + x;
    }

    @Override void passo(int ms, int tenuti) {
        attesa += ms;
        int durata = Math.max(ritardo, Math.max(80, 190 - mangiate * 3));
        if (finito || attesa < durata) return;
        attesa = 0;
        if (!svolte.isEmpty()) verso = svolte.removeFirst();
        int testa = vicina(corpo.getFirst(), verso);
        if (daCrescere > 0) daCrescere--;
        else corpo.removeLast();
        if (corpo.contains(testa)) {
            corpo.addFirst(testa);
            perdiVita();
            return;
        }
        corpo.addFirst(testa);
        if (testa == mela) {
            mangiate++;
            punti += 10;
            livello = 1 + mangiate / 10;
            daCrescere += 2;
            suona(PRESO);
            nuovaMela();
        }
    }

    private void casella(int c, int colore) {
        quadro(c % colonne * LATO, c / colonne * LATO, LATO, LATO, colore);
    }

    @Override void disegna() {
        pulisci();
        casella(mela, ROSSO);
        int i = 0;
        for (int c : corpo) casella(c, i++ / 2 % 2 == 0 ? VERDE : VERDE_SCURO);
        casella(corpo.getFirst(), finito ? ARANCIO : BIANCO);
    }
}
