package it.ledpanel;

import android.graphics.Typeface;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;

/** Un contenuto da mostrare (scritta, disegno, orologio o data), salvabile come JSON. */
final class Passo {
    static final String[] CARATTERI =
        {"Normale", "Stretto", "Inclinato", "Con grazie", "Macchina da scrivere"};
    /** Riempiti da MainActivity all'avvio. */
    static final Map<String, Grafica.Animazione> ICONE = new LinkedHashMap<>();
    static final Map<String, Grafica.Animazione> DISEGNI = new LinkedHashMap<>();
    static Typeface inclinato;

    final JSONObject dati;

    Passo(JSONObject dati) {
        this.dati = dati;
    }

    static Passo disegno(String nome) {
        return new Passo(new JSONObject(Map.of("tipo", "disegno", "nome", nome)));
    }

    static Passo orologio(int stile, boolean ore24, boolean data, int colore) {
        return new Passo(new JSONObject(
            Map.of("tipo", "orologio", "stile", stile, "ore24", ore24, "data", data, "colore", colore)));
    }

    static Passo data(int colore) {
        return new Passo(new JSONObject(Map.of("tipo", "data", "colore", colore)));
    }

    /** Dove mostrarlo: 0 = su tutti i pannelli insieme, altrimenti il numero del pannello. */
    Passo su(int quale) {
        try {
            dati.put("su", quale);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return this;
    }

    private int su() {
        return dati.optInt("su");
    }

    String tipo() {
        return dati.optString("tipo");
    }

    String nome() {
        return contenuto() + (su() > 0 ? " (pannello " + su() + ")" : "");
    }

    private String contenuto() {
        switch (tipo()) {
            case "scritta": return "Scritta: " + dati.optString("testo").trim().replace('\n', ' ');
            case "disegno": return "Disegno: " + dati.optString("nome");
            case "orologio": return "Orologio: stile " + (dati.optInt("stile") + 1);
            default: return "Data di oggi";
        }
    }

    int secondi() {
        return dati.optInt("secondi", 10);
    }

    Passo dura(int secondi) {
        try {
            dati.put("secondi", Math.max(5, Math.min(600, secondi)));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return this;
    }

    /** Il tempo di un passaggio completo per lo scorrimento, altrimenti dieci secondi. */
    Passo duraIlGiusto(Muro m) {
        int effetto = dati.optInt("effetto");
        if (!tipo().equals("scritta") || effetto != Grafica.SINISTRA && effetto != Grafica.DESTRA) {
            return dura(10);
        }
        Grafica.Animazione a = anima(m);
        return dura((a.fotogrammi.size() * a.ms + 999) / 1000);
    }

    private Grafica.Scritta scritta() {
        Grafica.Scritta s = new Grafica.Scritta();
        s.testo = dati.optString("testo");
        s.effetto = dati.optInt("effetto");
        s.velocita = dati.optInt("velocita", 50);
        s.colore = dati.optInt("colore");
        s.sfondo = dati.optInt("sfondo");
        s.arcobaleno = dati.optBoolean("arcobaleno");
        s.icona = ICONE.get(dati.optString("icona"));
        s.iconaDoppia = dati.optBoolean("doppia");
        int c = dati.optInt("carattere");
        s.stretto = c == 1 || c == 2;
        switch (c) {
            case 1: s.carattere = Typeface.create("sans-serif-condensed", Typeface.BOLD); break;
            case 2: s.carattere = inclinato; break;
            case 3: s.carattere = Typeface.create(Typeface.SERIF, Typeface.BOLD); break;
            case 4: s.carattere = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); break;
            default: s.carattere = Typeface.DEFAULT_BOLD;
        }
        return s;
    }

    private static String adesso(String formato) {
        return new SimpleDateFormat(formato, Locale.ITALY).format(new Date())
            .replace(".", "").toUpperCase(Locale.ITALY);
    }

    /** L'orologio interno copre un pannello solo: su più pannelli lo disegna l'app, ogni minuto. */
    boolean orologioEsteso(Muro m) {
        return tipo().equals("orologio") && m.esteso(su());
    }

    /** Ora e, se richiesta, data: affiancate su uno schermo basso, altrimenti una sopra l'altra. */
    private Grafica.Animazione orologioIntero(int larg, int alt, int primo) {
        String ora = adesso(dati.optBoolean("ore24") ? "HH:mm" : "h:mm");
        int colore = dati.optInt("colore", 0xFFFFFF);
        if (!dati.optBoolean("data")) return piuGrande(ora, colore, larg, alt);
        if (alt < 32) {  // l'ora sul primo pannello, la data sugli altri: la giunzione non taglia nulla
            Grafica.Animazione a = Grafica.Animazione.vuota(larg, alt);
            a.sovrapponi(piuGrande(ora, colore, primo, alt), 0, 0);
            a.sovrapponi(piuGrande(adesso("EEE d MMM"), colore, larg - primo, alt), primo, 0);
            return a;
        }
        int altData = 14;
        Grafica.Animazione a = Grafica.Animazione.vuota(larg, alt);
        a.sovrapponi(piuGrande(ora, colore, larg, alt - 16), 0, 0);
        a.sovrapponi(piuGrande(adesso("EEE d MMM"), colore, larg, altData), 0, alt - altData);
        return a;
    }

    private static Grafica.Animazione stretta(String testo, int colore, int larg, int alt) {
        Grafica.Scritta s = new Grafica.Scritta();
        s.effetto = Grafica.FISSA;
        s.testo = testo;
        s.colore = colore;
        s.carattere = Typeface.create("sans-serif-condensed", Typeface.BOLD);
        s.stretto = true;
        return Grafica.crea(s, larg, alt);
    }

    /** Il testo più alto possibile che sta in larghezza, centrato. */
    static Grafica.Animazione piuGrande(String testo, int colore, int larg, int alt) {
        for (int h = alt; ; h--) {
            Grafica.Animazione t = stretta(testo, colore, larg, h);
            if (t.tagliata && h > 7) continue;
            Grafica.Animazione a = Grafica.Animazione.vuota(larg, alt);
            a.sovrapponi(t, 0, (alt - h) / 2);
            return a;
        }
    }

    Grafica.Animazione anima(Muro m) {
        int[] tutto = m.misura(su()), uno = m.misuraDiUno(su());
        int larg = tutto[0], alt = tutto[1];
        Grafica.Scritta s = new Grafica.Scritta();
        s.effetto = Grafica.FISSA;
        switch (tipo()) {
            case "scritta":
                return Grafica.crea(scritta(), larg, alt);
            case "disegno":
                Grafica.Animazione d = DISEGNI.get(dati.optString("nome"));
                if (d == null) throw new IllegalArgumentException("Disegno non trovato");
                return d.adatta(uno[0], uno[1]).ripeti(larg, alt);
            case "orologio":
                if (orologioEsteso(m)) return orologioIntero(larg, alt, uno[0]);
                // Solo per l'anteprima: quello vero lo disegna il pannello.
                s.testo = adesso(dati.optBoolean("ore24") ? "HH:mm" : "h:mm");
                s.colore = 0xFFFFFF;
                return Grafica.crea(s, larg, alt);
            default:
                s.carattere = Typeface.create("sans-serif-condensed", Typeface.BOLD);
                s.stretto = true;
                s.colore = dati.optInt("colore");
                // La forma più completa che ci sta; su due piani, il giorno sopra e il mese sotto.
                String[] forme = alt >= 32 ? new String[] {"EEEE\nd MMMM", "EEE\nd MMM", "d MMM"}
                    : new String[] {"EEEE d MMMM", "EEE d MMM", "d MMM"};
                Grafica.Animazione a = null;
                for (String forma : forme) {
                    s.testo = adesso(forma);
                    a = Grafica.crea(s, larg, alt);
                    if (!a.tagliata) break;
                }
                return a;
        }
    }

    void invia(Muro m, Pannello.Avanzamento avanzamento) throws IOException, InterruptedException {
        if (tipo().equals("orologio") && !orologioEsteso(m)) {
            m.orologio(su(), dati.optInt("stile"), dati.optBoolean("ore24"), dati.optBoolean("data"));
        } else {
            m.inviaImmagine(anima(m), su(), avanzamento);
        }
    }
}
