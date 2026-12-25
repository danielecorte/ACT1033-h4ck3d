package it.ledpanel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Un robottino raccoglie bulloni in un labirinto sempre diverso, inseguito dalle scintille. */
final class Bulloni extends Gioco {
    private static final int PASSO = 3, BLOCCO = 3000, RAGGIO = 7;
    private static final int[] VERSI = {SU, GIU, SINISTRA, DESTRA};

    private static final class Scintilla {
        int posto, prima, blocco;
    }

    final int colonne, righe;
    private final int x0, y0;
    /** Per ogni casella, i versi in cui il passaggio è aperto. */
    final int[] aperti;
    final boolean[] bullone;
    private final List<Scintilla> scintille = new ArrayList<>();
    int robot, restano;
    int cariche = 2;
    private int verso, voluto, raccolti, attesaRobot, attesaScintille, pausa, onda, tempo;

    Bulloni(int larg, int alt, Random caso) {
        super(larg, alt, caso);
        vite = 3;
        colonne = (larg - 1) / PASSO;
        righe = (alt - 1) / PASSO;
        x0 = (larg - 1 - colonne * PASSO) / 2;
        y0 = (alt - 1 - righe * PASSO) / 2;
        aperti = new int[colonne * righe];
        bullone = new boolean[aperti.length];
        nuovoLivello();
    }

    /** La casella accanto, o -1 fuori dal labirinto. */
    private int accanto(int c, int v) {
        int x = c % colonne + (v == DESTRA ? 1 : v == SINISTRA ? -1 : 0);
        int y = c / colonne + (v == GIU ? 1 : v == SU ? -1 : 0);
        return x < 0 || y < 0 || x >= colonne || y >= righe ? -1 : y * colonne + x;
    }

    private static int opposto(int v) {
        return v == SU ? GIU : v == GIU ? SU : v == SINISTRA ? DESTRA : SINISTRA;
    }

    private void apri(int c, int v) {
        aperti[c] |= v;
        aperti[accanto(c, v)] |= opposto(v);
    }

    private void scava() {
        Arrays.fill(aperti, 0);
        ArrayDeque<Integer> strada = new ArrayDeque<>(List.of(0));
        while (!strada.isEmpty()) {
            int c = strada.getLast();
            List<Integer> nuovi = new ArrayList<>();
            for (int v : VERSI) if (accanto(c, v) >= 0 && aperti[accanto(c, v)] == 0) nuovi.add(v);
            if (nuovi.isEmpty()) {
                strada.removeLast();
                continue;
            }
            int v = nuovi.get(caso.nextInt(nuovi.size()));
            apri(c, v);
            strada.addLast(accanto(c, v));
        }
        for (int c = 0; c < aperti.length; c++) {  // niente vicoli ciechi: si deve poter scappare
            while (Integer.bitCount(aperti[c]) < 2) {
                int v = VERSI[caso.nextInt(4)];
                if ((aperti[c] & v) == 0 && accanto(c, v) >= 0) apri(c, v);
            }
        }
    }

    /** Passi di strada da una casella a tutte le altre. */
    int[] distanze(int da) {
        int[] d = new int[aperti.length];
        Arrays.fill(d, -1);
        d[da] = 0;
        ArrayDeque<Integer> coda = new ArrayDeque<>(List.of(da));
        while (!coda.isEmpty()) {
            int c = coda.removeFirst();
            for (int v : VERSI) {
                if ((aperti[c] & v) == 0) continue;
                int n = accanto(c, v);
                if (d[n] < 0) {
                    d[n] = d[c] + 1;
                    coda.addLast(n);
                }
            }
        }
        return d;
    }

    private void nuovoLivello() {
        scava();
        robot = righe / 2 * colonne;
        List<Integer> caselle = new ArrayList<>();
        for (int c = 0; c < aperti.length; c++) if (c != robot) caselle.add(c);
        Collections.shuffle(caselle, caso);
        restano = Math.min(caselle.size(), 40 + 20 * livello);
        Arrays.fill(bullone, false);
        for (int c : caselle.subList(0, restano)) bullone[c] = true;
        scintille.clear();
        int quante = Math.min(8, 1 + aperti.length / 50 + (livello + 1) / 2);
        for (int i = 0; i < quante; i++) scintille.add(new Scintilla());
        aiPosti();
    }

