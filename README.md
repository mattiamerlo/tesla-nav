# Tesla Nav

App Android per mandare con un tocco una destinazione alla Tesla.

- **Widget** con fino a 6 destinazioni preferite e il pulsante "Nuova destinazione", che apre Google Maps.
- **Da Google Maps**: luogo → Condividi → Tesla Nav. Puoi inviarlo, inviarlo e salvarlo, o solo salvarlo.
- **Invio**: tramite Home Assistant (`tesla_fleet.navigate_to_destination`). Se HA non risponde, l'app apre l'app Tesla, aspetta 4 s e poi le condivide l'indirizzo.
- **Viaggio**: arrivo, durata, traffico, distanza e batteria all'arrivo, letti dai sensori di HA. Un riepilogo compare in cima al widget.

- **Preferiti in un solo posto**: si sincronizzano con una lista to-do di Home Assistant (titolo = nome, descrizione = indirizzo). La lista di HA è la fonte principale; le modifiche fatte nell'app vengono riscritte su HA. Il widget si aggiorna all'apertura dell'app e circa ogni ora.

## Installazione
Ogni push su `main` compila l'APK con GitHub Actions e lo pubblica nella release **latest** (`TeslaNav.apk`). Le build sono firmate con la stessa chiave, quindi si installano una sopra l'altra.

## Configurazione
1. In HA crea un token: Profilo → Sicurezza → Token di accesso a lunga durata.
2. Nell'app: Impostazioni → URL (Nabu Casa) e token → **Prova connessione**.
3. **Rileva automaticamente auto ed entità**, controlla il risultato e premi **Salva**.
   Se un sensore manca o è `unavailable`, abilitalo nel dispositivo Tesla in HA.
