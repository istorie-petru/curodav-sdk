/** Purse Receipts: the year (or month) in money as a keepsake PDF, counted on the phone from the entries it keeps. */
package org.curodav.purse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import org.curodav.design.CurodavWrappedScreen
import org.curodav.design.WrapChart
import org.curodav.design.WrapFigure
import org.curodav.design.WrapMoment
import org.curodav.design.WrapRow
import org.curodav.design.Wrapped
import org.curodav.purse.data.Amounts
import org.curodav.purse.data.Ledger
import org.curodav.purse.data.PurseState

@Composable
fun PurseReview(state: PurseState, close: () -> Unit) {
    var period by rememberSaveable { mutableStateOf("year") }
    val today = LocalDate.now()
    val month = today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val wrapped = remember(state.kept, state.ops, period) {
        purseWrapped(state, if (period == "year") today.withDayOfYear(1) else today.withDayOfMonth(1), today, if (period == "year") "${today.year}" else month, period == "year")
    }
    CurodavWrappedScreen("Purse Receipts", listOf("year" to "${today.year}", "month" to month), period, { period = it }, wrapped, true, close)
}

/** Whole units, for the large figures. */
private fun round(minor: Long) = "%,d".format(Locale.ENGLISH, (minor + 50) / 100)

/** Only the main currency is told, since amounts of different currencies are never added. */
private fun purseWrapped(state: PurseState, from: LocalDate, today: LocalDate, period: String, byMonth: Boolean): Wrapped? {
    val accounts = state.accounts
    val inside = state.items.filter { it.date >= from.toString() && it.date <= today.toString() && it.type != "transfer" }
    val currency = state.kept.overview.currency.takeIf { c -> inside.any { m -> accounts.any { it.uid == m.account_uid && it.currency == c } } }
        ?: accounts.firstOrNull { a -> inside.any { it.account_uid == a.uid } }?.currency ?: return null
    val mine = accounts.filter { it.currency == currency }.map { it.uid }.toSet()
    val list = inside.filter { it.account_uid in mine }
    val spent = list.filter { it.type == "expense" }
    val total = Ledger.totals(list, accounts, from, today)[currency] ?: Ledger.Totals()
    if (spent.isEmpty() && total.income == 0L) return null
    fun money(v: Long) = "${Amounts.text(v)} $currency"
    fun count(v: Int, one: String) = if (v == 1) "1 $one" else "$v ${one}s"
    val tags = Ledger.byTag(list, accounts, currency, from, today)
    val places = spent.filter { it.description.isNotBlank() }.groupBy { it.description.trim().lowercase() }
        .map { e -> Triple(e.value.first().description.trim(), e.value.size, e.value.sumOf { it.amount }) }.sortedByDescending { it.third }
    val months = spent.groupBy { it.date.substring(5, 7).toInt() }.mapValues { e -> e.value.sumOf { it.amount } }.entries.sortedByDescending { it.value }
    fun month(m: Int) = Month.of(m).getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val biggest = spent.maxByOrNull { it.amount }
    val saved = total.income - total.spent
    val first = tags.firstOrNull()?.first.orEmpty().lowercase()
    val (persona, why) = when {
        total.income > 0 && saved * 5 >= total.income -> "The Squirrel" to "You kept ${saved * 100 / total.income}% of what came in. Winter does not scare you."
        total.income > 0 && saved < 0 -> "The Big Spender" to "More went out than came in. The economy thanks you."
        first in setOf("food", "groceries", "restaurants", "mancare", "mâncare") -> "The Gourmet" to "Food tops your bill. A refined palate, or a hungry one."
        first in setOf("home", "rent", "house", "casa", "casă", "chirie") -> "The Homebody" to "Home is where most of the money is."
        else -> "The Bookkeeper" to "Every leu accounted for. Auditors would weep with joy."
    }
    val days = ChronoUnit.DAYS.between(from, today) + 1
    return Wrapped(
        product = "Purse Receipts", period = period, color = 0xFF00594F.toInt(),
        headline = WrapFigure(round(total.spent), "$currency that left your pocket"), persona = persona, personaLine = why,
        numbersTitle = "The Damage",
        figures = listOf(
            WrapFigure("${spent.size}", "times you paid up"),
            WrapFigure(round(total.income), "$currency that came in"),
            WrapFigure(round(Math.abs(saved)), if (saved >= 0) "$currency that stayed with you" else "$currency over what came in"),
            WrapFigure(round(if (spent.isEmpty()) 0 else total.spent / spent.size), "$currency in a typical payment"),
            WrapFigure(round(total.spent / days), "$currency a day, rain or shine"),
            WrapFigure("${days - spent.map { it.date }.distinct().size}", "days without spending a thing"),
        ),
        moments = listOfNotNull(
            biggest?.let { WrapMoment("The showstopper", it.description.ifBlank { it.tags.firstOrNull() ?: "One payment" }, "${money(it.amount)} on ${shortDay(it.date)}. A moment of silence.") },
            tags.firstOrNull()?.let { WrapMoment("Your money's favourite", it.first, "${money(it.second)} went its way.") },
            places.filterNot { it.first.equals(biggest?.description?.trim(), true) }.maxByOrNull { it.second }?.takeIf { it.second > 1 }?.let { WrapMoment("Your regular", it.first, "${count(it.second, "visit")}. They probably know your order.") },
        ),
        chartsTitle = "Itemised",
        charts = listOf(
            WrapChart("By tag, in $currency", tags.take(5).map { WrapRow(it.first, Amounts.text(it.second), it.second.toDouble()) }),
            WrapChart("Where the receipts came from", places.take(5).map { WrapRow(it.first, "${Amounts.text(it.third)} · ${it.second}×", it.third.toDouble()) }),
            WrapChart("Dearest months", if (byMonth) months.take(5).map { WrapRow(month(it.key), Amounts.text(it.value), it.value.toDouble()) } else emptyList()),
        ),
        signOff = "Total for $period: ${money(total.spent)}. Thank you for your custom. No refunds.",
    )
}
