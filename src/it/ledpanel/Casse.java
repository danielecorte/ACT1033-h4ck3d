package it.ledpanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Una pallina rompe le casse del magazzino; la pedana la rimanda su. */
final class Casse extends Gioco {
    private static final int VUOTO = 0, LEGNO = 1, METALLO = 2, AMMACCATO = 3, BIDONE = 4;
    /** Ogni cassa sta in una casella di 4x2, con un LED di spazio attorno. */
    private static final int LC = 4, AC = 2, ALTO = 1;
    private static final int LARGA = 0, DOPPIA = 1;

    static final class Palla {
        double x, y, vx, vy;
    }

    /** Su schermi alti tutto raddoppia. */
    private final int scala;
    private final int l, a, colonne, righe;
    private final int[] casse;
    final List<Palla> palle = new ArrayList<>();
    /** Bonus che cadono: x, y, tipo. */
    private final List<double[]> bonus = new ArrayList<>();
    double pedana;
    private int restano, allargata, attesa, tempo;
    /** La pallina è ferma sulla pedana. */
    private boolean ferma;

    Casse(int larg, int alt, Random caso) {
        super(larg, alt, caso);
        vite = 3;
        scala = alt >= 32 && larg >= 64 ? 2 : 1;
        l = larg / scala;
        a = alt / scala;
        colonne = l / LC;
        righe = Math.max(2, a / 5);
        casse = new int[colonne * righe];
        pedana = l / 2.0;
        nuovoLivello();
    }

    private void nuovoLivello() {
        int quante = Math.min(casse.length, 20 + livello * 6);
        restano = 0;
        while (restano < quante) {
            int c = caso.nextInt(casse.length);
            if (casse[c] != VUOTO) continue;
            int n = caso.nextInt(100);
            casse[c] = n < 10 ? BIDONE : n < 15 + livello * 5 ? METALLO : LEGNO;
            restano++;
        }
        bonus.clear();
        rimetti();
    }

    private void rimetti() {
        palle.clear();
        palle.add(new Palla());
        ferma = true;
        attesa = 0;
        allargata = 0;
    }

    private double velocita() {
        return Math.min(24, 13 + livello * 1.5);
    }

    private double mezza() {
        double m = Math.max(3.5, l / 14.0);
        return allargata > 0 ? m * 1.6 : m;
    }

    @Override void premi(int tasto) {
        if (ferma && (tasto == AZIONE || tasto == SU)) lancia();
    }

    private void lancia() {
        ferma = false;
        Palla p = palle.get(0);
        p.vy = -velocita();
        p.vx = velocita() * (caso.nextBoolean() ? 0.6 : -0.6);
        suona(SPARO);
    }

    @Override void passo(int ms, int tenuti) {
        tempo += ms;
        if (finito) return;
        double t = ms / 1000.0, m = mezza();
        double svelta = Math.max(34, l * 0.6);
        if ((tenuti & SINISTRA) != 0) pedana -= svelta * t;
        if ((tenuti & DESTRA) != 0) pedana += svelta * t;
        pedana = Math.max(m, Math.min(l - m, pedana));
        allargata -= ms;
        if (ferma) {
            palle.get(0).x = pedana;
            palle.get(0).y = a - 1.5;
            attesa += ms;
            if (attesa > 5000) lancia();
            return;
        }
        for (Palla p : List.copyOf(palle)) {
            // Pezzetti più corti di mezzo LED: nessuna cassa viene saltata.
            int pezzi = (int) Math.ceil(Math.max(Math.abs(p.vx), Math.abs(p.vy)) * t / 0.5);
            for (int i = 0; i < pezzi && restano > 0; i++) muovi(p, t / pezzi, m);
        }
        palle.removeIf(p -> p.y > a + 1);
        for (double[] b : bonus) {
            b[1] += 7 * t;
            if (b[1] < a - 1 || b[1] > a || Math.abs(b[0] - pedana) > m + 1) continue;
            b[1] = a + 9;
            punti += 20;
            suona(SCARICA);
            if (b[2] == LARGA) {
                allargata = 12000;
            } else if (!palle.isEmpty() && palle.size() < 4) {
                Palla vecchia = palle.get(0), nuova = new Palla();
                nuova.x = vecchia.x;
                nuova.y = vecchia.y;
                nuova.vx = -vecchia.vx;
                nuova.vy = vecchia.vy;
                palle.add(nuova);
            }
        }
        bonus.removeIf(b -> b[1] > a);
        if (restano == 0) {
            livello++;
            punti += 50;
            suona(LIVELLO);
            nuovoLivello();
        } else if (palle.isEmpty()) {
            perdiVita();
            if (!finito) rimetti();
        }
    }

