package it.ledpanel;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Trasforma la scritta in fotogrammi. */
final class Grafica {
    static final String[] EFFETTI =
        {"Fissa", "Scorre a sinistra", "Scorre a destra", "Lampeggia"};
    static final int FISSA = 0, SINISTRA = 1, DESTRA = 2, LAMPEGGIA = 3;
    private static final int MAX_FOTOGRAMMI = 400;
    private static final int TINTE = 15;
    private static final int SPAZIO_ICONA = 3;

    /** Tutto ciò che serve a disegnare una scritta. */
    static final class Scritta {
        String testo = "";
        Typeface carattere = Typeface.DEFAULT_BOLD;
        boolean stretto;
        int colore = 0xFF0000;
        int sfondo = 0;
        int effetto = SINISTRA;
        int velocita = 50;
        boolean arcobaleno;
        /** Disegnino in testa alla scritta, o null. */
        Animazione icona;
        /** Ripete il disegnino anche in coda. */
        boolean iconaDoppia;
    }

    static final class Animazione {
        final List<byte[]> fotogrammi = new ArrayList<>();
        int[] tavolozza;
        int larg, alt, ms;
        boolean tagliata;

        /** Legge un file .led creato da disegni.py. */
        static Animazione leggi(InputStream flusso) throws IOException {
            try (DataInputStream in = new DataInputStream(flusso)) {
                Animazione a = new Animazione();
                a.larg = in.readUnsignedByte();
                a.alt = in.readUnsignedByte();
                a.ms = in.readUnsignedByte() * 10;
                a.tavolozza = new int[in.readUnsignedByte()];
                int quanti = in.readUnsignedByte();
                for (int i = 0; i < a.tavolozza.length; i++) {
                    a.tavolozza[i] = in.readUnsignedByte() << 16 | in.readUnsignedByte() << 8
                        | in.readUnsignedByte();
                }
                for (int i = 0; i < quanti; i++) {
                    byte[] f = new byte[a.larg * a.alt];
                    in.readFully(f);
                    a.fotogrammi.add(f);
                }
                return a;
            }
        }

        /** Un solo fotogramma nero. */
        static Animazione vuota(int larg, int alt) {
            Animazione a = new Animazione();
            a.larg = larg;
            a.alt = alt;
            a.tavolozza = new int[] {0};
            a.fotogrammi.add(new byte[larg * alt]);
            return a;
        }

        /** Copia sul primo fotogramma quello di un'immagine con la stessa tavolozza. */
        void sovrapponi(Animazione altra, int x0, int y0) {
            tavolozza = altra.tavolozza;
            for (int y = 0; y < altra.alt; y++) {
                System.arraycopy(altra.fotogrammi.get(0), y * altra.larg,
                    fotogrammi.get(0), (y0 + y) * larg + x0, altra.larg);
            }
        }

        /** La parte che tocca a un pannello; ciò che esce dai bordi resta sfondo. */
        Animazione ritaglia(int x0, int y0, int nuovaLarg, int nuovaAlt) {
            if (x0 == 0 && y0 == 0 && nuovaLarg == larg && nuovaAlt == alt) return this;
            Animazione a = new Animazione();
            a.larg = nuovaLarg;
            a.alt = nuovaAlt;
            a.ms = ms;
            a.tavolozza = tavolozza;
            int n = Math.min(nuovaLarg, larg - x0);
            for (byte[] f : fotogrammi) {
                byte[] g = new byte[nuovaLarg * nuovaAlt];
                for (int y = 0; y < Math.min(nuovaAlt, alt - y0); y++) {
                    System.arraycopy(f, (y0 + y) * larg + x0, g, y * nuovaLarg, n);
                }
                a.fotogrammi.add(g);
            }
            return a;
        }

