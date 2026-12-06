package org.curodav.mini.phone

import android.accounts.AbstractAccountAuthenticator
import android.accounts.Account
import android.accounts.AccountAuthenticatorResponse
import android.accounts.AccountManager
import android.app.Service
import android.content.AbstractThreadedSyncAdapter
import android.content.ContentProviderClient
import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SyncResult
import android.os.Bundle
import android.os.IBinder
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import org.curodav.sdk.ContactItem

/**
 * Curodav's own Android account. The contacts written here show in the Contacts and Phone apps (names on calls, on the watch) and are
 * never mixed into another account. Android's copy is read-only in spirit: edits made in Contacts are overwritten by the next read.
 */
object PhoneContacts {
    const val TYPE = "org.curodav.mini.contacts"
    const val NAME = "Curodav"
    val account = Account(NAME, TYPE)

    private fun Context.ensureAccount() {
        val manager = AccountManager.get(this)
        if (manager.getAccountsByType(TYPE).none { it.name == NAME }) manager.addAccountExplicitly(account, null, null)
        ContentResolver.setIsSyncable(account, ContactsContract.AUTHORITY, 0)
    }

    private fun syncAdapter(uri: android.net.Uri) = uri.buildUpon().appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(ContactsContract.RawContacts.ACCOUNT_NAME, NAME).appendQueryParameter(ContactsContract.RawContacts.ACCOUNT_TYPE, TYPE).build()

    /** Makes Android's copy equal to `contacts`: new ones are added, changed ones rewritten, gone ones removed. A photo is fetched by `photo` only for a contact that is written. */
    fun write(context: Context, contacts: List<ContactItem>, photo: (ContactItem) -> ByteArray? = { null }) {
        context.ensureAccount()
        val resolver = context.contentResolver
        val raws = syncAdapter(ContactsContract.RawContacts.CONTENT_URI)
        val held = HashMap<String, Pair<Long, String>>()
        resolver.query(raws, arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.SOURCE_ID, ContactsContract.RawContacts.SYNC1), null, null, null)?.use {
            while (it.moveToNext()) held[it.getString(1).orEmpty()] = it.getLong(0) to it.getString(2).orEmpty()
        }
        val wanted = contacts.associateBy { it.uid }
        val ops = ArrayList<ContentProviderOperation>()
        for ((uid, pair) in held) if (uid !in wanted) ops += ContentProviderOperation.newDelete(raws).withSelection("${ContactsContract.RawContacts._ID} = ?", arrayOf(pair.first.toString())).build()
        for (contact in contacts) {
            val stamp = contact.updated_at + "|" + contact.photo_version
            val old = held[contact.uid]
            if (old != null && old.second == stamp) continue
            if (old != null) ops += ContentProviderOperation.newDelete(raws).withSelection("${ContactsContract.RawContacts._ID} = ?", arrayOf(old.first.toString())).build()
            val at = ops.size
            ops += ContentProviderOperation.newInsert(raws).withValue(ContactsContract.RawContacts.ACCOUNT_NAME, NAME).withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, TYPE)
                .withValue(ContactsContract.RawContacts.SOURCE_ID, contact.uid).withValue(ContactsContract.RawContacts.SYNC1, stamp).build()
            rows(contact, if (contact.photo_version.isEmpty()) null else photo(contact)).forEach { ops += ContentProviderOperation.newInsert(syncAdapter(ContactsContract.Data.CONTENT_URI)).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, at).withValues(it).build() }
            if (ops.size > 300) { resolver.applyBatch(ContactsContract.AUTHORITY, ops); ops.clear() }
        }
        if (ops.isNotEmpty()) resolver.applyBatch(ContactsContract.AUTHORITY, ops)
        // Without this the contacts stay hidden as "ungrouped" in some Contacts apps.
        val settings = ContentValues().apply {
            put(ContactsContract.Settings.ACCOUNT_NAME, NAME); put(ContactsContract.Settings.ACCOUNT_TYPE, TYPE)
            put(ContactsContract.Settings.UNGROUPED_VISIBLE, 1); put(ContactsContract.Settings.SHOULD_SYNC, 0)
        }
        runCatching { resolver.insert(syncAdapter(ContactsContract.Settings.CONTENT_URI), settings) }
    }

    /** Takes everything Curodav wrote out of Android. */
    fun remove(context: Context) {
        runCatching { context.contentResolver.delete(syncAdapter(ContactsContract.RawContacts.CONTENT_URI), null, null) }
        runCatching { AccountManager.get(context).removeAccountExplicitly(account) }
    }

    private fun rows(c: ContactItem, photo: ByteArray?): List<ContentValues> {
        fun row(mime: String, block: ContentValues.() -> Unit) = ContentValues().apply { put(ContactsContract.Data.MIMETYPE, mime); block() }
        val out = ArrayList<ContentValues>()
        out += row(StructuredName.CONTENT_ITEM_TYPE) { put(StructuredName.DISPLAY_NAME, c.full_name); if (c.title.isNotBlank()) put(StructuredName.PREFIX, c.title) }
        if (c.pseudonym.isNotBlank()) out += row(Nickname.CONTENT_ITEM_TYPE) { put(Nickname.NAME, c.pseudonym); put(Nickname.TYPE, Nickname.TYPE_DEFAULT) }
        if (c.org.isNotBlank() || c.role.isNotBlank()) out += row(Organization.CONTENT_ITEM_TYPE) { put(Organization.COMPANY, c.org); put(Organization.TITLE, c.role); put(Organization.TYPE, Organization.TYPE_WORK) }
        c.phones.forEach { p -> out += row(Phone.CONTENT_ITEM_TYPE) { put(Phone.NUMBER, p.value); put(Phone.TYPE, Mapping.phoneKind(p.type)) } }
        c.emails.forEach { e -> out += row(Email.CONTENT_ITEM_TYPE) { put(Email.ADDRESS, e.value); put(Email.TYPE, Mapping.emailKind(e.type)) } }
        c.websites.forEach { w -> out += row(Website.CONTENT_ITEM_TYPE) { put(Website.URL, w.url); put(Website.TYPE, Website.TYPE_OTHER) } }
        c.addresses.forEach { a ->
            out += row(StructuredPostal.CONTENT_ITEM_TYPE) {
                put(StructuredPostal.STREET, a.street); put(StructuredPostal.POBOX, a.po_box); put(StructuredPostal.NEIGHBORHOOD, a.extended); put(StructuredPostal.CITY, a.city)
                put(StructuredPostal.REGION, a.region); put(StructuredPostal.POSTCODE, a.postal_code); put(StructuredPostal.COUNTRY, a.country); put(StructuredPostal.TYPE, Mapping.addressKind(a.type))
            }
        }
        Mapping.birthday(c.birthday)?.let { day -> out += row(Event.CONTENT_ITEM_TYPE) { put(Event.START_DATE, day); put(Event.TYPE, Event.TYPE_BIRTHDAY) } }
        if (c.notes.isNotBlank()) out += row(Note.CONTENT_ITEM_TYPE) { put(Note.NOTE, c.notes) }
        if (photo != null) out += row(Photo.CONTENT_ITEM_TYPE) { put(Photo.PHOTO, photo) }
        return out
    }
}