    private int cassa(double x, double y) {
        int c = (int) Math.floor(x / LC), r = (int) Math.floor((y - ALTO) / AC);
        return c < 0 || r < 0 || c >= colonne || r >= righe || casse[r * colonne + c] == VUOTO
            ? -1 : r * colonne + c;
    }

    private void muovi(Palla p, double t, double m) {
        double x = p.x + p.vx * t;
        if (x < 0 || x >= l) {
            p.vx = -p.vx;
            x = p.x;
        }
        int c = cassa(x, p.y);
        if (c >= 0) {
            p.vx = -p.vx;
            x = p.x;
            colpisci(c);
        }
        double y = p.y + p.vy * t;
        if (y < 0) {
            p.vy = -p.vy;
            y = p.y;
        }
        c = cassa(x, y);
        if (c >= 0) {
            p.vy = -p.vy;
            y = p.y;
            colpisci(c);
        }
        if (p.vy > 0 && p.y < a - 1 && y >= a - 1 && Math.abs(x - pedana) <= m + 0.7) {
            // In salita sempre alla stessa velocità; di lato conta dove tocca la pedana.
            p.vy = -velocita();
            p.vx = (x - pedana) / m * velocita() * Math.max(1.2, l / 60.0) + caso.nextDouble() - 0.5;
            y = a - 1.01;
            suona(SALTO);
        }
        p.x = x;
        p.y = y;
    }

    private void colpisci(int c) {
        if (casse[c] == METALLO) {
            casse[c] = AMMACCATO;
            punti += 5;
            suona(PRESO);
            return;
        }
        suona(casse[c] == BIDONE ? DANNO : COLPITO);
        rompi(c);
    }

    /** I bidoni fanno saltare anche le casse vicine. */
    private void rompi(int c) {
        int tipo = casse[c];
        casse[c] = VUOTO;
        restano--;
        punti += 10;
        int x = c % colonne, y = c / colonne;
        if (tipo == BIDONE) {
            for (int j = Math.max(0, y - 1); j <= Math.min(righe - 1, y + 1); j++) {
                for (int i = Math.max(0, x - 1); i <= Math.min(colonne - 1, x + 1); i++) {
                    if (casse[j * colonne + i] != VUOTO) rompi(j * colonne + i);
                }
            }
        } else if (caso.nextInt(7) == 0) {
            bonus.add(new double[] {x * LC + 1.5, ALTO + y * AC, caso.nextInt(2)});
        }
    }

    private void punto(double x, double y, int l, int colore) {
        quadro((int) Math.floor(x) * scala, (int) Math.floor(y) * scala, l * scala, scala, colore);
    }

    @Override void disegna() {
        pulisci();
        for (int c = 0; c < casse.length; c++) {
            if (casse[c] == VUOTO) continue;
            int x = c % colonne, y = c / colonne;
            punto(x * LC, ALTO + y * AC, LC - 1, casse[c] == BIDONE ? ROSSO : casse[c] == METALLO ? BIANCO
                : casse[c] == AMMACCATO ? SPENTO : (x + y) % 2 == 0 ? AMBRA : ARANCIO);
        }
        for (double[] b : bonus) {
            punto(b[0], b[1], 1, tempo / 150 % 2 == 0 ? BIANCO : b[2] == LARGA ? AZZURRO : VIOLA);
        }
        double m = mezza();
        punto(pedana - m, a - 1, (int) Math.round(m * 2), finito ? ROSSO : allargata > 0 ? AZZURRO : VERDE);
        for (Palla p : palle) punto(p.x, p.y, 1, BIANCO);
    }
}