        /** Ripetuta su ogni pannello, così la giunzione non taglia mai il disegno. */
        Animazione ripeti(int nuovaLarg, int nuovaAlt) {
            if (nuovaLarg == larg && nuovaAlt == alt) return this;
            Animazione a = new Animazione();
            a.larg = nuovaLarg;
            a.alt = nuovaAlt;
            a.ms = ms;
            a.tavolozza = tavolozza;
            for (byte[] f : fotogrammi) {
                byte[] g = new byte[nuovaLarg * nuovaAlt];
                for (int i = 0; i < g.length; i++) {
                    g[i] = f[i / nuovaLarg % alt * larg + i % nuovaLarg % larg];
                }
                a.fotogrammi.add(g);
            }
            return a;
        }

        /** Ingrandita di un fattore intero e centrata su un pannello di altra misura. */
        Animazione adatta(int nuovaLarg, int nuovaAlt) {
            if (nuovaLarg == larg && nuovaAlt == alt) return this;
            int scala = Math.max(1, Math.min(nuovaLarg / larg, nuovaAlt / alt));
            Animazione a = new Animazione();
            a.larg = nuovaLarg;
            a.alt = nuovaAlt;
            a.ms = ms;
            a.tavolozza = tavolozza;
            for (byte[] f : fotogrammi) {
                aggiungi(a, ingrandito(f, larg, alt, scala, false),
                    (nuovaLarg - larg * scala) / 2, (nuovaAlt - alt * scala) / 2);
            }
            return a;
        }

        byte[] codifica() {
            return Protocollo.codifica(fotogrammi, tavolozza, larg, alt, ms);
        }
    }

    /** Disegno a indici: 0 = trasparente. */
    private static final class Disegno {
        final int larg, alt;
        final byte[] punti;

        Disegno(int larg, int alt) {
            this.larg = larg;
            this.alt = alt;
            punti = new byte[larg * alt];
        }

        void incolla(Disegno d, int x0, int y0) {
            for (int y = Math.max(0, -y0); y < d.alt && y + y0 < alt; y++) {
                for (int x = Math.max(0, -x0); x < d.larg && x + x0 < larg; x++) {
                    byte p = d.punti[y * d.larg + x];
                    if (p != 0) punti[(y + y0) * larg + x + x0] = p;
                }
            }
        }
    }

    private Grafica() {}

