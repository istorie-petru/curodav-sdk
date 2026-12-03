package org.curodav.sdk

import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Amounts are whole minor units (cents, bani). `type` of an account: cash, bank, savings, credit_card. */
@Serializable
data class MoneyAccount(val uid: String, val name: String = "", val short: String = "", val type: String = "bank", val currency: String = "", val balance: Long = 0, val opening_date: String = "")

/** `type`: expense, income or transfer; only a transfer has `to_account_uid`. */
@Serializable
data class Money(
    val uid: String, val date: String = "", val description: String = "", val account_uid: String = "", val to_account_uid: String? = null,
    val type: String = "expense", val amount: Long = 0, val tags: List<String> = emptyList(), val created_at: String? = null,
)

@Serializable
data class ScheduledMoney(
    val uid: String, val date: String? = null, val description: String = "", val account_uid: String = "", val to_account_uid: String? = null,
    val type: String = "expense", val amount: Long = 0, val tags: List<String> = emptyList(), val recurrence: String? = null, val task_title: String = "",
)

@Serializable
data class MoneyTag(val name: String, val color: String = "")

@Serializable
data class MoneyOverview(val currency: String = "", val today: String = "", val accounts: List<MoneyAccount> = emptyList(), val tags: List<MoneyTag> = emptyList(), val scheduled: List<ScheduledMoney> = emptyList())

@Serializable
private data class MoneyPage(val items: List<Money> = emptyList(), val next: Int? = null)

private fun io.ktor.client.request.HttpRequestBuilder.money(m: Money) {
    contentType(ContentType.Application.Json)
    setBody(buildJsonObject {
        put("uid", m.uid); put("date", m.date); put("type", m.type); put("amount", m.amount); put("account_uid", m.account_uid)
        if (m.to_account_uid != null) put("to_account_uid", m.to_account_uid)
        put("description", m.description); putJsonArray("tags") { m.tags.forEach { add(it) } }
    }.toString())
}

suspend fun CurodavClient.moneyOverview(): MoneyOverview = check(http.get(url("finance")) { authorize(this) }).body()

/** Every transaction dated `since` or later, newest first. */
suspend fun CurodavClient.money(since: String): List<Money> {
    val all = mutableListOf<Money>()
    var offset = 0
    for (i in 0 until 200) {
        val page: MoneyPage = check(http.get(url("finance/transactions")) { authorize(this); parameter("since", since); parameter("offset", offset) }).body()
        all += page.items
        offset = page.next ?: break
    }
    return all
}

/** Sending the same uid again changes nothing, so an add may be retried. */
suspend fun CurodavClient.addMoney(m: Money) { check(http.post(url("finance/transactions")) { authorize(this); money(m) }) }
suspend fun CurodavClient.changeMoney(m: Money) { check(http.put(url("finance/transactions/${m.uid}")) { authorize(this); money(m) }) }
suspend fun CurodavClient.deleteMoney(uid: String) { check(http.delete(url("finance/transactions/$uid")) { authorize(this) }) }

/** Makes a scheduled payment real; the date seen on it keeps it from being posted twice. */
suspend fun CurodavClient.postScheduled(row: ScheduledMoney) {
    check(http.post(url("finance/scheduled/${row.uid}/post")) {
        authorize(this); contentType(ContentType.Application.Json); setBody(buildJsonObject { put("date", row.date.orEmpty()) }.toString())
    })
}
