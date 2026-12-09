package org.curodav.mini.phone

import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.ContactsContract

/**
 * The one Curodav account in Android, shared by the contacts and the calendar. Each part switches its own sync on and off; the account
 * goes only when neither part is on, so turning the contacts off never takes the calendar with it, and the other way round.
 */
object PhoneAccount {
    const val TYPE = "org.curodav.mini.contacts"
    const val NAME = "Curodav"
    val account = android.accounts.Account(NAME, TYPE)

    /** Which switch in Mini's settings keeps which part of the account. */
    private val switches = mapOf(ContactsContract.AUTHORITY to "contacts", CalendarContract.AUTHORITY to "calendar")

    /**
     * Makes the account and lets Android sync `authority` in the background every few hours, without opening the app. The account must
     * exist before anything is written into it, or the provider drops the rows as belonging to nobody.
     */
    fun ensure(context: Context, authority: String) {
        val manager = AccountManager.get(context)
        if (manager.getAccountsByType(TYPE).none { it.name == NAME } && !manager.addAccountExplicitly(account, null, null) && manager.getAccountsByType(TYPE).none { it.name == NAME })
            throw IllegalStateException("Android did not make the Curodav account; is another Curodav Mini installed?")
        ContentResolver.setIsSyncable(account, authority, 1)
        ContentResolver.setSyncAutomatically(account, authority, true)
        ContentResolver.addPeriodicSync(account, authority, Bundle.EMPTY, 6 * 60 * 60L)
    }

    /** Stops syncing `authority`, and removes the account once no part of Mini uses it. Read the switches after they were saved. */
    fun release(context: Context, authority: String) {
        runCatching {
            ContentResolver.removePeriodicSync(account, authority, Bundle.EMPTY)
            ContentResolver.setSyncAutomatically(account, authority, false)
            ContentResolver.setIsSyncable(account, authority, 0)
        }
        val prefs = context.getSharedPreferences("settings_phone", Context.MODE_PRIVATE)
        if (switches.values.none { prefs.getBoolean(it, false) }) runCatching { AccountManager.get(context).removeAccountExplicitly(account) }
    }

    /** Asks Android to sync `authority` now, as the user's own "Sync now" does. */
    fun syncNow(authority: String) {
        runCatching {
            ContentResolver.requestSync(account, authority, Bundle().apply { putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true); putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true) })
        }
    }
}
