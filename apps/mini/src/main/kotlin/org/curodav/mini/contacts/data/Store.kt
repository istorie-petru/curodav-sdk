package org.curodav.mini.contacts.data

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.curodav.sdk.ContactAddress
import org.curodav.sdk.ContactEmail
import org.curodav.sdk.ContactItem
import org.curodav.sdk.ContactPhone
import org.curodav.sdk.ContactSite

/** A change to a contact that the server does not have yet. A `local-` uid is a contact only this phone knows. */
@Serializable
data class ContactOp(val id: String, val kind: String, val uid: String, val title: String = "", val fields: JsonObject = JsonObject(emptyMap()), val problem: String = "") {
    companion object { const val NEW = "new"; const val CHANGE = "change"; const val DELETE = "delete"; const val LOCAL = "local-" }
}

/** What was last read, with what waits to be sent; one file, so a read and a queue never disagree. */
@Serializable
data class ContactData(val items: List<ContactItem> = emptyList(), val ops: List<ContactOp> = emptyList(), val read: Long = 0)

class ContactFile(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    fun load(): ContactData = runCatching { json.decodeFromString(ContactData.serializer(), file.readText()) }.getOrDefault(ContactData())
    fun save(data: ContactData) {
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.writeText(json.encodeToString(ContactData.serializer(), data))
        part.renameTo(file)
    }
    fun clear() { file.delete() }
}

/** The pure rules: how changes join, how they show over what was read, and the server's field names. */
object ContactQueue {
    private fun JsonElement?.text() = (this as? JsonPrimitive)?.content

    /** Adds a change; a change to something that already waits joins it, and deleting what only the phone knows forgets it. */
    fun add(ops: List<ContactOp>, op: ContactOp): List<ContactOp> {
        val same = ops.indexOfLast { it.uid == op.uid && it.problem.isEmpty() }
        if (op.kind == ContactOp.DELETE) {
            val rest = ops.filter { it.uid != op.uid }
            return if (op.uid.startsWith(ContactOp.LOCAL)) rest else rest + op
        }
        if (same < 0) return ops + op
        val old = ops[same]
        return ops.toMutableList().also { it[same] = old.copy(fields = JsonObject(old.fields + op.fields), title = op.title.ifEmpty { old.title }) }
    }

    fun apply(contact: ContactItem, fields: JsonObject): ContactItem {
        fun text(name: String, old: String) = if (name in fields) fields[name].text().orEmpty() else old
        fun <T> list(name: String, old: List<T>, make: (JsonObject) -> T) =
            if (name in fields) (fields[name] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(make) } ?: old else old
        fun JsonObject.s(key: String) = this[key].text().orEmpty()
        return contact.copy(
            full_name = text("full_name", contact.full_name), pseudonym = text("pseudonym", contact.pseudonym), title = text("title", contact.title),
            role = text("role", contact.role), org = text("org", contact.org), birthday = text("birthday", contact.birthday), notes = text("notes", contact.notes),
            phones = list("phones", contact.phones) { ContactPhone(it.s("type"), it.s("value")) },
            emails = list("emails", contact.emails) { ContactEmail(it.s("type"), it.s("value")) },
            websites = list("websites", contact.websites) { ContactSite(it.s("type"), it.s("url")) },
            addresses = list("addresses", contact.addresses) { ContactAddress(it.s("type"), it.s("po_box"), it.s("extended"), it.s("street"), it.s("city"), it.s("region"), it.s("postal_code"), it.s("country")) },
        )
    }

    /** The list as the user should see it: the server's contacts with every waiting change applied, sorted by name. */
    fun overlay(server: List<ContactItem>, ops: List<ContactOp>): List<ContactItem> {
        val all = LinkedHashMap<String, ContactItem>()
        server.filter { !it.archived }.forEach { all[it.uid] = it }
        for (op in ops) when (op.kind) {
            ContactOp.NEW -> all[op.uid] = apply(ContactItem(op.uid), op.fields)
            ContactOp.CHANGE -> all[op.uid]?.let { all[op.uid] = apply(it, op.fields) }
            ContactOp.DELETE -> all.remove(op.uid)
        }
        return all.values.sortedBy { sortKey(it) }
    }

    fun sortKey(c: ContactItem) = c.full_name.lowercase().ifEmpty { "~" }

    /** The server's field object for a contact as the form holds it: every field, lists whole. */
    fun fields(c: ContactItem): JsonObject = buildJsonObject {
        put("full_name", c.full_name); put("pseudonym", c.pseudonym); put("title", c.title); put("role", c.role); put("org", c.org)
        put("birthday", c.birthday); put("notes", c.notes)
        put("phones", buildJsonArray { c.phones.filter { it.value.isNotBlank() }.forEach { add(buildJsonObject { put("type", it.type); put("value", it.value) }) } })
        put("emails", buildJsonArray { c.emails.filter { it.value.isNotBlank() }.forEach { add(buildJsonObject { put("type", it.type); put("value", it.value) }) } })
        put("websites", buildJsonArray { c.websites.filter { it.url.isNotBlank() }.forEach { add(buildJsonObject { put("type", it.type); put("url", it.url) }) } })
        put("addresses", buildJsonArray {
            c.addresses.filter { it.street.isNotBlank() || it.city.isNotBlank() || it.country.isNotBlank() || it.postal_code.isNotBlank() }.forEach {
                add(buildJsonObject { put("type", it.type); put("po_box", it.po_box); put("extended", it.extended); put("street", it.street); put("city", it.city)
                    put("region", it.region); put("postal_code", it.postal_code); put("country", it.country) })
            }
        })
    }

    /** Letters and the contacts under each, for the list; names that start with no letter go under "#". */
    fun grouped(list: List<ContactItem>): List<Pair<String, List<ContactItem>>> =
        list.groupBy { c -> c.full_name.firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar()?.toString() ?: "#" }.toList().sortedBy { if (it.first == "#") "￿" else it.first }

    fun search(list: List<ContactItem>, query: String): List<ContactItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return list
        val digits = q.filter { it.isDigit() }
        return list.filter { c ->
            listOf(c.full_name, c.pseudonym, c.org, c.role, c.title).any { it.lowercase().contains(q) } || c.emails.any { it.value.lowercase().contains(q) } ||
                (digits.length >= 3 && c.phones.any { p -> p.value.filter { it.isDigit() }.contains(digits) })
        }
    }
}
