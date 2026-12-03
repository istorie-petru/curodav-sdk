/** The money rules, free of Android: what waits on the phone laid over what the server said, and the sums the screens show. */
package org.curodav.purse.data

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.Serializable
import org.curodav.sdk.Money
import org.curodav.sdk.MoneyAccount
import org.curodav.sdk.MoneyOverview

/** A change not yet on the server. `id` tells one from another; `problem` is why the server refused it. */
@Serializable
data class Op(val id: String, val kind: Kind, val money: Money, val problem: String = "") {
    @Serializable
    enum class Kind { Add, Change, Delete }
}

/** What the phone keeps: the server's last word, from `since` on. */
@Serializable
data class Kept(val overview: MoneyOverview = MoneyOverview(), val items: List<Money> = emptyList(), val since: String = "", val read: Long = 0)

object Ledger {
    /** The change a transaction makes to one account, as the server counts it. */
    fun effect(account: String, m: Money): Long = when {
        m.type == "income" && m.account_uid == account -> m.amount
        m.type == "expense" && m.account_uid == account -> -m.amount
        m.type == "transfer" && m.account_uid == account -> -m.amount
        m.type == "transfer" && m.to_account_uid == account -> m.amount
        else -> 0
    }

    /** The transactions as they will be once the waiting changes are in, newest first. Refused changes are left out. */
    fun items(kept: List<Money>, ops: List<Op>): List<Money> {
        val map = LinkedHashMap<String, Money>()
        kept.forEach { map[it.uid] = it }
        ops.filter { it.problem.isEmpty() }.forEach { op ->
            if (op.kind == Op.Kind.Delete) map.remove(op.money.uid) else map[op.money.uid] = op.money
        }
        return map.values.sortedWith(compareByDescending<Money> { it.date }.thenByDescending { it.created_at ?: "~" })
    }

    /** The server's balances, moved by what is still waiting. */
    fun accounts(kept: Kept, ops: List<Op>): List<MoneyAccount> {
        if (ops.none { it.problem.isEmpty() }) return kept.overview.accounts
        val after = items(kept.items, ops)
        return kept.overview.accounts.map { a -> a.copy(balance = a.balance + after.sumOf { effect(a.uid, it) } - kept.items.sumOf { effect(a.uid, it) }) }
    }

    data class Totals(val spent: Long = 0, val income: Long = 0)

    /** Spending and income per currency between two days; transfers are neither. */
    fun totals(items: List<Money>, accounts: List<MoneyAccount>, from: LocalDate, to: LocalDate): Map<String, Totals> {
        val currency = accounts.associate { it.uid to it.currency }
        return items.filter { it.type != "transfer" && it.date >= from.toString() && it.date <= to.toString() }
            .groupBy { currency[it.account_uid].orEmpty() }.filterKeys { it.isNotEmpty() }
            .mapValues { (_, list) -> Totals(list.filter { it.type == "expense" }.sumOf { it.amount }, list.filter { it.type == "income" }.sumOf { it.amount }) }
    }

    fun month(items: List<Money>, accounts: List<MoneyAccount>, month: YearMonth) = totals(items, accounts, month.atDay(1), month.atEndOfMonth())

    /** Spending by tag, largest first. A transaction counts once, under its first tag, so the parts add up to the whole. */
    fun byTag(items: List<Money>, accounts: List<MoneyAccount>, currency: String, from: LocalDate, to: LocalDate): List<Pair<String, Long>> {
        val mine = accounts.filter { it.currency == currency }.map { it.uid }.toSet()
        return items.filter { it.type == "expense" && it.account_uid in mine && it.date >= from.toString() && it.date <= to.toString() }
            .groupBy { it.tags.firstOrNull() ?: "Untagged" }.map { (tag, list) -> tag to list.sumOf { it.amount } }.sortedByDescending { it.second }
    }

    /** How many months the money outside credit cards covers at the usual spending, or null when more comes in than goes out. */
    fun runway(items: List<Money>, accounts: List<MoneyAccount>, currency: String, months: List<YearMonth>): Double? {
        val flow = months.map { month(items, accounts, it)[currency] ?: Totals() }
        val spent = flow.map { it.spent }.filter { it > 0 }
        val cash = accounts.filter { it.currency == currency && it.type != "credit_card" }.sumOf { it.balance }
        if (spent.isEmpty() || cash <= 0 || flow.sumOf { it.income - it.spent } >= 0) return null
        return Math.round(cash * 10.0 / spent.average()) / 10.0
    }

    /** The tags used the last time the same note was written. */
    fun tagsFor(items: List<Money>, note: String): List<String> {
        val wanted = note.trim()
        if (wanted.length < 2) return emptyList()
        return items.firstOrNull { it.description.trim().equals(wanted, true) && it.tags.isNotEmpty() }?.tags.orEmpty()
    }
}

object Amounts {
    /** "1,234.50"; the minus stays in front. */
    fun text(minor: Long): String {
        val sign = if (minor < 0) "-" else ""
        val n = Math.abs(minor)
        return sign + "%,d.%02d".format(java.util.Locale.ENGLISH, n / 100, n % 100)
    }

    /** What the keypad holds after one more key: digits, one dot, two decimals, nine digits before it. */
    fun key(typed: String, key: Char): String = when {
        key == '<' -> typed.dropLast(1)
        key == '.' -> if ('.' in typed) typed else typed.ifEmpty { "0" } + "."
        !key.isDigit() -> typed
        '.' in typed -> if (typed.substringAfter('.').length >= 2) typed else typed + key
        typed == "0" -> key.toString()
        typed.length >= 9 -> typed
        else -> typed + key
    }

    fun minor(typed: String): Long {
        val whole = typed.substringBefore('.').ifEmpty { "0" }.toLongOrNull() ?: return 0
        val cents = typed.substringAfter('.', "").padEnd(2, '0').take(2).toLongOrNull() ?: 0
        return whole * 100 + cents
    }

    /** The keypad text of a stored amount. */
    fun typed(minor: Long): String = if (minor % 100 == 0L) "${minor / 100}" else "%d.%02d".format(minor / 100, minor % 100)
}
