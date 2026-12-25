# ACT1033-h4ck3d

App Android per comandare via Bluetooth i pannelli LED **ACT1033** da 64x16 (quelli che si presentano come `LED_BLE_…`), senza l'app del produttore. Funziona senza Internet: l'app non ne chiede nemmeno il permesso.

![La scheda Videogiochi](immagini/giochi.png)

## Cosa fa

- **Scritte** fisse, scorrevoli o lampeggianti, con colori, caratteri, disegnini e preset da creare e cancellare.
- **Disegni** animati e **orologio** con la data.
- **Sequenze** di contenuti, anche a schermo spento.
- **Più pannelli come uno schermo solo**, affiancati o sovrapposti.
- **Videogiochi** con comandi e suoni sul telefono: Snake, Caccia ai bulloni, Zanzare!, Need for Forks: Panel Edition e Spaccacasse. Il campo di gioco si adatta ai pannelli.

## Installazione

Serve Android 13 o successivo. Scarica `PannelloLED.apk` sul telefono, aprilo e consenti l'installazione. Al primo invio l'app cerca i pannelli accesi e chiede quali usare. Un pannello accetta un solo collegamento alla volta: chiudi le altre app che lo usano.

## Compilazione

Servono JDK 17, Python 3 e l'SDK Android (piattaforma 36, build-tools 36.0.0). Niente Gradle né librerie esterne.

```sh
ANDROID_HOME=~/Android/Sdk JAVA_HOME=/percorso/jdk-17 sh costruisci.sh
```

La prima volta lo script crea una chiave di firma `chiave.jks`: conservala e non pubblicarla. Un'app firmata con una chiave diversa non si installa sopra quella già presente: va prima disinstallata.

## Com'è fatto

| File in `src/it/ledpanel` | Compito |
| --- | --- |
| `Protocollo.java` | Messaggi per il pannello, PNG e GIF |
| `Pannello.java` | Collegamento Bluetooth LE con un pannello |
| `Muro.java` | Più pannelli come uno schermo solo |
| `Grafica.java`, `Passo.java`, `Sequenza.java` | Scritte, contenuti e rotazione |
| `Gioco.java`, `Partita.java`, `Suoni.java` | Base dei videogiochi, invio e suoni |
| `MainActivity.java` | Interfaccia |

## Licenza

Copyright (C) 2026 danielecorte. Software libero, distribuito con licenza **GNU GPL versione 3 o successiva** (file `LICENSE`): puoi usarlo, studiarlo, modificarlo e ridistribuirlo, purché chi lo ridistribuisce dia anche il codice sorgente con la stessa licenza. Nessuna garanzia.

## Note

Progetto indipendente, non legato al produttore dei pannelli. I loghi nei preset restano dei rispettivi proprietari. Il carattere Barlow Condensed è distribuito con licenza SIL Open Font License (`assets/OFL.txt`).

[www.needforforks.com](https://www.needforforks.com)
