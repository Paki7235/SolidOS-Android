package it.solidos.home

import android.accounts.AbstractAccountAuthenticator
import android.accounts.Account
import android.accounts.AccountAuthenticatorResponse
import android.accounts.AccountManager
import android.app.Service
import android.content.AbstractThreadedSyncAdapter
import android.content.ContentProviderClient
import android.content.Context
import android.content.Intent
import android.content.SyncResult
import android.os.Bundle
import android.os.IBinder

/** Il Solid ID come account di Android (Impostazioni › Account), come Google. */
class Autenticatore(private val ctx: Context) : AbstractAccountAuthenticator(ctx) {
    override fun addAccount(r: AccountAuthenticatorResponse?, tipo: String?, token: String?, f: Array<out String>?, o: Bundle?): Bundle =
        Bundle().apply { putParcelable(AccountManager.KEY_INTENT, Intent(ctx, Impostazioni::class.java).putExtra("pagina", "dispositivi")) }
    override fun editProperties(r: AccountAuthenticatorResponse?, t: String?): Bundle? = null
    override fun confirmCredentials(r: AccountAuthenticatorResponse?, a: Account?, o: Bundle?): Bundle? = null
    override fun getAuthToken(r: AccountAuthenticatorResponse?, a: Account?, t: String?, o: Bundle?): Bundle? = null
    override fun getAuthTokenLabel(t: String?): String = "Solid ID"
    override fun updateCredentials(r: AccountAuthenticatorResponse?, a: Account?, t: String?, o: Bundle?): Bundle? = null
    override fun hasFeatures(r: AccountAuthenticatorResponse?, a: Account?, f: Array<out String>?): Bundle = Bundle().apply { putBoolean(AccountManager.KEY_BOOLEAN_RESULT, false) }
    override fun getAccountRemovalAllowed(r: AccountAuthenticatorResponse?, a: Account?): Bundle {
        SolidId(ctx).esci()
        return Bundle().apply { putBoolean(AccountManager.KEY_BOOLEAN_RESULT, true) }
    }
}

class AutenticatoreServizio : Service() {
    private val a by lazy { Autenticatore(this) }
    override fun onBind(intent: Intent?): IBinder? = a.iBinder
}

/** Android chiama la sincronia da solo (ogni 15 minuti, e quando si cambia un contatto o un evento). */
class Adattatore(ctx: Context) : AbstractThreadedSyncAdapter(ctx, true) {
    override fun onPerformSync(account: Account, extras: Bundle, autorita: String, client: ContentProviderClient, esito: SyncResult) {
        runCatching { Sincronia.sincronizza(context) }.onFailure { esito.stats.numIoExceptions++ }
    }
}

class SincroniaServizio : Service() {
    private val a by lazy { Adattatore(applicationContext) }
    override fun onBind(intent: Intent?): IBinder? = a.syncAdapterBinder
}
class SincroniaCalendarioServizio : Service() {
    private val a by lazy { Adattatore(applicationContext) }
    override fun onBind(intent: Intent?): IBinder? = a.syncAdapterBinder
}
