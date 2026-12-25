package it.ledpanel;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Collegamento Bluetooth LE con un singolo pannello. Metodi bloccanti: un thread alla volta, non quello grafico. */
@SuppressLint("MissingPermission")  // i permessi li chiede MainActivity prima di ogni azione
final class Pannello {
    interface Avanzamento {
        void passo(int fatto, int totale);
    }

    /** Punto d'incontro fra più pannelli che devono partire insieme. */
    interface Ritrovo {
        void aspetta() throws IOException, InterruptedException;
    }

    private static final UUID SCRITTURA = UUID.fromString("0000fa02-0000-1000-8000-00805f9b34fb");
    private static final UUID NOTIFICA = UUID.fromString("0000fa03-0000-1000-8000-00805f9b34fb");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final int CONNESSO = 0, SERVIZI = 1, MTU = 2, DESCRITTORE = 3, SCRITTO = 4;

    /** Tutte le operazioni Bluetooth passano da qui, una alla volta. */
    static final ExecutorService CODA = Executors.newSingleThreadExecutor();

    final String indirizzo;
    private final Context contesto;
    /** Esiti delle operazioni: {tipo, stato, valore}. */
    private final LinkedBlockingQueue<int[]> esiti = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<byte[]> notifiche = new LinkedBlockingQueue<>();
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic scrittura;
    private volatile boolean connesso;
    private int blocco;
    int larg = 64, alt = 16;

    Pannello(Context contesto, String indirizzo) {
        this.contesto = contesto;
        this.indirizzo = indirizzo;
    }

    private static BluetoothAdapter adattatore(Context contesto) throws IOException {
        BluetoothAdapter a = contesto.getSystemService(BluetoothManager.class).getAdapter();
        if (a == null || !a.isEnabled()) throw new IOException("Accendi il Bluetooth del telefono");
        return a;
    }