    private static Disegno riga(String testo, Scritta s, int alt) {
        Paint p = new Paint();
        p.setAntiAlias(false);
        p.setTypeface(s.carattere);
        p.setColor(Color.WHITE);
        Rect r = new Rect();
        String campione = testo + "A";
        int punti = alt * 2;
        do {
            p.setTextSize(punti);
            p.getTextBounds(campione, 0, campione.length(), r);
        } while (r.height() > alt && --punti > 3);
        int base = (alt - r.height()) / 2 - r.top;
        p.getTextBounds(testo, 0, testo.length(), r);
        int extra = s.stretto ? 1 : 0;  // le lettere strette si toccherebbero
        int larg = Math.max(1, r.width() + extra * (testo.length() - 1));
        Bitmap b = Bitmap.createBitmap(larg, alt, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        if (s.stretto) {
            for (int i = 0, n; i < testo.length(); i += n) {
                n = Character.charCount(testo.codePointAt(i));
                int x = Math.round(p.measureText(testo, 0, i)) + i - r.left;
                c.drawText(testo, i, i + n, x, base, p);
            }
        } else {
            c.drawText(testo, -r.left, base, p);
        }
        int[] argb = new int[larg * alt];
        b.getPixels(argb, 0, larg, 0, 0, larg, alt);
        Disegno d = new Disegno(larg, alt);
        for (int i = 0; i < argb.length; i++) d.punti[i] = (byte) (argb[i] >>> 31);
        return d;
    }

    private static Disegno testo(Scritta s, int alt) {
        String[] righe = s.testo.trim().split("\n");
        int altRiga = alt / righe.length;
        if (altRiga < 5) throw new IllegalArgumentException("Troppe righe per questo pannello");
        List<Disegno> parti = new ArrayList<>();
        int larg = 1;
        for (String r : righe) {
            Disegno d = riga(r, s, righe.length > 1 ? altRiga - 1 : altRiga);
            parti.add(d);
            larg = Math.max(larg, d.larg);
        }
        Disegno tutto = new Disegno(larg, alt);
        int y = (alt - altRiga * righe.length) / 2;
        for (Disegno d : parti) {
            tutto.incolla(d, (larg - d.larg) / 2, y);
            y += altRiga;
        }
        return tutto;
    }

    private static Disegno ingrandito(byte[] punti, int larg, int alt, int scala, boolean specchia) {
        Disegno d = new Disegno(larg * scala, alt * scala);
        for (int y = 0; y < d.alt; y++) {
            for (int x = 0; x < d.larg; x++) {
                int colonna = specchia ? larg - 1 - x / scala : x / scala;
                d.punti[y * d.larg + x] = punti[y / scala * larg + colonna];
            }
        }
        return d;
    }

    /** Mette il disegnino davanti alla scritta, rivolto verso il movimento. */
    private static Disegno conIcona(Disegno testo, Animazione icona, int primoColore, boolean aDestra,
            boolean doppia) {
        int scala = Math.max(1, testo.alt / icona.alt);
        Disegno m = ingrandito(icona.fotogrammi.get(0), icona.larg, icona.alt, scala, aDestra);
        for (int i = 0; i < m.punti.length; i++) {
            if (m.punti[i] != 0) m.punti[i] += (byte) (primoColore - 1);  // 0 resta trasparente
        }
        int salto = m.larg + SPAZIO_ICONA * scala;
        Disegno d = new Disegno(testo.larg + (doppia ? 2 : 1) * salto, testo.alt);
        d.incolla(testo, aDestra && !doppia ? 0 : salto, 0);
        if (doppia || !aDestra) d.incolla(m, 0, testo.alt - m.alt);
        if (doppia || aDestra) d.incolla(m, d.larg - m.larg, testo.alt - m.alt);
        return d;
    }

    static Animazione crea(Scritta s, int larg, int alt) {
        if (s.testo.trim().isEmpty()) throw new IllegalArgumentException("Scrivi prima un testo");
        Disegno d = testo(s, alt);
        List<Integer> colori = new ArrayList<>();
        colori.add(s.sfondo & 0xFFFFFF);
        if (s.arcobaleno) {
            for (int i = 0; i < TINTE; i++) {
                colori.add(Color.HSVToColor(new float[] {i * 360f / TINTE, 1, 1}) & 0xFFFFFF);
            }
            for (int i = 0; i < d.punti.length; i++) {
                if (d.punti[i] != 0) d.punti[i] = (byte) (1 + i % d.larg / 3 % TINTE);
            }
        } else {
            colori.add(s.colore & 0xFFFFFF);
        }
        if (s.icona != null) {
            d = conIcona(d, s.icona, colori.size(), s.effetto == DESTRA, s.iconaDoppia);
            for (int i = 1; i < s.icona.tavolozza.length; i++) colori.add(s.icona.tavolozza[i]);
        }

        Animazione a = new Animazione();
        a.larg = larg;
        a.alt = alt;
        a.tavolozza = new int[colori.size()];
        for (int i = 0; i < a.tavolozza.length; i++) a.tavolozza[i] = colori.get(i);
        if (s.effetto == FISSA || s.effetto == LAMPEGGIA) {
            a.tagliata = d.larg > larg;
            aggiungi(a, d, (larg - d.larg) / 2, 0);
            if (s.effetto == LAMPEGGIA) {
                a.fotogrammi.add(new byte[larg * alt]);
                a.ms = 1100 - s.velocita * 10;
            }
            return a;
        }
        int corsa = larg + d.larg;
        int passo = (corsa + MAX_FOTOGRAMMI - 1) / MAX_FOTOGRAMMI;
        for (int x = larg; x > -d.larg; x -= passo) {
            aggiungi(a, d, s.effetto == SINISTRA ? x : larg - d.larg - x, 0);
        }
        a.ms = Math.max(20, Math.round(passo * 100 / (10 + s.velocita * 0.4f)) * 10);
        return a;
    }

    private static void aggiungi(Animazione a, Disegno d, int x, int y) {
        Disegno f = new Disegno(a.larg, a.alt);
        f.incolla(d, x, y);
        a.fotogrammi.add(f.punti);
    }
}
