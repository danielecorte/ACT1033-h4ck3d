package it.ledpanel;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Mostra l'animazione come la farebbero i LED. */
final class Anteprima extends View {
    private final Paint colore = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Grafica.Animazione animazione;
    private int indice;
    private final Runnable avanti = () -> {
        indice++;
        invalidate();
    };

    Anteprima(Context c) {
        super(c);
        setBackgroundColor(0xFF000000);
    }

    void mostra(Grafica.Animazione a) {
        animazione = a;
        indice = 0;
        requestLayout();
        invalidate();
    }

    /** Come mostra, ma per immagini della stessa misura che cambiano di continuo. */
    void aggiorna(Grafica.Animazione a) {
        if (animazione == null || animazione.larg != a.larg || animazione.alt != a.alt) {
            mostra(a);
            return;
        }
        animazione = a;
        indice = 0;
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        int larg = MeasureSpec.getSize(w);
        setMeasuredDimension(larg, animazione == null ? larg / 4
            : larg * animazione.alt / animazione.larg);
    }

    @Override protected void onDraw(Canvas c) {
        removeCallbacks(avanti);
        if (animazione == null) return;
        byte[] f = animazione.fotogrammi.get(indice % animazione.fotogrammi.size());
        float lato = (float) getWidth() / animazione.larg;
        for (int i = 0; i < f.length; i++) {
            int rgb = animazione.tavolozza[f[i]];
            colore.setColor(0xFF000000 | (rgb == 0 ? 0x1A1A1A : rgb));
            c.drawCircle((i % animazione.larg + 0.5f) * lato,
                (i / animazione.larg + 0.5f) * lato, lato * 0.42f, colore);
        }
        if (animazione.fotogrammi.size() > 1) postDelayed(avanti, animazione.ms);
    }
}