    /** Cerca i pannelli; si ferma appena ha trovato tutti quelli voluti. */
    static List<BluetoothDevice> cerca(Context contesto, Collection<String> voluti)
            throws IOException, InterruptedException {
        BluetoothLeScanner scanner = adattatore(contesto).getBluetoothLeScanner();
        if (scanner == null) throw new IOException("Accendi il Bluetooth del telefono");
        Map<String, BluetoothDevice> trovati = new ConcurrentHashMap<>();
        CountDownLatch basta = new CountDownLatch(1);
        int[] errore = {0};
        ScanCallback ascolto = new ScanCallback() {
            @Override public void onScanResult(int tipo, ScanResult r) {
                String nome = r.getScanRecord() == null ? null : r.getScanRecord().getDeviceName();
                if (nome == null) nome = r.getDevice().getName();
                if (nome == null || !nome.startsWith("LED_BLE_")) return;
                trovati.put(r.getDevice().getAddress(), r.getDevice());
                if (!voluti.isEmpty() && trovati.keySet().containsAll(voluti)) basta.countDown();
            }

            @Override public void onScanFailed(int codice) {
                errore[0] = codice;
                basta.countDown();
            }
        };
        scanner.startScan(null, new ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), ascolto);
        try {
            basta.await(6, TimeUnit.SECONDS);
        } finally {
            scanner.stopScan(ascolto);
        }
        if (errore[0] != 0) throw new IOException("Ricerca Bluetooth fallita (" + errore[0] + ")");
        return new ArrayList<>(trovati.values());
    }

    boolean collegato() {
        return gatt != null && connesso;
    }

    void connetti(BluetoothDevice dispositivo) throws IOException, InterruptedException {
        disconnetti();
        adattatore(contesto);
        esiti.clear();
        notifiche.clear();
        try {
            gatt = dispositivo.connectGatt(contesto, false, new Ascolto(), BluetoothDevice.TRANSPORT_LE);
            aspetta(CONNESSO, 20);
            connesso = true;
            gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
            avviata(gatt.requestMtu(517));
            blocco = Math.max(20, Math.min(244, aspetta(MTU, 10) - 3));
            avviata(gatt.discoverServices());
            aspetta(SERVIZI, 15);
            BluetoothGattCharacteristic notifica = null;
            for (BluetoothGattService s : gatt.getServices()) {
                if (s.getCharacteristic(SCRITTURA) != null) scrittura = s.getCharacteristic(SCRITTURA);
                if (s.getCharacteristic(NOTIFICA) != null) notifica = s.getCharacteristic(NOTIFICA);
            }
            BluetoothGattDescriptor d = notifica == null ? null : notifica.getDescriptor(CCCD);
            if (scrittura == null || d == null) {
                throw new IOException("Questo dispositivo usa un protocollo diverso");
            }
            avviata(gatt.setCharacteristicNotification(notifica, true));
            avviata(gatt.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                == BluetoothStatusCodes.SUCCESS);
            aspetta(DESCRITTORE, 10);
            leggiInfo();
        } catch (IOException | InterruptedException | RuntimeException e) {
            disconnetti();
            throw e;
        }
    }

    private void leggiInfo() throws IOException, InterruptedException {
        Calendar ora = Calendar.getInstance();
        scrivi(Protocollo.info(ora.get(Calendar.HOUR_OF_DAY), ora.get(Calendar.MINUTE),
            ora.get(Calendar.SECOND)));
        long fine = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        byte[] r;
        while ((r = notifiche.poll(fine - System.nanoTime(), TimeUnit.NANOSECONDS)) != null) {
            if (r.length >= 5 && r[2] == 1 && r[3] == (byte) 0x80) {
                int[] dim = Protocollo.dimensione(r[4] & 0xFF);
                if (dim == null) throw new IOException("Modello sconosciuto: " + (r[4] & 0xFF));
                larg = dim[0];
                alt = dim[1];
                return;
            }
        }
        throw new IOException("Il pannello non risponde");
    }

    void disconnetti() {
        connesso = false;
        scrittura = null;
        if (gatt != null) {
            gatt.disconnect();
            gatt.close();
            gatt = null;
        }
    }

    private static void avviata(boolean ok) throws IOException {
        if (!ok) throw new IOException("Operazione Bluetooth rifiutata dal telefono");
    }

    private int aspetta(int tipo, int secondi) throws IOException, InterruptedException {
        long fine = System.nanoTime() + TimeUnit.SECONDS.toNanos(secondi);
        int[] e;
        while ((e = esiti.poll(fine - System.nanoTime(), TimeUnit.NANOSECONDS)) != null) {
            if (e[0] == CONNESSO && e[2] != BluetoothProfile.STATE_CONNECTED) {
                throw new IOException("Collegamento interrotto (" + e[1] + ")");
            }
            if (e[0] == tipo) {
                if (e[1] != BluetoothGatt.GATT_SUCCESS) {
                    throw new IOException("Errore Bluetooth " + e[1]);
                }
                return e[2];
            }
        }
        throw new IOException("Il pannello non risponde: è acceso e libero da altre app?");
    }

    private void scrivi(byte[] messaggio) throws IOException, InterruptedException {
        scrivi(messaggio, null);
    }

    private void scrivi(byte[] messaggio, Ritrovo via) throws IOException, InterruptedException {
        if (!collegato()) throw new IOException("Pannello non collegato");
        for (int i = 0; i < messaggio.length; i += blocco) {
            byte[] parte = Arrays.copyOfRange(messaggio, i, Math.min(messaggio.length, i + blocco));
            if (via != null && i + blocco >= messaggio.length) via.aspetta();
            avviata(gatt.writeCharacteristic(scrittura, parte,
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS);
            aspetta(SCRITTO, 8);
        }
    }

    /** Aspetta la conferma; con soloFine accetta soltanto quella conclusiva (3). */
    private int conferma(boolean soloFine) throws IOException, InterruptedException {
        long fine = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        byte[] r;
        while ((r = notifiche.poll(fine - System.nanoTime(), TimeUnit.NANOSECONDS)) != null) {
            if (r.length == 5 && r[0] == 5
                && (r[4] == 3 || !soloFine && (r[4] == 0 || r[4] == 1))) return r[4];
        }
        throw new IOException("Il pannello non ha confermato");
    }

    /** Regola l'ora del pannello su quella del telefono e mostra l'orologio. */
    void orologio(int stile, boolean ore24, boolean data) throws IOException, InterruptedException {
        notifiche.clear();
        leggiInfo();  // la richiesta di informazioni porta con sé l'ora attuale
        Calendar c = Calendar.getInstance();
        comando(Protocollo.orologio(stile, ore24, data, c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
            (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1));
    }

    int comando(byte[] messaggio) throws IOException, InterruptedException {
        return comando(messaggio, null);
    }

    private int comando(byte[] messaggio, Ritrovo via) throws IOException, InterruptedException {
        notifiche.clear();
        scrivi(messaggio, via);
        return conferma(false);
    }

    /**
     * L'animazione parte quando arriva l'ultimo pacchetto. I pannelli si aspettano due volte: prima
     * dell'ultimo messaggio, perché a metà messaggio un'attesa lunga fa fallire l'invio, e poi
     * prima dell'ultimo pacchetto, per partire insieme.
     */
    void inviaImmagine(byte[] dati, Avanzamento avanzamento, Ritrovo via)
            throws IOException, InterruptedException {
        List<byte[]> messaggi = Protocollo.finestre(dati);
        int ultima = 0;
        for (int i = 0; i < messaggi.size(); i++) {
            boolean finale = i == messaggi.size() - 1;
            if (finale) via.aspetta();
            ultima = comando(messaggi.get(i), finale ? via : null);
            avanzamento.passo(i + 1, messaggi.size());
        }
        if (ultima != 3) conferma(true);
    }

    private final class Ascolto extends BluetoothGattCallback {
        @Override public void onConnectionStateChange(BluetoothGatt g, int stato, int nuovo) {
            if (nuovo != BluetoothProfile.STATE_CONNECTED) connesso = false;
            esiti.add(new int[] {CONNESSO, stato, nuovo});
        }

        @Override public void onMtuChanged(BluetoothGatt g, int mtu, int stato) {
            esiti.add(new int[] {MTU, stato, mtu});
        }

        @Override public void onServicesDiscovered(BluetoothGatt g, int stato) {
            esiti.add(new int[] {SERVIZI, stato, 0});
        }

        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int stato) {
            esiti.add(new int[] {DESCRITTORE, stato, 0});
        }

        @Override public void onCharacteristicWrite(
                BluetoothGatt g, BluetoothGattCharacteristic c, int stato) {
            esiti.add(new int[] {SCRITTO, stato, 0});
        }

        @Override public void onCharacteristicChanged(
                BluetoothGatt g, BluetoothGattCharacteristic c, byte[] valore) {
            notifiche.add(valore);
        }
    }
}
