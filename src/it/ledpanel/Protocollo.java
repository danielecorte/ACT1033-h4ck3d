package it.ledpanel;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/** Messaggi per il pannello e file PNG/GIF. Java puro: si prova anche sul PC. */
final class Protocollo {
    static final int FINESTRA = 12 * 1024;
    /** Dimensioni per codice modello, a partire da 128. */
    private static final int[][] DIMENSIONI = {
        {64, 64}, {32, 32}, {32, 16}, {64, 16}, {96, 16}, {64, 20}, {128, 32},
        {144, 16}, {192, 16}, {48, 24}, {64, 32}, {96, 32}, {128, 32}, {96, 32},
        {160, 32}, {192, 32}, {256, 32}, {320, 32}, {384, 32}, {448, 32}};

    private Protocollo() {}

    static int[] dimensione(int codice) {
        int i = codice - 128;
        return i >= 0 && i < DIMENSIONI.length ? DIMENSIONI[i] : null;
    }

    static byte[] accensione(boolean acceso) {
        return new byte[] {5, 0, 7, 1, (byte) (acceso ? 1 : 0)};
    }

    static byte[] luminosita(int livello) {
        return new byte[] {5, 0, 4, (byte) 0x80, (byte) Math.max(0, Math.min(100, livello))};
    }

    static byte[] info(int ore, int minuti, int secondi) {
        return new byte[] {8, 0, 1, (byte) 0x80, (byte) ore, (byte) minuti, (byte) secondi, 0};
    }

    /** Orologio interno del pannello. Stile 0-8; giorno della settimana da 1 (lunedì) a 7. */
    static byte[] orologio(int stile, boolean ore24, boolean data,
            int anno, int mese, int giorno, int settimana) {
        return new byte[] {11, 0, 6, 1, (byte) stile, (byte) (ore24 ? 1 : 0), (byte) (data ? 1 : 0),
            (byte) (anno % 100), (byte) mese, (byte) giorno, (byte) settimana};
    }

    static List<byte[]> finestre(byte[] dati) {
        boolean gif = dati[0] == 'G';
        CRC32 crc = new CRC32();
        crc.update(dati);
        List<byte[]> messaggi = new ArrayList<>();
        for (int inizio = 0; inizio < dati.length; inizio += FINESTRA) {
            int n = Math.min(FINESTRA, dati.length - inizio);
            ByteBuffer b = ByteBuffer.allocate(15 + n).order(ByteOrder.LITTLE_ENDIAN);
            b.putShort((short) (15 + n));
            b.put((byte) (gif ? 3 : 2)).put((byte) 0).put((byte) (inizio == 0 ? 0 : 2));
            b.putInt(dati.length).putInt((int) crc.getValue());
            b.put((byte) (gif ? 2 : 0)).put((byte) 0);
            b.put(dati, inizio, n);
            messaggi.add(b.array());
        }
        return messaggi;
    }

    /** Fotogrammi = indici nella tavolozza (0xRRGGBB). Uno solo: PNG, altrimenti GIF. */
    static byte[] codifica(List<byte[]> fotogrammi, int[] tavolozza, int larg, int alt, int ms) {
        return fotogrammi.size() == 1
            ? png(fotogrammi.get(0), tavolozza, larg, alt)
            : gif(fotogrammi, tavolozza, larg, alt, ms);
    }

    // ------------------------------------------------------------------ PNG