    private void aiPosti() {
        robot = righe / 2 * colonne;
        verso = voluto = 0;
        int[] d = distanze(robot);
        int massima = Arrays.stream(d).max().getAsInt();
        for (Scintilla s : scintille) {
            do s.posto = caso.nextInt(aperti.length); while (d[s.posto] < massima / 2);
            s.prima = s.posto;
            s.blocco = 0;
        }
        pausa = 1000;
        onda = 0;
    }

    @Override void premi(int tasto) {
        if (tasto != AZIONE) {
            voluto = tasto;
        } else if (cariche > 0 && pausa <= 0) {
            cariche--;
            onda = 400;
            suona(SCARICA);
            int[] d = distanze(robot);
            for (Scintilla s : scintille) if (d[s.posto] <= RAGGIO) s.blocco = BLOCCO;
        }
    }

    private void muoviRobot() {
        if ((aperti[robot] & voluto) != 0) verso = voluto;
        if ((aperti[robot] & verso) == 0) return;
        robot = accanto(robot, verso);
        if (!bullone[robot]) return;
        bullone[robot] = false;
        restano--;
        punti += 5;
        suona(PRESO);
        if (++raccolti % 25 == 0) cariche = Math.min(3, cariche + 1);
    }

    private void muovi(Scintilla s, int[] d) {
        if (s.blocco > 0) return;
        List<Integer> scelte = new ArrayList<>();
        for (int v : VERSI) {
            if ((aperti[s.posto] & v) != 0 && accanto(s.posto, v) != s.prima) scelte.add(accanto(s.posto, v));
        }
        int meta = scelte.get(caso.nextInt(scelte.size()));
        if (caso.nextInt(100) < Math.min(85, 45 + livello * 8)) {
            for (int c : scelte) if (d[c] < d[meta]) meta = c;
        }
        s.prima = s.posto;
        s.posto = meta;
    }

    private boolean preso() {
        for (Scintilla s : scintille) {
            if (s.posto != robot || s.blocco > 0) continue;
            perdiVita();
            if (!finito) aiPosti();
            return true;
        }
        return false;
    }

    @Override void passo(int ms, int tenuti) {
        tempo += ms;
        if (finito) return;
        if (pausa > 0) {
            pausa -= ms;
            return;
        }
        onda -= ms;
        for (Scintilla s : scintille) s.blocco -= ms;
        attesaRobot += ms;
        attesaScintille += ms;
        int durata = Math.max(ritardo, 160);
        if (attesaRobot >= durata) {
            attesaRobot = 0;
            muoviRobot();
            if (restano == 0) {
                livello++;
                punti += 50;
                suona(LIVELLO);
                nuovoLivello();
                return;
            }
            if (preso()) return;
        }
        if (attesaScintille >= durata * Math.max(115, 160 - livello * 8) / 100) {
            attesaScintille = 0;
            int[] d = distanze(robot);
            for (Scintilla s : scintille) muovi(s, d);
            preso();
        }
    }

    private int px(int c) {
        return x0 + 1 + c % colonne * PASSO;
    }

    private int py(int c) {
        return y0 + 1 + c / colonne * PASSO;
    }

    @Override void disegna() {
        pulisci();
        quadro(x0, y0, colonne * PASSO + 1, 1, MURO);
        quadro(x0, y0, 1, righe * PASSO + 1, MURO);
        for (int c = 0; c < aperti.length; c++) {
            if ((aperti[c] & DESTRA) == 0) quadro(px(c) + 2, py(c) - 1, 1, PASSO + 1, MURO);
            if ((aperti[c] & GIU) == 0) quadro(px(c) - 1, py(c) + 2, PASSO + 1, 1, MURO);
            if (bullone[c]) quadro(px(c), py(c), 1, 1, AMBRA);
        }
        if (onda > 0) {  // la scarica illumina la zona raggiunta
            int[] d = distanze(robot);
            for (int c = 0; c < d.length; c++) if (d[c] <= RAGGIO) quadro(px(c), py(c), 2, 2, SPENTO);
        }
        for (Scintilla s : scintille) {
            quadro(px(s.posto), py(s.posto), 2, 2,
                s.blocco > 0 ? SPENTO : tempo / 150 % 2 == 0 ? VIOLA : ROSSO);
        }
        if (pausa <= 0 || tempo / 150 % 2 == 0) quadro(px(robot), py(robot), 2, 2, finito ? ARANCIO : AZZURRO);
    }
}
