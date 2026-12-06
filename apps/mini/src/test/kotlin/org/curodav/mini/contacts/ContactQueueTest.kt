package org.curodav.mini.contacts

import java.io.File
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.curodav.mini.contacts.data.ContactData
import org.curodav.mini.contacts.data.ContactFile
import org.curodav.mini.contacts.data.ContactOp
import org.curodav.mini.contacts.data.ContactQueue
import org.curodav.sdk.ContactItem
import org.curodav.sdk.ContactPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactQueueTest {
    private fun fields(vararg pairs: Pair<String, String>) = JsonObject(pairs.associate { it.first to JsonPrimitive(it.second) })

    @Test fun waitingChangesShowOverTheServersList() {
        val server = listOf(ContactItem("a", "Bea"), ContactItem("c", "Cal"), ContactItem("z", "Old", archived = true))
        val ops = listOf(
            ContactOp("1", ContactOp.NEW, "local-1", fields = fields("full_name" to "Abe")),
            ContactOp("2", ContactOp.CHANGE, "c", fields = fields("role" to "Chef")),
            ContactOp("3", ContactOp.DELETE, "a"),
        )
        val shown = ContactQueue.overlay(server, ops)
        assertEquals(listOf("Abe", "Cal"), shown.map { it.full_name })
        assertEquals("Chef", shown[1].role)
    }

    @Test fun changesToTheSameContactJoin() {
        val one = ContactQueue.add(emptyList(), ContactOp("1", ContactOp.CHANGE, "a", fields = fields("role" to "x")))
        val two = ContactQueue.add(one, ContactOp("2", ContactOp.CHANGE, "a", fields = fields("org" to "y")))
        assertEquals(1, two.size)
        assertEquals(setOf("role", "org"), two[0].fields.keys)
    }

    @Test fun deletingWhatOnlyThePhoneKnowsForgetsIt() {
        val ops = ContactQueue.add(emptyList(), ContactOp("1", ContactOp.NEW, "local-1", fields = fields("full_name" to "X")))
        assertTrue(ContactQueue.add(ops, ContactOp("2", ContactOp.DELETE, "local-1")).isEmpty())
        assertEquals(2, ContactQueue.add(ops, ContactOp("2", ContactOp.DELETE, "srv")).size)
    }

    @Test fun formFieldsDropBlankRowsAndRoundTrip() {
        val c = ContactItem("a", "Ada", phones = listOf(ContactPhone("Mobile", "+40 700 111 222"), ContactPhone("Home", " ")))
        val sent = ContactQueue.fields(c)
        assertEquals(1, (sent["phones"] as kotlinx.serialization.json.JsonArray).size)
        assertEquals("+40 700 111 222", ContactQueue.apply(ContactItem("a"), sent).phones.single().value)
    }

    @Test fun listGroupsByLetterAndSearchesNamesAndNumbers() {
        val list = listOf(ContactItem("1", "Ana", phones = listOf(ContactPhone("Mobile", "+40 700-111-222"))), ContactItem("2", "Bob"), ContactItem("3", "7-Eleven"))
        assertEquals(listOf("A", "B", "#"), ContactQueue.grouped(list).map { it.first })
        assertEquals(listOf("1"), ContactQueue.search(list, "700111").map { it.uid })
        assertEquals(listOf("2"), ContactQueue.search(list, "bo").map { it.uid })
    }

    @Test fun fileKeepsDataAndQueueTogether() {
        val file = ContactFile(File.createTempFile("contacts", ".json").also { it.delete() })
        file.save(ContactData(listOf(ContactItem("a", "Ada")), listOf(ContactOp("1", ContactOp.DELETE, "a")), 5))
        val back = file.load()
        assertEquals("Ada", back.items.single().full_name)
        assertEquals("1", back.ops.single().id)
    }
}
