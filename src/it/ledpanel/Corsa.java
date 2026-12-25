package it.ledpanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Un muletto corre in magazzino: salta casse e bidoni, si abbassa sotto i ganci della gru. */
final class Corsa extends Gioco {
    private static final String[] ALTO = {".gg..w..", ".g.g.w..", ".g.g.w..", "gggggw..", "gggggwww", ".b..b..."};
    private static final String[] BASSO = {".ggg....", "gggggw..", "gggggwww", ".b..b..."};
    private static final String[] CASSA = {"aaa", "asa", "aaa"};
    private static final String[] PILA = {"aa", "ss", "aa", "aa"};
    private static final String[] BIDONE = {"rr", "ww", "rr"};
    private static final String[] CONO = {".a.", "aaa"};
    private static final String[] GANCIO = {".c.", "ccc", "c.c", "..c"};
    private static final String[][] A_TERRA = {CONO, CASSA, BIDONE, PILA};
    private static final String SITO = "www.needforforks.com";
    /** Il sito in lettere alte 5 LED, per l'insegna sullo sfondo. */
    private static final String[] INSEGNA = {
        "#...#.#...#.#...#...#..#.###.###.##..###.###.##..###.###.##..#.#.###...###.###.#...#",
        "#...#.#...#.#...#...##.#.#...#...#.#.#...#.#.#.#.#...#.#.#.#.#.#.#.....#...#.#.##.##",
        "#.#.#.#.#.#.#.#.#...#.##.##..##..#.#.##..#.#.##..##..#.#.##..##..###...#...#.#.#.#.#",
        "##.##.##.##.##.##...#..#.#...#...#.#.#...#.#.#.#.#...#.#.#.#.#.#...#...#...#.#.#...#",
        "#...#.#...#.#...#.#.#..#.###.###.##..#...###.#.#.#...###.#.#.#.#.###.#.###.###.#...#"};
    /** Il salto: altezza massima e durata. */
    private static final double ALTEZZA = 7, DURATA = 0.75;
    private static final double GRAVITA = 8 * ALTEZZA / (DURATA * DURATA);
    static final int X = 2;

    static final class Ostacolo {
        String[] forma;
        double x;
        boolean appeso;
    }

    /** Su schermi alti tutto raddoppia. */
    private final int scala;
    private final int l, a;
    final List<Ostacolo> ostacoli = new ArrayList<>();
    double velocita = 20;
    private double strada, quota, salita, prossimo, insegna;
    private boolean basso;
    private int richiesta;

    Corsa(int larg, int alt, Random caso) {
        super(larg, alt, caso);
        scala = alt >= 32 && larg >= 64 ? 2 : 1;
        l = larg / scala;
        a = alt / scala;
        prossimo = 25;
        insegna = l / 2.0;
    }

    @Override void premi(int tasto) {
        if (tasto == SU || tasto == AZIONE) richiesta = 150;  // vale anche appena prima di atterrare
    }

    @Override void passo(int ms, int tenuti) {
        if (finito) return;
        double t = ms / 1000.0;
        if (richiesta > 0 && quota == 0) {
            richiesta = 0;
            salita = GRAVITA * DURATA / 2;
            suona(SALTO);
        }
        richiesta -= ms;
        basso = (tenuti & GIU) != 0;
        if (salita != 0 || quota > 0) {
            double g = basso ? GRAVITA * 3 : GRAVITA;  // giù in volo: atterra prima
            quota += salita * t - g * t * t / 2;
            salita -= g * t;
            if (quota <= 0) quota = salita = 0;
        }
        velocita = Math.min(42, velocita + t * 0.3);
        strada += velocita * t;
        insegna -= velocita * t * 0.6;  // è lontana: scorre più piano
        punti = (int) (strada / 3);
        if (punti / 100 + 1 > livello) {
            livello++;
            if (insegna < -INSEGNA[0].length()) insegna = l;  // ripassa a ogni livello
            suona(LIVELLO);
        }
        for (Ostacolo o : ostacoli) o.x -= velocita * t;
        ostacoli.removeIf(o -> o.x < -4);
        prossimo -= velocita * t;
        if (prossimo <= 0) nuovoOstacolo();
        for (Ostacolo o : ostacoli) if (tocca(o)) perdiVita();
    }

    private void nuovoOstacolo() {
        Ostacolo o = new Ostacolo();
        o.appeso = punti >= 60 && caso.nextInt(4) == 0;
        o.forma = o.appeso ? GANCIO : A_TERRA[caso.nextInt(punti < 40 ? 2 : A_TERRA.length)];
        o.x = l;
        ostacoli.add(o);
        prossimo = velocita * (1.25 + caso.nextDouble() * 1.1);  // sempre il tempo di atterrare e reagire
    }

    @Override String saluto() {
        return SITO;
    }

    private String[] muletto() {
        return basso ? BASSO : ALTO;
    }

    private int yMuletto() {
        return a - 1 - muletto().length - (int) Math.round(quota);
    }

    private int yOstacolo(Ostacolo o) {
        return o.appeso ? a - 5 - o.forma.length : a - 1 - o.forma.length;
    }

    /** Si toccano solo i LED davvero accesi. */
    private boolean tocca(Ostacolo o) {
        String[] m = muletto();
        int dx = (int) Math.round(o.x) - X, dy = yOstacolo(o) - yMuletto();
        for (int j = 0; j < o.forma.length; j++) {
            for (int i = 0; i < o.forma[j].length(); i++) {
                int x = i + dx, y = j + dy;
                if (o.forma[j].charAt(i) != '.' && x >= 0 && y >= 0 && y < m.length
                    && x < m[y].length() && m[y].charAt(x) != '.') return true;
            }
        }
        return false;
    }

    private void figura(String[] f, int x, int y) {
        for (int j = 0; j < f.length; j++) {
            for (int i = 0; i < f[j].length(); i++) {
                int colore = ".wrabgsc".indexOf(f[j].charAt(i));
                if (colore <= 0) continue;
                quadro((x + i) * scala, (y + j) * scala, scala, scala,
                    new int[] {NERO, BIANCO, ROSSO, ARANCIO, SPENTO, finito ? ROSSO : AMBRA, MURO, AZZURRO}[colore]);
            }
        }
    }

    @Override void disegna() {
        pulisci();
        int giri = (int) strada;
        for (int x = 0; x < l; x++) {
            quadro(x * scala, (a - 1) * scala, scala, scala, (x + giri) % 8 < 6 ? VERDE_SCURO : MURO);
        }
        for (int j = 0; j < INSEGNA.length; j++) {
            for (int i = 0; i < INSEGNA[j].length(); i++) {
                if (INSEGNA[j].charAt(i) != '#') continue;
                quadro(((int) Math.floor(insegna) + i) * scala, j * scala, scala, scala, SPENTO);
            }
        }
        for (Ostacolo o : ostacoli) {
            int x = (int) Math.round(o.x), y = yOstacolo(o);
            if (o.appeso) quadro((x + 1) * scala, 0, scala, y * scala, MURO);  // la fune
            figura(o.forma, x, y);
        }
        figura(muletto(), X, yMuletto());
    }
}
