package it.ledpanel;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothDevice;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private interface Lavoro {
        void esegui() throws Exception;
    }

    private static final int ACCENTO = 0x2FC4B2;
    private static final int[] COLORI = {0xFF0000, 0xFF6000, 0xFFB000, 0xFFFF00, 0x80FF00, 0x00FF00,
        0x00FFFF, 0x0080FF, 0x0000FF, 0x8000FF, 0xFF00FF, 0xFF80A0, 0xFFFFFF, 0x808080, 0x000040, 0x000000};
    private static final String[] PERMESSI =
        {Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT};

    static volatile boolean visibile;

    private final List<View> comandi = new ArrayList<>();
    private Muro muro;
    private SharedPreferences memoria;
    private int inCorso;
    private Lavoro inAttesa;

    private LinearLayout tutto, testata;
    private ScrollView scorri;
    private Anteprima anteprima;
    private TextView stato;
    private EditText testo;
    private Spinner effetto, carattere;
    private SeekBar velocita;
    private CheckBox arcobaleno, iconaDoppia;
    private Spinner icona;
    private final List<View> riquadri = new ArrayList<>();
    private static final int SCRITTA = 0, DISEGNI = 1, OROLOGIO = 2, SEQUENZA = 3, VIDEOGIOCHI = 4, PANNELLI = 5;
    private final LinearLayout[] schede = new LinearLayout[6];
    private final Button[] linguette = new Button[6];
    private int scheda;
    private CheckBox ore24, mostraData;
    private final Button[] stili = new Button[9];
    private int stileOrologio;
    private Button bInvia;
    private Spinner dove, disposizione;
    private LinearLayout rigaDove, elencoPannelli;
    private final List<Passo> passi = new ArrayList<>();
    private LinearLayout elencoPassi;
    private final List<JSONObject> preset = new ArrayList<>();
    private LinearLayout elencoPreset;
    private final Suoni suoni = new Suoni();
    private TextView aiutoGioco;
    private Button bProva;
    private int gioco;
    /** La partita in corso, o null. */
    private Partita partita;
    private int passoInVista;
    private String nomeDisegno;
    private Button bScritta, bSfondo;
    private int colore = 0xFF0000, sfondo, coloreOrologio = 0xFFFFFF;
    private final Runnable ridisegna = this::aggiornaAnteprima;

    @Override protected void onCreate(Bundle salvato) {
        super.onCreate(salvato);
        muro = Muro.unico(this);
        memoria = getSharedPreferences("pannello", MODE_PRIVATE);
        // Fino alla versione 3 c'era un solo "indirizzo".
        String noti = memoria.getString("pannelli", memoria.getString("indirizzo", ""));
        muro.imposta(noti.isEmpty() ? List.of() : List.of(noti.split(",")),
            memoria.getInt("disposizione", Muro.UNO));
        Passo.inclinato = Typeface.createFromAsset(getAssets(), "BarlowCondensed-ExtraBoldItalic.ttf");
        costruisci();
        aggiornaAnteprima();
        Sequenza.ascolto = m -> runOnUiThread(() -> {
            stato.setText(m);
            aggiornaPulsante();
        });
    }

    // -------------------------------------------------------------- finestra

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void costruisci() {
        // In alto, sempre visibili: anteprima, stato e invio.
        testata = colonna();
        testata.setPadding(dp(16), dp(12), dp(16), 0);
        anteprima = new Anteprima(this);
        testata.addView(anteprima);
        stato = new TextView(this);
        stato.setText("Pronto: il pannello viene cercato al primo invio");
        stato.setPadding(0, dp(8), 0, dp(4));
        testata.addView(stato);
        bInvia = bottone("Invia al pannello", this::invia);
        tinta(bInvia, ACCENTO);
        rigaDove = colonna();
        dove = scelta(rigaDove, "Mostra su", new String[] {"Tutti insieme"}, 0);
        testata.addView(rigaDove);
        testata.addView(bInvia);
        String[] nomi = {"Scritta", "Disegni", "Orologio", "Sequenza", "Videogiochi", "Pannelli"};
        for (int i = 0; i < nomi.length; i++) {
            int quale = i;
            linguette[i] = new Button(this, null, android.R.attr.borderlessButtonStyle);
            linguette[i].setText(nomi[i]);
            linguette[i].setTextSize(12);
            linguette[i].setMinWidth(0);
            linguette[i].setMinimumWidth(0);
            linguette[i].setSingleLine(true);
            linguette[i].setPadding(0, 0, 0, 0);
            linguette[i].setOnClickListener(w -> apriScheda(quale));
        }
        LinearLayout barra = new LinearLayout(this);  // larghe quanto il loro nome
        for (Button b : linguette) barra.addView(b, new LinearLayout.LayoutParams(-2, dp(48), 1));
        testata.addView(barra);

        LinearLayout corpo = colonna();
        corpo.setPadding(dp(16), 0, dp(16), dp(24));
        scorri = new ScrollView(this);
        scorri.addView(corpo);
        tutto = colonna();
        tutto.addView(testata);
        tutto.addView(scorri);
        disponi(getResources().getConfiguration());
        tutto.setOnApplyWindowInsetsListener((w, i) -> {
            Insets b = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                | WindowInsets.Type.ime());
            w.setPadding(b.left, b.top, b.right, b.bottom);
            return WindowInsets.CONSUMED;
        });

        for (int i = 0; i < schede.length; i++) {
            schede[i] = colonna();
            corpo.addView(schede[i]);
        }
        LinearLayout v = schede[SCRITTA];
        testo = new EditText(this);
        testo.setHint("Scritta");
        testo.setText("Ciao!");
        testo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        testo.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                programmaAnteprima();
            }
        });
        v.addView(testo);

        effetto = scelta(v, "Effetto", Grafica.EFFETTI, Grafica.SINISTRA);
        carattere = scelta(v, "Carattere", Passo.CARATTERI, 0);
        icona = scelta(v, "Disegnino", caricaIcone(), 0);
        iconaDoppia = casella("Disegnino anche alla fine");
        v.addView(iconaDoppia);
        velocita = cursore(v, "Velocità", 50, n -> programmaAnteprima(), null);

        bScritta = bottoneColore("Colore scritta", () -> colore, c -> colore = c);
        bSfondo = bottoneColore("Colore sfondo", () -> sfondo, c -> sfondo = c);
        v.addView(riga(bScritta, bSfondo));
        arcobaleno = casella("Arcobaleno");
        v.addView(arcobaleno);

        costruisciPreset(v);
        costruisciGalleria();
        costruisciOrologio(schede[OROLOGIO]);
        costruisciSequenza(schede[SEQUENZA]);
        costruisciGiochi(schede[VIDEOGIOCHI]);
        costruisciPannelli(schede[PANNELLI]);

        corpo.addView(riga(
            bottone("Accendi", () -> comando(Protocollo.accensione(true), "Pannello acceso")),
            bottone("Spegni", () -> comando(Protocollo.accensione(false), "Pannello spento"))));
        cursore(corpo, "Luminosità", 50, null,
            n -> comando(Protocollo.luminosita(n), "Luminosità " + n));
        apriScheda(SCRITTA);
        setContentView(tutto);
    }

    /** In verticale una cosa sotto l'altra, in orizzontale due colonne. */
    private void disponi(Configuration c) {
        boolean largo = c.orientation == Configuration.ORIENTATION_LANDSCAPE;
        tutto.setOrientation(largo ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        testata.setLayoutParams(largo ? new LinearLayout.LayoutParams(0, -2, 1)
            : new LinearLayout.LayoutParams(-1, -2));
        scorri.setLayoutParams(largo ? new LinearLayout.LayoutParams(0, -1, 1)
            : new LinearLayout.LayoutParams(-1, 0, 1));
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        disponi(c);
    }

    private LinearLayout colonna() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }

    private void apriScheda(int quale) {
        fermaPartita();
        scheda = quale;
        for (int i = 0; i < schede.length; i++) {
            schede[i].setVisibility(i == quale ? View.VISIBLE : View.GONE);
            linguette[i].setTextColor(i == quale ? 0xFF000000 | ACCENTO : 0xFF9AA2AE);
        }
        if (quale != SCRITTA) {
            testo.clearFocus();
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(testo.getWindowToken(), 0);
        }
        aggiornaPulsante();
        programmaAnteprima();
    }

    private void costruisciOrologio(LinearLayout v) {
        ore24 = casella("24 ore");
        ore24.setChecked(memoria.getBoolean("ore24", true));
        mostraData = casella("Mostra la data");
        mostraData.setChecked(memoria.getBoolean("data", true));
        v.addView(riga(ore24, mostraData));
        coloreOrologio = memoria.getInt("coloreOrologio", 0xFFFFFF);
        v.addView(bottoneColore("Colore (tutti insieme)", () -> coloreOrologio, c -> coloreOrologio = c));
        TextView t = new TextView(this);
        t.setText("Stili dell'orologio interno, per un pannello solo:");
        t.setPadding(0, dp(8), 0, dp(4));
        v.addView(t);
        for (int r = 0; r < 3; r++) {
            Button[] tre = new Button[3];
            for (int c = 0; c < 3; c++) {
                int stile = r * 3 + c;
                tre[c] = bottone("Stile " + (stile + 1), () -> {
                    scegliStile(stile);
                    invia();
                });
                stili[stile] = tre[c];
            }
            v.addView(riga(tre));
        }
        scegliStile(memoria.getInt("stile", 1));
        TextView nota = new TextView(this);
        nota.setText("Con più pannelli «Tutti insieme» l'orologio lo disegna l'app e lo aggiorna ogni "
            + "minuto: il telefono deve restare vicino. Su un pannello solo va avanti da sé, e "
            + "l'aspetto dello stile lo decide il pannello.");
        nota.setPadding(0, dp(8), 0, dp(16));
        v.addView(nota);
    }

    private void scegliStile(int stile) {
        stileOrologio = stile;
        for (int i = 0; i < stili.length; i++) tinta(stili[i], i == stile ? ACCENTO : 0x5A5A5C);
    }

    // ---------------------------------------------------------------- preset

    private static JSONObject preset(String nome, String scritta, String nomeCarattere, String disegnino,
            int tintaScritta, int tintaSfondo) {
        return new JSONObject(Map.of("nome", nome, "testo", scritta, "effetto", Grafica.SINISTRA,
            "carattere", Arrays.asList(Passo.CARATTERI).indexOf(nomeCarattere), "velocita", 50,
            "colore", tintaScritta, "sfondo", tintaSfondo, "icona", disegnino, "doppia", true));
    }

    private static List<JSONObject> presetIniziali() {
        return List.of(
            preset("Need for Forks", "NEED FOR FORKS", "Inclinato", "Muletto", 0xF5C400, 0),
            preset("Liberamente Makers", "LIBERAMENTE MAKERS", "Normale", "Liberamente Makers",
                0xFFCC00, 0x0000FE),
            preset("ProgettiSpicci", "PROGETTISPICCI", "Stretto", "ProgettiSpicci", 0xFFFFFF, 0x101C78));
    }

    private void costruisciPreset(LinearLayout v) {
        try {
            String salvati = memoria.getString("preset", null);
            if (salvati == null) {
                preset.addAll(presetIniziali());
            } else {
                JSONArray a = new JSONArray(salvati);
                for (int i = 0; i < a.length(); i++) preset.add(a.getJSONObject(i));
            }
        } catch (JSONException e) {
            preset.clear();
            preset.addAll(presetIniziali());
        }
        TextView t = new TextView(this);
        t.setText("Preset");
        t.setTextSize(16);
        t.setPadding(0, dp(12), 0, dp(4));
        v.addView(t);
        elencoPreset = colonna();
        v.addView(elencoPreset);
        v.addView(semplice("+ Salva questa scritta come preset", this::chiediNomePreset));
        mostraPreset();
    }

    private void presetCambiati() {
        memoria.edit().putString("preset", new JSONArray(preset).toString()).apply();
        mostraPreset();
    }

    /** La posizione del preset con quel nome, o -1. */
    private int cercaPreset(String nome) {
        for (int i = 0; i < preset.size(); i++) {
            if (preset.get(i).optString("nome").equalsIgnoreCase(nome)) return i;
        }
        return -1;
    }

    private void mostraPreset() {
        elencoPreset.removeAllViews();
        for (JSONObject p : preset) {
            String nome = p.optString("nome");
            Button usa = semplice(nome, () -> applicaPreset(p));
            usa.setSingleLine(true);
            usa.setEllipsize(TextUtils.TruncateAt.END);
            Button via = semplice("✕", () -> new AlertDialog.Builder(this)
                .setTitle("Cancellare il preset «" + nome + "»?")
                .setNegativeButton("Annulla", null)
                .setPositiveButton("Cancella", (d, x) -> {
                    preset.remove(p);
                    presetCambiati();
                    stato.setText("Preset cancellato: " + nome);
                }).show());
            via.setContentDescription("Cancella il preset " + nome);
            LinearLayout r = new LinearLayout(this);
            r.addView(usa, new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(via, dp(64), -2);
            elencoPreset.addView(r);
        }
        List<JSONObject> mancanti = new ArrayList<>(presetIniziali());
        mancanti.removeIf(p -> cercaPreset(p.optString("nome")) >= 0);
        if (!mancanti.isEmpty()) {
            elencoPreset.addView(semplice("Ripristina i preset iniziali", () -> {
                preset.addAll(mancanti);
                presetCambiati();
            }));
        }
    }

    private void chiediNomePreset() {
        String scritta = testo.getText().toString().trim().replace('\n', ' ');
        if (scritta.isEmpty()) {
            stato.setText("Scrivi prima un testo");
            return;
        }
        EditText campo = new EditText(this);
        campo.setHint("Nome del preset");
        campo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        campo.setText(scritta);
        campo.selectAll();
        LinearLayout v = colonna();
        v.setPadding(dp(20), dp(8), dp(20), 0);
        v.addView(campo);
        new AlertDialog.Builder(this).setTitle("Salva come preset").setView(v)
            .setNegativeButton("Annulla", null)
            .setPositiveButton("Salva", (d, x) -> {
                String scelto = campo.getText().toString().trim();
                String nome = scelto.isEmpty() ? scritta : scelto;
                if (cercaPreset(nome) < 0) {
                    salvaPreset(nome);
                    return;
                }
                new AlertDialog.Builder(this).setTitle("Sostituire il preset «" + nome + "»?")
                    .setMessage("Ne esiste già uno con questo nome.")
                    .setNegativeButton("Annulla", null)
                    .setPositiveButton("Sostituisci", (e, y) -> salvaPreset(nome)).show();
            }).show();
    }

    private void salvaPreset(String nome) {
        JSONObject p = passoScritta().dati;
        try {
            p.put("nome", nome);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        int i = cercaPreset(nome);
        if (i < 0) preset.add(p);
        else preset.set(i, p);
        presetCambiati();
        stato.setText("Preset salvato: " + nome);
    }

    /** Riempie i campi; si invia poi con il pulsante normale. */
    private void applicaPreset(JSONObject p) {
        testo.setText(p.optString("testo"));
        effetto.setSelection(p.optInt("effetto"));
        carattere.setSelection(p.optInt("carattere"));
        icona.setSelection(0);
        for (int i = 0; i < icona.getCount(); i++) {
            if (icona.getItemAtPosition(i).equals(p.optString("icona"))) icona.setSelection(i);
        }
        iconaDoppia.setChecked(p.optBoolean("doppia"));
        velocita.setProgress(p.optInt("velocita", 50));
        arcobaleno.setChecked(p.optBoolean("arcobaleno"));
        colore = p.optInt("colore");
        sfondo = p.optInt("sfondo");
        tinta(bScritta, colore);
        tinta(bSfondo, sfondo);
        programmaAnteprima();
    }

    // -------------------------------------------------------------- sequenza

    private void costruisciSequenza(LinearLayout v) {
        try {
            JSONArray salvati = new JSONArray(memoria.getString("sequenza", "[]"));
            for (int i = 0; i < salvati.length(); i++) passi.add(new Passo(salvati.getJSONObject(i)));
        } catch (JSONException e) {
            passi.clear();
        }
        if (passi.isEmpty()) {  // un esempio da cui partire
            passi.add(passoScritta().duraIlGiusto(muro));
            passi.add(passoOrologio().dura(10));
            passi.add(Passo.data(0x00FFFF).dura(5));
            passi.add(Passo.disegno("Gatto").dura(10));
        }
        elencoPassi = colonna();
        v.addView(elencoPassi);
        TextView t = new TextView(this);
        t.setText("Aggiungi, così come impostati nelle altre schede:");
        t.setPadding(0, dp(12), 0, dp(4));
        v.addView(t);
        v.addView(riga(aggiunta("+ Scritta", this::passoScritta),
            aggiunta("+ Disegno", () -> Passo.disegno(nomeDisegno))));
        v.addView(riga(aggiunta("+ Orologio", this::passoOrologio),
            aggiunta("+ Data", () -> Passo.data(colore == 0 ? 0xFFFFFF : colore))));
        TextView nota = new TextView(this);
        nota.setText("La sequenza la guida il telefono: continua a schermo spento, ma deve restare "
            + "vicino al pannello. Le modifiche valgono dal prossimo avvio.");
        nota.setPadding(0, dp(8), 0, dp(16));
        v.addView(nota);
        mostraPassi();
    }

    private Button aggiunta(String nome, Supplier<Passo> crea) {
        return semplice(nome, () -> {
            try {
                passi.add(crea.get().su(suQuale()).duraIlGiusto(muro));
                passoInVista = passi.size() - 1;
                passiCambiati();
            } catch (IllegalArgumentException e) {
                stato.setText(e.getMessage());
            }
        });
    }

    private Button semplice(String nome, Runnable azione) {
        Button b = new Button(this);
        b.setText(nome);
        b.setAllCaps(false);
        b.setOnClickListener(w -> azione.run());
        return b;
    }

    private void passiCambiati() {
        JSONArray a = new JSONArray();
        for (Passo p : passi) a.put(p.dati);
        memoria.edit().putString("sequenza", a.toString()).apply();
        mostraPassi();
        programmaAnteprima();
    }

    private void mostraPassi() {
        elencoPassi.removeAllViews();
        for (int i = 0; i < passi.size(); i++) {
            int n = i;
            Passo p = passi.get(i);
            TextView nome = new TextView(this);
            nome.setText((i + 1) + ". " + p.nome());
            nome.setTextSize(16);
            nome.setTextColor(0xFFE9EBEF);
            nome.setSingleLine(true);
            nome.setEllipsize(TextUtils.TruncateAt.END);
            nome.setPadding(0, dp(10), 0, 0);
            nome.setOnClickListener(w -> {
                passoInVista = n;
                programmaAnteprima();
            });
            elencoPassi.addView(nome);
            TextView durata = new TextView(this);
            durata.setText(p.secondi() + " s");
            durata.setGravity(android.view.Gravity.CENTER);
            Button su = semplice("↑", () -> {
                Collections.swap(passi, n, n - 1);
                passiCambiati();
            });
            su.setContentDescription("Sposta su");
            su.setEnabled(i > 0);
            Button via = semplice("✕", () -> {
                passi.remove(n);
                passoInVista = 0;
                passiCambiati();
            });
            via.setContentDescription("Togli");
            LinearLayout r = riga(semplice("−", () -> {
                p.dura(p.secondi() - 5);
                passiCambiati();
            }), durata, semplice("+", () -> {
                p.dura(p.secondi() + 5);
                passiCambiati();
            }), su, via);
            r.setGravity(android.view.Gravity.CENTER_VERTICAL);
            elencoPassi.addView(r);
        }
    }

    // ------------------------------------------------------------ videogiochi

    private void costruisciGiochi(LinearLayout v) {
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        gioco = Math.min(Gioco.NOMI.length - 1, memoria.getInt("gioco", 0));
        Spinner elenco = scelta(v, "Gioco", Gioco.NOMI, gioco);
        // All'etichetta basta il suo spazio: il resto serve ai nomi lunghi.
        ((LinearLayout) elenco.getParent()).getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        elenco.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View w, int i, long id) {
                if (i != gioco) scegliGioco(i);
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        aiutoGioco = new TextView(this);
        aiutoGioco.setPadding(0, dp(4), 0, dp(8));
        v.addView(aiutoGioco);

        GridLayout croce = new GridLayout(this);
        croce.setColumnCount(3);
        Object[][] tasti = {null, {"▲", "Su", Gioco.SU}, null, {"◀", "Sinistra", Gioco.SINISTRA}, null,
            {"▶", "Destra", Gioco.DESTRA}, null, {"▼", "Giù", Gioco.GIU}, null};
        for (Object[] t : tasti) {
            croce.addView(t == null ? new View(this) : tasto((String) t[0], (String) t[1], (Integer) t[2]),
                dp(66), dp(62));
        }
        LinearLayout comandiGioco = new LinearLayout(this);
        comandiGioco.setGravity(android.view.Gravity.CENTER_VERTICAL);
        comandiGioco.addView(croce);
        comandiGioco.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        Button azione = tasto("●", "Azione", Gioco.AZIONE);
        tinta(azione, 0xC83232);
        comandiGioco.addView(azione, dp(108), dp(108));
        v.addView(comandiGioco);

        CheckBox audio = new CheckBox(this);
        audio.setText("Suoni");
        audio.setChecked(memoria.getBoolean("suoni", true));
        suoni.accesi = audio.isChecked();
        audio.setOnCheckedChangeListener((w, si) -> {
            suoni.accesi = si;
            memoria.edit().putBoolean("suoni", si).apply();
        });
        bProva = semplice("Gioca solo sul telefono", () -> {
            if (partita == null) iniziaPartita(false);
            else fermaPartita();
        });
        v.addView(riga(audio, bProva));
        scegliGioco(gioco);
    }

    @SuppressLint("ClickableViewAccessibility")  // conta quando il dito scende e quando si alza
    private Button tasto(String segno, String nome, int codice) {
        Button b = new Button(this);
        b.setText(segno);
        b.setTextSize(22);
        b.setContentDescription(nome);
        b.setOnTouchListener((w, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                w.getParent().requestDisallowInterceptTouchEvent(true);  // la pagina non deve scorrere
                w.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                w.setPressed(true);
                if (partita != null) partita.tasto(codice, true);
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                w.setPressed(false);
                if (partita != null) partita.tasto(codice, false);
            }
            return true;
        });
        return b;
    }

    private void scegliGioco(int quale) {
        fermaPartita();
        gioco = quale;
        memoria.edit().putInt("gioco", quale).apply();
        mostraAiuto();
        programmaAnteprima();
    }

    private void mostraAiuto() {
        aiutoGioco.setText(Gioco.AIUTI[gioco] + "\nRecord: " + memoria.getInt("record" + gioco, 0));
    }

    private void iniziaPartita(boolean suiPannelli) {
        if (scheda != VIDEOGIOCHI || !visibile) return;  // intanto si è andati altrove
        fermaPartita();
        int quale = gioco;
        Partita[] questa = new Partita[1];
        boolean[] migliore = {false};
        questa[0] = new Partita(quale, muro, suQuale(), suiPannelli, suoni, new Partita.Ascolto() {
            @Override public void fotogramma(Grafica.Animazione a, String s) {
                runOnUiThread(() -> {
                    if (partita != questa[0]) return;
                    anteprima.aggiorna(a);
                    stato.setText(s);
                });
            }

            @Override public void punteggio(int punti) {
                runOnUiThread(() -> {  // vale anche se si chiude prima dei saluti
                    if (punti <= memoria.getInt("record" + quale, 0)) return;
                    migliore[0] = true;
                    memoria.edit().putInt("record" + quale, punti).apply();
                    if (gioco == quale) mostraAiuto();
                });
            }

            @Override public void finita(int punti, String errore) {
                runOnUiThread(() -> {
                    if (partita == questa[0]) partitaFinita(migliore[0], punti, errore);
                });
            }
        });
        partita = questa[0];
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dove.setEnabled(false);
        bProva.setText("Ferma la partita");
        aggiornaPulsante();
        partita.avvia();
    }

    private void partitaFinita(boolean migliore, int punti, String errore) {
        chiudiPartita();
        stato.setText(errore != null ? "Partita interrotta: " + errore
            : migliore ? "Nuovo record: " + punti + " punti!" : "Fine: " + punti + " punti");
    }

    private void fermaPartita() {
        if (partita == null) return;
        chiudiPartita();
        stato.setText("Partita fermata");
        programmaAnteprima();
    }

    private void chiudiPartita() {
        partita.ferma();
        partita = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dove.setEnabled(true);
        bProva.setText("Gioca solo sul telefono");
        aggiornaPulsante();
    }

    // -------------------------------------------------------------- pannelli

    private void costruisciPannelli(LinearLayout v) {
        disposizione = scelta(v, "Disposizione", Muro.DISPOSIZIONI, muro.disposizione());
        disposizione.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View w, int i, long id) {
                if (i != muro.disposizione()) cambiaPannelli(muro.indirizzi(), i);
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        elencoPannelli = colonna();
        v.addView(elencoPannelli);
        v.addView(bottone("Cerca pannelli", () -> avvia(() -> cercaEScegli(() -> {}))));
        TextView nota = new TextView(this);
        nota.setText("L'ordine è da sinistra a destra, oppure dall'alto in basso. «Mostra i numeri» fa "
            + "apparire su ogni pannello il suo: se non sono al posto giusto, spostali con ↑.");
        nota.setPadding(0, dp(8), 0, dp(16));
        v.addView(nota);
        mostraPannelli();
    }

    private void cambiaPannelli(List<String> indirizzi, int nuovaDisposizione) {
        if (Sequenza.attiva) Sequenza.ferma(this);
        muro.imposta(indirizzi, nuovaDisposizione);
        memoria.edit().putString("pannelli", String.join(",", indirizzi))
            .putInt("disposizione", nuovaDisposizione).apply();
        mostraPannelli();
        programmaAnteprima();
    }

    private void mostraPannelli() {
        List<String> tutti = muro.indirizzi();
        elencoPannelli.removeAllViews();
        for (int i = 0; i < tutti.size(); i++) {
            int n = i;
            TextView nome = new TextView(this);
            nome.setText((i + 1) + ".  " + tutti.get(i) + (i < muro.quanti() ? "" : "\n     non usato"));
            Button su = semplice("↑", () -> {
                List<String> l = new ArrayList<>(tutti);
                Collections.swap(l, n, n - 1);
                cambiaPannelli(l, muro.disposizione());
            });
            su.setContentDescription("Sposta su");
            su.setEnabled(i > 0);
            Button via = semplice("✕", () -> {
                List<String> l = new ArrayList<>(tutti);
                l.remove(n);
                cambiaPannelli(l, muro.disposizione());
            });
            via.setContentDescription("Togli");
            LinearLayout r = new LinearLayout(this);
            r.setGravity(android.view.Gravity.CENTER_VERTICAL);
            r.addView(nome, new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(su, dp(64), -2);
            r.addView(via, dp(64), -2);
            elencoPannelli.addView(r);
        }
        disposizione.setSelection(muro.disposizione());
        List<String> voci = new ArrayList<>(List.of("Tutti insieme"));
        for (int i = 1; i <= muro.quanti(); i++) voci.add("Solo pannello " + i);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, voci);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        dove.setAdapter(a);
        aggiornaPulsante();
    }

    /** 0 = tutti insieme. */
    private int suQuale() {
        return muro.quanti() > 1 ? Math.max(0, dove.getSelectedItemPosition()) : 0;
    }

    private void aggiornaPulsante() {
        rigaDove.setVisibility(muro.quanti() > 1 && scheda != PANNELLI ? View.VISIBLE : View.GONE);
        bInvia.setText(scheda == PANNELLI ? "Mostra i numeri"
            : scheda == VIDEOGIOCHI ? partita != null ? "Ferma la partita"
                : muro.quanti() > 1 ? "Gioca sui pannelli" : "Gioca sul pannello"
            : scheda != SEQUENZA ? muro.quanti() > 1 ? "Invia ai pannelli" : "Invia al pannello"
            : Sequenza.attiva ? "Ferma la sequenza" : "Avvia la sequenza");
    }

    private void avviaOFermaSequenza() {
        if (Sequenza.attiva) {
            Sequenza.ferma(this);
            aggiornaPulsante();
            return;
        }
        if (passi.size() < 2) {
            stato.setText("Aggiungi almeno due contenuti");
            return;
        }
        String notifiche = Manifest.permission.POST_NOTIFICATIONS;
        if (checkSelfPermission(notifiche) != PackageManager.PERMISSION_GRANTED
                && !memoria.getBoolean("notificheChieste", false)) {
            memoria.edit().putBoolean("notificheChieste", true).apply();
            requestPermissions(new String[] {notifiche}, 2);  // poi riparte da qui
            return;
        }
        List<Passo> copia = new ArrayList<>(passi);
        conPannello(() -> {
            Sequenza.avvia(getApplicationContext(), copia);
            runOnUiThread(this::aggiornaPulsante);
        });
    }

    /** I file si chiamano "NN Nome.led": il numero dà l'ordine. */
    private static String nome(String file) {
        return file.substring(3, file.length() - 4);
    }

    private String[] caricaIcone() {
        try {
            List<String> nomi = new ArrayList<>(List.of("Nessuno"));
            String[] file = getAssets().list("icone");
            Arrays.sort(file);
            for (String f : file) {
                Passo.ICONE.put(nome(f), Grafica.Animazione.leggi(getAssets().open("icone/" + f)));
            }
            nomi.addAll(Passo.ICONE.keySet());
            return nomi.toArray(new String[0]);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void costruisciGalleria() {
        try {
            String[] file = getAssets().list("disegni");
            Arrays.sort(file);
            List<View> coppia = new ArrayList<>();
            for (String f : file) {
                Grafica.Animazione a = Grafica.Animazione.leggi(getAssets().open("disegni/" + f));
                Passo.DISEGNI.put(nome(f), a);
                Anteprima miniatura = new Anteprima(this);
                miniatura.mostra(a);
                TextView t = new TextView(this);
                t.setText(nome(f));
                t.setGravity(android.view.Gravity.CENTER);
                t.setPadding(0, dp(4), 0, dp(4));
                LinearLayout q = colonna();
                q.setPadding(dp(6), dp(6), dp(6), dp(2));
                q.addView(miniatura);
                q.addView(t);
                q.setContentDescription(nome(f));
                q.setOnClickListener(w -> scegliDisegno(q, nome(f)));
                riquadri.add(q);
                coppia.add(q);
                if (riquadri.size() == 1) scegliDisegno(q, nome(f));
                if (coppia.size() == 2) {
                    schede[DISEGNI].addView(riga(coppia.toArray(new View[0])));
                    coppia.clear();
                }
            }
            if (!coppia.isEmpty()) schede[DISEGNI].addView(riga(coppia.get(0), new View(this)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void scegliDisegno(View riquadro, String nome) {
        nomeDisegno = nome;
        for (View r : riquadri) r.setBackgroundColor(r == riquadro ? 0xFF000000 | ACCENTO : 0);
        for (View r : riquadri) {
            ((TextView) ((LinearLayout) r).getChildAt(1)).setTextColor(r == riquadro ? 0xFF16181D : 0xFFE9EBEF);
        }
        programmaAnteprima();
    }

    private LinearLayout riga(View... viste) {
        LinearLayout r = new LinearLayout(this);
        for (View w : viste) r.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
        return r;
    }

    private Button bottone(String nome, Runnable azione) {
        Button b = new Button(this);
        b.setText(nome);
        b.setAllCaps(false);
        b.setOnClickListener(w -> azione.run());
        comandi.add(b);
        return b;
    }

    private static void tinta(Button b, int rgb) {
        b.setBackgroundTintList(ColorStateList.valueOf(0xFF000000 | rgb));
        b.setTextColor(Color.luminance(0xFF000000 | rgb) > 0.35f ? 0xFF16181D : Color.WHITE);
    }

    private Button bottoneColore(String nome, java.util.function.IntSupplier attuale, IntConsumer scegli) {
        Button b = new Button(this);
        b.setText(nome);
        b.setAllCaps(false);
        tinta(b, attuale.getAsInt());
        b.setOnClickListener(w -> {
            GridLayout g = new GridLayout(this);
            g.setColumnCount(4);
            g.setPadding(dp(16), dp(16), dp(16), dp(16));
            AlertDialog d = new AlertDialog.Builder(this).setTitle(nome).setView(g).create();
            for (int c : COLORI) {
                Button q = new Button(this);
                q.setContentDescription(String.format("#%06X", c));
                q.setBackgroundTintList(ColorStateList.valueOf(0xFF000000 | c));
                q.setOnClickListener(x -> {
                    scegli.accept(c);
                    tinta(b, c);
                    programmaAnteprima();
                    d.dismiss();
                });
                g.addView(q, dp(68), dp(60));
            }
            d.show();
        });
        return b;
    }

    private CheckBox casella(String nome) {
        CheckBox c = new CheckBox(this);
        c.setText(nome);
        c.setOnCheckedChangeListener((w, si) -> programmaAnteprima());
        return c;
    }

    private Spinner scelta(LinearLayout v, String nome, String[] voci, int iniziale) {
        TextView t = new TextView(this);
        t.setText(nome);
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, voci);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        s.setSelection(iniziale);
        s.setMinimumHeight(dp(48));
        s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View w, int i, long id) {
                programmaAnteprima();
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        LinearLayout r = new LinearLayout(this);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(s, new LinearLayout.LayoutParams(0, -2, 2));
        v.addView(r);
        return s;
    }

    private SeekBar cursore(LinearLayout v, String nome, int valore, IntConsumer muove, IntConsumer lascia) {
        TextView t = new TextView(this);
        t.setText(nome + ": " + valore);
        t.setPadding(0, dp(10), 0, 0);
        SeekBar s = new SeekBar(this);
        s.setMin(1);
        s.setMax(100);
        s.setProgress(valore);
        s.setPadding(dp(16), dp(10), dp(16), dp(10));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int n, boolean utente) {
                t.setText(nome + ": " + n);
                if (muove != null) muove.accept(n);
            }
            @Override public void onStartTrackingTouch(SeekBar b) {}
            @Override public void onStopTrackingTouch(SeekBar b) {
                if (lascia != null) lascia.accept(b.getProgress());
            }
        });
        if (lascia != null) comandi.add(s);
        v.addView(t);
        v.addView(s);
        return s;
    }

    // ------------------------------------------------------------- anteprima

    private Passo passoScritta() {
        return new Passo(new JSONObject(Map.of(
            "tipo", "scritta",
            "testo", testo.getText().toString(),
            "effetto", effetto.getSelectedItemPosition(),
            "carattere", carattere.getSelectedItemPosition(),
            "velocita", velocita.getProgress(),
            "colore", colore,
            "sfondo", sfondo,
            "arcobaleno", arcobaleno.isChecked(),
            "icona", icona.getSelectedItem(),
            "doppia", iconaDoppia.isChecked())));
    }

    private Passo passoOrologio() {
        return Passo.orologio(stileOrologio, ore24.isChecked(), mostraData.isChecked(), coloreOrologio);
    }

    /** Il contenuto della scheda aperta; null se la sequenza è vuota. */
    private Passo passoAttuale() {
        switch (scheda) {
            case DISEGNI: return Passo.disegno(nomeDisegno).su(suQuale());
            case OROLOGIO: return passoOrologio().su(suQuale());
            case SEQUENZA: return passi.isEmpty() ? null : passi.get(Math.min(passoInVista, passi.size() - 1));
            default: return passoScritta().su(suQuale());
        }
    }

    private void programmaAnteprima() {
        if (anteprima == null) return;
        anteprima.removeCallbacks(ridisegna);
        anteprima.postDelayed(ridisegna, 150);
    }

    private void aggiornaAnteprima() {
        if (scheda == VIDEOGIOCHI) {
            if (partita == null) {
                int[] m = muro.misura(suQuale());
                Gioco g = Gioco.crea(gioco, m[0], m[1], new java.util.Random());
                for (int i = 0; i < 30; i++) g.passo(50, 0);  // chi entra in scena è già al suo posto
                g.disegna();
                anteprima.mostra(Partita.immagine(g));
            }
            return;
        }
        if (scheda == PANNELLI) {
            anteprima.mostra(muro.numeri());
            return;
        }
        Passo p = passoAttuale();
        if (p == null) return;
        try {
            Grafica.Animazione a = p.anima(muro);
            anteprima.mostra(a);
            if (a.tagliata) stato.setText("La scritta è più larga del pannello: usa lo scorrimento");
        } catch (IllegalArgumentException e) {
            stato.setText(e.getMessage());
        }
    }

    // ---------------------------------------------------------------- azioni

    private void scrivi(String messaggio) {
        runOnUiThread(() -> stato.setText(messaggio));
    }

    /** Esegue un lavoro Bluetooth, chiedendo prima i permessi se mancano. */
    private void avvia(Lavoro lavoro) {
        for (String p : PERMESSI) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                inAttesa = lavoro;
                requestPermissions(PERMESSI, 1);
                return;
            }
        }
        inCorso++;
        for (View c : comandi) c.setEnabled(false);
        Pannello.CODA.execute(() -> {
            try {
                lavoro.esegui();
            } catch (Exception e) {
                scrivi("Errore: " + (e.getMessage() == null ? e.toString() : e.getMessage()));
            }
            runOnUiThread(() -> {
                if (--inCorso == 0) for (View c : comandi) c.setEnabled(true);
            });
        });
    }

    @Override public void onRequestPermissionsResult(int codice, String[] permessi, int[] esiti) {
        if (codice == 2) {  // senza notifiche la sequenza funziona lo stesso
            avviaOFermaSequenza();
            return;
        }
        Lavoro lavoro = inAttesa;
        inAttesa = null;
        boolean tutti = esiti.length > 0;
        for (int e : esiti) tutti &= e == PackageManager.PERMISSION_GRANTED;
        if (tutti && lavoro != null) avvia(lavoro);
        else stato.setText("Serve il permesso «Dispositivi nelle vicinanze» per usare il pannello");
    }

    /** Collega e poi esegue; la prima volta fa scegliere quali pannelli usare. */
    private void conPannello(Lavoro poi) {
        avvia(() -> {
            if (muro.quanti() == 0) {
                cercaEScegli(poi);
                return;
            }
            if (!muro.collegato()) {
                scrivi("Collegamento…");
                muro.collega();
                scrivi("Collegato");
                runOnUiThread(this::programmaAnteprima);
            }
            poi.esegui();
        });
    }

    @SuppressLint("MissingPermission")
    private void cercaEScegli(Lavoro poi) throws Exception {
        scrivi("Ricerca dei pannelli…");
        muro.disconnetti();  // un pannello collegato non si fa trovare
        List<String> trovati = new ArrayList<>();
        List<String> nomi = new ArrayList<>();
        for (BluetoothDevice d : muro.cerca(List.of())) {
            trovati.add(d.getAddress());
            nomi.add(d.getName() + "\n" + d.getAddress());
        }
        if (trovati.isEmpty()) {
            scrivi("Nessun pannello trovato: sono accesi? È chiusa l'app sul PC?");
        } else {
            runOnUiThread(() -> scegliPannelli(trovati, nomi, poi));
        }
    }

    private void scegliPannelli(List<String> trovati, List<String> nomi, Lavoro poi) {
        if (isFinishing()) return;
        List<String> noti = muro.indirizzi();
        boolean[] presi = new boolean[trovati.size()];
        for (int i = 0; i < presi.length; i++) {
            presi[i] = noti.contains(trovati.get(i)) || presi.length == 1;
        }
        stato.setText("Trovati: " + presi.length + ". Scegli quali usare");
        new AlertDialog.Builder(this).setTitle("Quali pannelli usare?")
            .setMultiChoiceItems(nomi.toArray(new String[0]), presi, (d, i, si) -> presi[i] = si)
            .setNegativeButton("Annulla", null)
            .setPositiveButton("Usa questi", (d, x) -> {
                List<String> scelti = new ArrayList<>();
                for (String n : noti) {  // chi c'era già tiene il suo posto
                    int i = trovati.indexOf(n);
                    if (i >= 0 && presi[i]) scelti.add(n);
                }
                for (int i = 0; i < presi.length; i++) {
                    if (presi[i] && !scelti.contains(trovati.get(i))) scelti.add(trovati.get(i));
                }
                if (scelti.isEmpty()) return;
                cambiaPannelli(scelti, scelti.size() == 1 ? Muro.UNO
                    : Math.max(Muro.AFFIANCATI, muro.disposizione()));
                conPannello(poi);
            }).show();
    }

    private void comando(byte[] messaggio, String fatto) {
        conPannello(() -> {
            muro.comando(messaggio);
            scrivi(fatto);
        });
    }

    private void invia() {
        if (scheda == SEQUENZA) {
            avviaOFermaSequenza();
            return;
        }
        if (scheda == VIDEOGIOCHI && partita != null) {
            fermaPartita();
            return;
        }
        if (Sequenza.attiva) Sequenza.ferma(this);  // altrimenti coprirebbe subito l'invio
        if (scheda == VIDEOGIOCHI) {
            conPannello(() -> runOnUiThread(() -> iniziaPartita(true)));
            return;
        }
        if (scheda == PANNELLI) {
            conPannello(() -> {
                muro.inviaImmagine(muro.numeri(), 0, (n, tot) -> {});
                scrivi("Ogni pannello mostra il suo numero");
            });
            return;
        }
        Passo p = passoAttuale();
        if (scheda == OROLOGIO) {
            memoria.edit().putInt("stile", stileOrologio).putBoolean("ore24", ore24.isChecked())
                .putBoolean("data", mostraData.isChecked())
                .putInt("coloreOrologio", coloreOrologio).apply();
            if (p.orologioEsteso(muro)) {
                conPannello(() -> Sequenza.avvia(getApplicationContext(), List.of(p)));
                return;
            }
        }
        conPannello(() -> {
            p.invia(muro, (n, tot) -> scrivi("Invio " + n + "/" + tot + "…"));
            scrivi("Inviato. " + p.nome());
        });
    }

    @Override protected void onStart() {
        super.onStart();
        visibile = true;
        aggiornaPulsante();
    }

    /** Uscendo dall'app il pannello torna libero per il PC, salvo sequenza in corso. */
    @Override protected void onStop() {
        super.onStop();
        visibile = false;
        fermaPartita();
        if (!Sequenza.attiva) Pannello.CODA.execute(muro::disconnetti);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        Sequenza.ascolto = null;
        suoni.chiudi();
    }
}
