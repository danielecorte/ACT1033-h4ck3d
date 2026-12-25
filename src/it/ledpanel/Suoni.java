package it.ledpanel;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** Effetti sonori dei giochi, sintetizzati qui: niente file audio. */
final class Suoni {
    private static final int FREQUENZA = 22050;
    /** Per ogni suono, tratti di {Hz iniziali, Hz finali, millisecondi}. Stesso ordine di Gioco. */
    private static final int[][][] NOTE = {
        {{520, 780, 60}},
        {{1500, 700, 70}},
        {{400, 120, 130}},
        {{180, 1400, 260}},
        {{500, 140, 330}},
        {{392, 392, 90}, {494, 494, 90}, {740, 740, 200}},
        {{370, 350, 180}, {294, 280, 180}, {196, 110, 520}},
        {{280, 620, 90}}};

    private final AudioTrack[] tracce = new AudioTrack[NOTE.length];
    volatile boolean accesi = true;

    private static short[] onda(int[][] note) {
        int tutti = 0;
        for (int[] n : note) tutti += FREQUENZA * n[2] / 1000;
        short[] o = new short[tutti];
        double fase = 0;
        int p = 0;
        for (int[] n : note) {
            int quanti = FREQUENZA * n[2] / 1000;
            for (int i = 0; i < quanti; i++) {
                double k = (double) i / quanti;
                fase += (n[0] + (n[1] - n[0]) * k) / FREQUENZA;
                double volume = Math.min(1, i / 60.0) * (1 - k) * 7000;
                o[p++] = (short) ((fase % 1 < 0.5 ? 1 : -1) * volume);
            }
        }
        return o;
    }

    synchronized void suona(int quale) {
        if (!accesi) return;
        AudioTrack t = tracce[quale];
        if (t == null) {
            short[] o = onda(NOTE[quale]);
            t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(FREQUENZA).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(o.length * 2).build();
            t.write(o, 0, o.length);
            tracce[quale] = t;
        } else {
            t.stop();
            t.reloadStaticData();
        }
        t.play();
    }

    synchronized void chiudi() {
        for (int i = 0; i < tracce.length; i++) {
            if (tracce[i] != null) tracce[i].release();
            tracce[i] = null;
        }
    }
}