/** Android asks for an authenticator before it accepts an account type; ours takes no sign-in because the contacts are only written by the app. */
class CurodavAuthenticator(context: Context) : AbstractAccountAuthenticator(context) {
    private fun refuse() = Bundle().apply { putInt(AccountManager.KEY_ERROR_CODE, 1); putString(AccountManager.KEY_ERROR_MESSAGE, "Curodav contacts are set up in Curodav Mini") }
    override fun editProperties(response: AccountAuthenticatorResponse?, accountType: String?) = refuse()
    override fun addAccount(response: AccountAuthenticatorResponse?, accountType: String?, authTokenType: String?, requiredFeatures: Array<out String>?, options: Bundle?) = refuse()
    override fun confirmCredentials(response: AccountAuthenticatorResponse?, account: Account?, options: Bundle?) = Bundle().apply { putBoolean(AccountManager.KEY_BOOLEAN_RESULT, true) }
    override fun getAuthToken(response: AccountAuthenticatorResponse?, account: Account?, authTokenType: String?, options: Bundle?) = refuse()
    override fun getAuthTokenLabel(authTokenType: String?) = null
    override fun updateCredentials(response: AccountAuthenticatorResponse?, account: Account?, authTokenType: String?, options: Bundle?) = refuse()
    override fun hasFeatures(response: AccountAuthenticatorResponse?, account: Account?, features: Array<out String>?) = Bundle().apply { putBoolean(AccountManager.KEY_BOOLEAN_RESULT, false) }
}

class AuthenticatorService : Service() {
    private val authenticator by lazy { CurodavAuthenticator(this) }
    override fun onBind(intent: Intent?): IBinder? = authenticator.iBinder
}

/** Required by Android for the account to list contacts; it does nothing, the app writes them itself. */
class ContactsSyncService : Service() {
    private val adapter by lazy {
        object : AbstractThreadedSyncAdapter(this, false) {
            override fun onPerformSync(account: Account?, extras: Bundle?, authority: String?, provider: ContentProviderClient?, syncResult: SyncResult?) = Unit
        }
    }
    override fun onBind(intent: Intent?): IBinder? = adapter.syncAdapterBinder
}