    private static byte[] png(byte[] indici, int[] tavolozza, int larg, int alt) {
        byte[] righe = new byte[alt * (1 + larg * 3)];
        int p = 0;
        for (int y = 0; y < alt; y++) {
            righe[p++] = 0;
            for (int x = 0; x < larg; x++) {
                int c = tavolozza[indici[y * larg + x]];
                righe[p++] = (byte) (c >> 16);
                righe[p++] = (byte) (c >> 8);
                righe[p++] = (byte) c;
            }
        }
        Deflater d = new Deflater();
        d.setInput(righe);
        d.finish();
        ByteArrayOutputStream compressi = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        while (!d.finished()) compressi.write(buf, 0, d.deflate(buf));
        d.end();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        scrivi(o, new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10});
        pezzo(o, "IHDR", ByteBuffer.allocate(13).putInt(larg).putInt(alt)
            .put(new byte[] {8, 2, 0, 0, 0}).array());
        pezzo(o, "IDAT", compressi.toByteArray());
        pezzo(o, "IEND", new byte[0]);
        return o.toByteArray();
    }

    private static void pezzo(ByteArrayOutputStream o, String tipo, byte[] dati) {
        ByteBuffer b = ByteBuffer.allocate(12 + dati.length).putInt(dati.length);
        for (char c : tipo.toCharArray()) b.put((byte) c);
        b.put(dati);
        CRC32 crc = new CRC32();
        crc.update(b.array(), 4, 4 + dati.length);
        scrivi(o, b.putInt((int) crc.getValue()).array());
    }

    private static void scrivi(ByteArrayOutputStream o, byte[] dati) {
        o.write(dati, 0, dati.length);
    }

    // ------------------------------------------------------------------ GIF

    /** Ogni fotogramma ridisegna tutto: con quelli parziali il pannello lascia scie. */
    private static byte[] gif(List<byte[]> fotogrammi, int[] tavolozza, int larg, int alt, int ms) {
        int bit = 2;
        while (1 << bit < tavolozza.length) bit++;
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        scrivi(o, new byte[] {'G', 'I', 'F', '8', '9', 'a'});
        due(o, larg);
        due(o, alt);
        scrivi(o, new byte[] {(byte) (0x80 | (bit - 1)), 0, 0});
        for (int i = 0; i < 1 << bit; i++) {
            int c = i < tavolozza.length ? tavolozza[i] : 0;
            scrivi(o, new byte[] {(byte) (c >> 16), (byte) (c >> 8), (byte) c});
        }
        scrivi(o, new byte[] {0x21, (byte) 0xff, 11, 'N', 'E', 'T', 'S', 'C', 'A', 'P', 'E',
            '2', '.', '0', 3, 1, 0, 0, 0});
        for (byte[] f : fotogrammi) {
            scrivi(o, new byte[] {0x21, (byte) 0xf9, 4, 4});
            due(o, ms / 10);
            scrivi(o, new byte[] {0, 0, 0x2c, 0, 0, 0, 0});
            due(o, larg);
            due(o, alt);
            o.write(0);
            o.write(bit);
            byte[] lzw = new Lzw(bit).comprimi(f);
            for (int i = 0; i < lzw.length; i += 255) {
                int n = Math.min(255, lzw.length - i);
                o.write(n);
                o.write(lzw, i, n);
            }
            o.write(0);
        }
        o.write(0x3b);
        return o.toByteArray();
    }

    private static void due(ByteArrayOutputStream o, int v) {
        o.write(v);
        o.write(v >> 8);
    }

    private static final class Lzw {
        private final ByteArrayOutputStream uscita = new ByteArrayOutputStream();
        private final HashMap<Integer, Integer> dizionario = new HashMap<>();
        private final int bit;
        private final int pulisci;
        private int prossimo;
        private int ampiezza;
        private int accumulo;
        private int presenti;

        Lzw(int bit) {
            this.bit = bit;
            pulisci = 1 << bit;
            azzera();
        }

        private void azzera() {
            dizionario.clear();
            prossimo = pulisci + 2;
            ampiezza = bit + 1;
        }

        private void emetti(int codice) {
            accumulo |= codice << presenti;
            presenti += ampiezza;
            while (presenti >= 8) {
                uscita.write(accumulo);
                accumulo >>>= 8;
                presenti -= 8;
            }
            if (prossimo == 1 << ampiezza && ampiezza < 12) ampiezza++;
        }

        byte[] comprimi(byte[] dati) {
            emetti(pulisci);
            int prefisso = dati[0];
            for (int i = 1; i < dati.length; i++) {
                int chiave = prefisso << 8 | dati[i];
                Integer noto = dizionario.get(chiave);
                if (noto != null) {
                    prefisso = noto;
                    continue;
                }
                emetti(prefisso);
                if (prossimo < 4096) {
                    dizionario.put(chiave, prossimo++);
                } else {
                    emetti(pulisci);
                    azzera();
                }
                prefisso = dati[i];
            }
            emetti(prefisso);
            emetti(pulisci + 1);
            if (presenti > 0) uscita.write(accumulo);
            return uscita.toByteArray();
        }
    }
}
