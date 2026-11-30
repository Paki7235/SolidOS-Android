package it.solidos.home

import android.provider.Settings

/**
 * Tutte le impostazioni di SolidOS, divise in sezioni (come nell'elenco scelto). Ogni voce ha una
 * spiegazione, un livello (0 Base, 1 Avanzato, 2 Esperto) e dove porta: una pagina di SolidOS
 * («solidos:…») o il pannello di Android che la gestisce davvero. Serve anche alla ricerca.
 */
data class Opzione(val nome: String, val spiegazione: String, val dove: String, val livello: Int = 0, val parole: String = "")
data class Sezione(val id: String, val nome: String, val sotto: String, val d: String, val voci: List<Opzione>)

object Catalogo {
    private const val INFO = Settings.ACTION_DEVICE_INFO_SETTINGS
    val sezioni = listOf(
        Sezione("account", "Account e dispositivo", "Solid ID, sincronia, dispositivi collegati",
            "M12 12a4 4 0 1 0 0-8a4 4 0 0 0 0 8z M4 21a8 8 0 0 1 16 0", listOf(
                Opzione("Solid ID", "Il tuo account: contatti, calendari, note e attività sincronizzati con il PC", "solidos:dispositivi", parole = "account cloud accesso"),
                Opzione("Dispositivi collegati", "PC, tablet e telefoni con il tuo Solid ID; togli quelli che non usi", "solidos:dispositivi", parole = "sessioni disconnessione remota"),
                Opzione("Altri account", "Email, aziendali e altri account di Android", Settings.ACTION_SYNC_SETTINGS, parole = "google email social sincronizzazione"),
                Opzione("Aggiungi un account", "Collega un altro account al telefono", Settings.ACTION_ADD_ACCOUNT, 1),
            )),
        Sezione("connessioni", "Connessioni", "Wi-Fi, Bluetooth, rete mobile, NFC",
            "M2 9a15 15 0 0 1 20 0 M5.5 12.5a10 10 0 0 1 13 0 M9 16a5 5 0 0 1 6 0 M12 19.5h.01", listOf(
                Opzione("Wi-Fi", "Reti, connessione automatica, reti salvate e nascoste", Settings.ACTION_WIFI_SETTINGS, parole = "wifi rete internet"),
                Opzione("Bluetooth", "Cuffie, auto, orologi e dispositivi associati", Settings.ACTION_BLUETOOTH_SETTINGS),
                Opzione("Rete mobile", "Dati mobili, 4G e 5G, operatore, roaming", Settings.ACTION_DATA_ROAMING_SETTINGS, parole = "sim dati roaming operatore 5g volte"),
                Opzione("SIM ed eSIM", "Gestione delle SIM e dell'eSIM", "android.settings.MANAGE_ALL_SIM_PROFILES_SETTINGS", 1),
                Opzione("Hotspot personale", "Condividi la connessione: nome, password, dispositivi collegati", "android.settings.TETHER_SETTINGS", parole = "hotspot condivisione"),
                Opzione("Modalità aereo", "Spegne tutte le connessioni senza fili", Settings.ACTION_AIRPLANE_MODE_SETTINGS),
                Opzione("NFC", "Lettura di tag e pagamenti contactless", Settings.ACTION_NFC_SETTINGS),
                Opzione("Pagamenti contactless", "L'app che paga quando avvicini il telefono al POS", Settings.ACTION_NFC_PAYMENT_SETTINGS, parole = "wallet pagare carta"),
                Opzione("Trasmissione dello schermo", "Mostra il telefono su TV e schermi", Settings.ACTION_CAST_SETTINGS, 1),
                Opzione("VPN", "Reti private virtuali", Settings.ACTION_VPN_SETTINGS, 1),
                Opzione("DNS privato e altre reti", "DNS privato, proxy e altre opzioni di rete", Settings.ACTION_WIRELESS_SETTINGS, 2),
                Opzione("Consumo dei dati", "Statistiche del traffico e limiti", "android.settings.DATA_USAGE_SETTINGS", 1),
                Opzione("Condivisione Vicina", "Manda file a PC e telefoni vicini", "solidos:vicina", parole = "nearby share"),
            )),
        Sezione("schermo", "Schermo e personalizzazione", "Luminosità, veste, sfondi, schermata di blocco",
            "M3 5h18v12H3z M8 21h8 M12 17v4", listOf(
                Opzione("Veste e sfondo", "Aurora, Prisma o Prisma Notte: colori, sfondo e pannelli di tutto il telefono", "solidos:aspetto", parole = "tema colori temi sfondo home"),
                Opzione("Schermata di blocco", "Orologio, colore, sfondo, widget e scorciatoie", "solidos:blocco", parole = "blocco orologio scorciatoie"),
                Opzione("Isola dinamica", "Chiamate, musica, timer, ricarica e notifiche in alto", "solidos:isola", parole = "isola dinamica notch pillola musica timer appunti"),
                Opzione("Luminosità e schermo", "Luminosità automatica, timeout, rotazione, frequenza", Settings.ACTION_DISPLAY_SETTINGS, parole = "luminosita timeout hz frequenza rotazione"),
                Opzione("Tema scuro", "Chiaro, scuro o automatico in base all'ora", "android.settings.DARK_THEME_SETTINGS"),
                Opzione("Luce notturna", "Filtro luce blu e temperatura dei colori", "android.settings.NIGHT_DISPLAY_SETTINGS", parole = "luce blu lettura occhi"),
                Opzione("Testo e dimensioni", "Grandezza del testo, grassetto, dimensione degli elementi", "android.settings.TEXT_READING_SETTINGS", parole = "font carattere grassetto"),
                Opzione("Schermo sempre acceso", "Ora e notifiche a schermo spento", "android.settings.LOCK_SCREEN_SETTINGS", 1, "always on display"),
                Opzione("Animazioni", "Velocità e riduzione delle animazioni", Settings.ACTION_ACCESSIBILITY_SETTINGS, 1),
            )),
        Sezione("suoni", "Suoni e vibrazione", "Volumi, suonerie, vibrazioni",
            "M4 9h4l5-4v14l-5-4H4z M16.5 9a4 4 0 0 1 0 6", listOf(
                Opzione("Volumi", "Suoneria, notifiche, sveglia, contenuti e chiamate", Settings.ACTION_SOUND_SETTINGS, parole = "volume"),
                Opzione("Suonerie e suoni", "Suoneria, suoni delle notifiche, della tastiera e di sistema", Settings.ACTION_SOUND_SETTINGS, parole = "suoneria tastiera"),
                Opzione("Vibrazione", "Intensità e tipo di vibrazione", "android.settings.VIBRATE_SETTINGS", 1),
                Opzione("Non disturbare", "Silenzia chiamate e notifiche, con le eccezioni che scegli", "android.settings.ZEN_MODE_SETTINGS", parole = "silenzioso concentrazione"),
                Opzione("Audio avanzato", "Audio mono, bilanciamento, sottotitoli", Settings.ACTION_ACCESSIBILITY_SETTINGS, 2, "equalizzatore mono"),
            )),
        Sezione("notifiche", "Notifiche", "Avvisi e notifiche delle app",
            "M6 16V11a6 6 0 0 1 12 0v5l2 2H4z M10 21h4", listOf(
                Opzione("Notifiche delle app", "Per ogni app: attive, silenziose, suoni e badge", "android.settings.ALL_APPS_NOTIFICATION_SETTINGS", parole = "badge app"),
                Opzione("Notifiche", "Sulla schermata di blocco, contenuti sensibili, a comparsa", "android.settings.NOTIFICATION_SETTINGS", parole = "blocco anteprima"),
                Opzione("Cronologia delle notifiche", "Le notifiche ricevute nelle ultime 24 ore", "android.settings.NOTIFICATION_HISTORY", 1),
                Opzione("Concentrazione", "Riduci le notifiche quando studi o lavori", "android.settings.ZEN_MODE_SETTINGS", parole = "focus"),
            )),
        Sezione("privacy", "Privacy e sicurezza", "Sblocco, autorizzazioni, protezione",
            "M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z", listOf(
                Opzione("Sblocco e codice", "PIN, password, sequenza, impronta e volto", Settings.ACTION_SECURITY_SETTINGS, parole = "pin password impronta volto biometria"),
                Opzione("Autorizzazioni delle app", "Fotocamera, microfono, posizione, contatti, foto e file", "android.intent.action.MANAGE_PERMISSIONS", parole = "permessi"),
                Opzione("Pannello della privacy", "Chi ha usato fotocamera, microfono e posizione", "android.intent.action.REVIEW_PERMISSION_USAGE", 1),
                Opzione("Privacy", "ID pubblicitario, tracciamento, contenuti sugli appunti", Settings.ACTION_PRIVACY_SETTINGS, 1, "pubblicità tracciamento"),
                Opzione("App sconosciute", "Quali app possono installarne altre", Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, 2),
                Opzione("Dov'è", "Trova il telefono, fallo suonare o bloccalo a distanza", "solidos:dispositivi", parole = "smarrito trova cancella remoto"),
                Opzione("Password e passkey", "Il gestore delle password e il riempimento automatico", "android.settings.REQUEST_SET_AUTOFILL_SERVICE", 1),
            )),
        Sezione("batteria", "Batteria", "Consumi e ricarica",
            "M3 8h15v8H3z M21 11v2", listOf(
                Opzione("Utilizzo della batteria", "Consumo per app, cronologia, autonomia stimata", Intent_POWER),
                Opzione("Risparmio energetico", "Allunga l'autonomia, anche in automatico", Settings.ACTION_BATTERY_SAVER_SETTINGS),
                Opzione("App in background", "Quali app possono lavorare in sottofondo", Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, 2),
            )),
        Sezione("memoria", "Memoria", "File e archiviazione",
            "M4 6h16v12H4z M4 10h16 M8 14h3", listOf(
                Opzione("Archiviazione", "Spazio libero e occupato da app, foto, video e documenti", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, parole = "spazio pulizia"),
                Opzione("Scheda di memoria", "Scheda SD e chiavette", Settings.ACTION_MEMORY_CARD_SETTINGS, 1),
                Opzione("Backup", "Backup automatico e ripristino", "android.settings.BACKUP_AND_RESET_SETTINGS", 1),
            )),
        Sezione("app", "Applicazioni", "Gestione delle app",
            "M4 4h7v7H4z M13 4h7v7h-7z M4 13h7v7H4z M13 13h7v7h-7z", listOf(
                Opzione("Tutte le app", "Autorizzazioni, memoria, dati, batteria, disinstallazione", Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS, parole = "disinstalla cache dati"),
                Opzione("App predefinite", "Browser, telefono, messaggi, Home", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
                Opzione("Accesso speciale", "Sopra le altre app, accesso all'utilizzo", Settings.ACTION_USAGE_ACCESS_SETTINGS, 2),
            )),
        Sezione("accessibilita", "Accessibilità", "Vista, udito, tocco",
            "M12 5a2 2 0 1 0 0-4a2 2 0 0 0 0 4z M4 8l8 2 8-2 M12 10v5l-3 6 M12 15l3 6", listOf(
                Opzione("Accessibilità", "Lettore dello schermo, ingrandimento, contrasto, colori, gesti", Settings.ACTION_ACCESSIBILITY_SETTINGS, parole = "talkback zoom daltonismo"),
                Opzione("Sottotitoli", "Sottotitoli automatici e trascrizione", Settings.ACTION_CAPTIONING_SETTINGS, 1),
            )),
        Sezione("benessere", "Benessere digitale", "Tempo di utilizzo e pause",
            "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z M12 7v5l3 2", listOf(
                Opzione("Tempo di utilizzo", "Ore al giorno e per app, limiti e pause", "android.settings.DIGITAL_WELLBEING_SETTINGS", parole = "limiti controllo parentale"),
            )),
        Sezione("intelligenti", "Funzioni intelligenti", "Assistente, voce, automazioni",
            "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z", listOf(
                Opzione("Assistente e voce", "Assistente, riconoscimento vocale, dettatura", Settings.ACTION_VOICE_INPUT_SETTINGS),
                Opzione("Tastiera", "Tastiere, correzione, suggerimenti, dizionario", Settings.ACTION_INPUT_METHOD_SETTINGS, parole = "correzione dizionario"),
                Opzione("Dizionario personale", "Le parole tue", Settings.ACTION_USER_DICTIONARY_SETTINGS, 2),
            )),
        Sezione("posizione", "Posizione", "GPS e servizi di localizzazione",
            "M12 21s-7-6-7-11a7 7 0 0 1 14 0c0 5-7 11-7 11z M12 8a2 2 0 1 0 0 4a2 2 0 0 0 0-4z", listOf(
                Opzione("Posizione", "GPS, precisione, Wi-Fi e Bluetooth per la posizione, app", Settings.ACTION_LOCATION_SOURCE_SETTINGS, parole = "gps"),
            )),
        Sezione("emergenze", "Emergenze", "SOS, contatti e informazioni mediche",
            "M12 3v10 M12 17v.01 M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z", listOf(
                Opzione("Emergenza SOS", "Chiamata SOS, contatti di emergenza, informazioni mediche", "android.settings.EMERGENCY_SETTINGS", parole = "sos medico"),
                Opzione("Avvisi di emergenza", "Allerte della protezione civile", "android.settings.WIRELESS_EMERGENCY_ALERTS", 1),
            )),
        Sezione("modalita", "Modalità e profili", "Concentrazione, ospiti, più utenti",
            "M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z", listOf(
                Opzione("Modalità", "Non disturbare, notte, lavoro, guida e programmazione", "android.settings.ZEN_MODE_SETTINGS", parole = "studio gioco guida notte"),
                Opzione("Più utenti e ospite", "Profili per altre persone e modalità ospite", "android.settings.USER_SETTINGS", 1),
            )),
        Sezione("sistema", "Sistema", "Aggiornamenti e informazioni",
            "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z M12 2v3 M12 19v3 M2 12h3 M19 12h3", listOf(
                Opzione("Aggiornamento software", "Nuova versione di SolidOS, note sulle versioni", "solidos:aggiornamenti", parole = "aggiorna versione"),
                Opzione("Aggiornamenti di sicurezza e di Android", "Aggiornamenti del sistema di base", "android.settings.SYSTEM_UPDATE_SETTINGS", 1),
                Opzione("Lingua e regione", "Lingue, regione, formati e unità", Settings.ACTION_LOCALE_SETTINGS, parole = "lingua formato"),
                Opzione("Data e ora", "Automatiche, fuso orario, 24 ore", Settings.ACTION_DATE_SETTINGS),
                Opzione("Gesti e navigazione", "Gesti o tre tasti, doppio tocco, una mano", "android.settings.GESTURE_SETTINGS", 1),
                Opzione("Informazioni sul telefono", "Nome, modello, numero di serie, versione", INFO, parole = "modello seriale"),
                Opzione("Ripristino", "Rete, preferenze delle app, impostazioni di fabbrica", "android.settings.BACKUP_AND_RESET_SETTINGS", 1, "reset fabbrica"),
                Opzione("Opzioni sviluppatore", "Debug USB, log, animazioni", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, 2, "debug"),
                Opzione("Livello delle impostazioni", "Base, Avanzato o Esperto: quante opzioni vedere", "solidos:livello", parole = "base avanzato esperto"),
            )),
        Sezione("assistenza", "Assistenza", "Aiuto e diagnostica",
            "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z M9.5 9a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .9-1 1.6V14 M12 17h.01", listOf(
                Opzione("Informazioni e diagnostica", "Stato del sistema, hardware e software", INFO),
                Opzione("Riepilogo di SolidOS", "Cosa fa SolidOS e come aggiornarlo", "solidos:aggiornamenti"),
                Opzione("Rapporto per l'assistenza", "Cosa manca e gli ultimi errori, da copiare e mandare", "solidos:rapporto", parole = "errori problemi bug rapporto diagnostica"),
            )),
    )

    fun cerca(testo: String, livello: Int): List<Pair<Sezione, Opzione>> {
        val t = testo.trim().lowercase()
        if (t.isEmpty()) return emptyList()
        return sezioni.flatMap { s -> s.voci.filter { it.livello <= livello }.map { s to it } }
            .filter { (s, o) -> listOf(o.nome, o.spiegazione, o.parole, s.nome).any { it.lowercase().contains(t) } }
    }
}

private const val Intent_POWER = android.content.Intent.ACTION_POWER_USAGE_SUMMARY
