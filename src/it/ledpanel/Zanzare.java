package it.ledpanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Una bomboletta contro sciami di zanzare che ronzano in alto e scendono in picchiata. */
final class Zanzare extends Gioco {
    private static final String[] BOMBOLETTA = {"..#..", ".###.", "#####"};
    private static final String[][] ZANZARA = {{"#.#", ".o."}, {"...", "#o#"}};

    private static final class Zanzara {
        double centro, y, casa, fase, x;
        boolean picchiata;
    }

    /** Su schermi alti tutto raddoppia: si gioca su metà delle righe. */
    private final int scala;
    final int l, a;
    private final List<Zanzara> sciame = new ArrayList<>();
    private final List<double[]> spruzzi = new ArrayList<>();
    /** Punti colpiti da poco: x, y, tempo rimasto. */
    private final List<double[]> lampi = new ArrayList<>();
    double nave;
    private int ricarica, salvo, prossima, pausa, tempo;

    Zanzare(int larg, int alt, Random caso) {
        super(larg, alt, caso);
        vite = 3;
        scala = alt >= 32 && larg >= 64 ? 2 : 1;
        l = larg / scala;
        a = alt / scala;
        nave = l / 2.0;
        nuovoSciame();
    }

    private void nuovoSciame() {
        int quante = Math.min(40, Math.max(3, l / 9) + 2 * livello);
        for (int i = 0; i < quante; i++) {
            Zanzara z = new Zanzara();
            z.centro = (i + 0.5) * l / quante;
            z.casa = 1 + caso.nextInt(Math.max(1, a / 3));
            z.y = z.casa - a / 2.0;  // entra dall'alto
            z.fase = caso.nextDouble() * 6.28;
            sciame.add(z);
        }
        prossima = 1500;
        pausa = 600;
    }

    @Override void premi(int tasto) {}

    @Override void passo(int ms, int tenuti) {
        tempo += ms;
        if (finito) return;
        double t = ms / 1000.0;
        double velocita = Math.max(26, l / 3.0);
        if ((tenuti & SINISTRA) != 0) nave -= velocita * t;
        if ((tenuti & DESTRA) != 0) nave += velocita * t;
        nave = Math.max(2, Math.min(l - 3, nave));
        ricarica -= ms;
        salvo -= ms;
        if ((tenuti & AZIONE) != 0 && ricarica <= 0) {
            ricarica = 300;
            spruzzi.add(new double[] {Math.round(nave), a - 4});
            suona(SPARO);
        }
        for (double[] s : spruzzi) s[1] -= 24 * t;
        spruzzi.removeIf(s -> s[1] < -1);
        for (double[] s : lampi) s[2] -= ms;
        lampi.removeIf(s -> s[2] <= 0);
        if (pausa > 0) pausa -= ms;
        prossima -= ms;
        if (prossima <= 0 && !sciame.isEmpty()) {
            prossima = Math.max(500, 1700 - livello * 150);
            sciame.get(caso.nextInt(sciame.size())).picchiata = true;
        }
        for (Zanzara z : sciame) {
            z.fase += t * 2.2;
            if (z.picchiata) {
                z.y += t * (6 + livello);
                z.centro += Math.signum(nave - z.centro) * t * 5;
                if (z.y > a) {
                    z.y = z.casa - a / 2.0;
                    z.picchiata = false;
                }
            } else if (z.y < z.casa) {
                z.y = Math.min(z.casa, z.y + t * 10);
            }
            z.x = Math.max(1, Math.min(l - 2, z.centro + Math.sin(z.fase) * 4));
        }
        colpisci();
        for (Zanzara z : sciame) {
            if (salvo > 0 || z.y < a - 4 || Math.abs(z.x - nave) > 3) continue;
            lampi.add(new double[] {z.x, z.y, 300});
            sciame.remove(z);
            salvo = 1800;
            perdiVita();
            break;
        }
        if (sciame.isEmpty() && !finito) {
            livello++;
            punti += 50;
            suona(LIVELLO);
            nuovoSciame();
        }
    }

    private void colpisci() {
        spruzzi.removeIf(s -> {
            for (Zanzara z : sciame) {
                if (Math.abs(z.x - s[0]) > 1.6 || s[1] < z.y - 1 || s[1] > z.y + 2) continue;
                sciame.remove(z);
                lampi.add(new double[] {z.x, z.y, 200});
                punti += z.picchiata ? 20 : 10;
                suona(COLPITO);
                return true;
            }
            return false;
        });
    }

    private void punto(int x, int y, int colore) {
        quadro(x * scala, y * scala, scala, scala, colore);
    }

    private void figura(String[] f, int x, int y, int colore, int corpo) {
        for (int j = 0; j < f.length; j++) {
            for (int i = 0; i < f[j].length(); i++) {
                char c = f[j].charAt(i);
                if (c != '.') punto(x + i, y + j, c == 'o' ? corpo : colore);
            }
        }
    }

    /** La zanzara più urgente, per le prove automatiche. */
    double bersaglio() {
        Zanzara m = null;
        for (Zanzara z : sciame) if (m == null || z.y > m.y) m = z;
        return m == null ? nave : m.x;
    }

    @Override void disegna() {
        pulisci();
        for (double[] s : spruzzi) {
            punto((int) s[0], (int) Math.round(s[1]), AZZURRO);
            punto((int) s[0], (int) Math.round(s[1]) + 1, SPENTO);
        }
        for (Zanzara z : sciame) {
            figura(ZANZARA[(tempo / 120 + (int) z.casa) % 2], (int) Math.round(z.x) - 1,
                (int) Math.round(z.y), BIANCO, z.picchiata ? ROSSO : AMBRA);
        }
        for (double[] s : lampi) quadro(((int) s[0] - 1) * scala, (int) s[1] * scala, 3 * scala, 2 * scala, ARANCIO);
        if (finito || salvo <= 0 || tempo / 120 % 2 == 0) {
            figura(BOMBOLETTA, (int) Math.round(nave) - 2, a - 3, finito ? ROSSO : VERDE, VERDE);
        }
    }
}
