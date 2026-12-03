/** Where the money goes: by tag, month after month, and how long it would last. */
package org.curodav.purse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavRecapCard
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.purse.data.Amounts
import org.curodav.purse.data.Ledger
import org.curodav.purse.data.PurseState

@Composable
fun InsightsTab(state: PurseState, model: PurseViewModel) {
    var year by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf("") }
    val accounts = state.accounts
    val currencies = remember(accounts) { accounts.map { it.currency }.distinct() }
    val currency = chosen.takeIf { it in currencies } ?: state.kept.overview.currency.takeIf { it in currencies } ?: currencies.firstOrNull().orEmpty()
    val today = LocalDate.now()
    val items = remember(state.kept, state.ops) { state.items }
    val tags = remember(items, currency, year) { Ledger.byTag(items, accounts, currency, if (year) today.withDayOfYear(1) else today.withDayOfMonth(1), today) }
    val months = remember { (5 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) } }
    val flow = remember(items, currency) { months.map { it to (Ledger.month(items, accounts, it)[currency] ?: Ledger.Totals()) } }
    val runway = remember(items, currency) {
        // Months before the first entry would make the spending look smaller than it is.
        val first = items.lastOrNull()?.date?.take(7)
        Ledger.runway(items, accounts, currency, months.filter { first != null && it.toString() >= first })
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = CurodavSpacing.Xl * 4)) {
        Row(Modifier.padding(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            FilterChip(!year, { year = false }, { Text("This month") })
            FilterChip(year, { year = true }, { Text("This year") })
            if (currencies.size > 1) currencies.forEach { c -> FilterChip(currency == c, { chosen = c }, { Text(c) }) }
        }
        CurodavSectionHeader("Spent by tag")
        if (tags.isEmpty()) CurodavEmpty("Nothing spent yet", Modifier.fillMaxWidth())
        val most = tags.firstOrNull()?.second ?: 1L
        tags.take(10).forEach { (tag, amount) ->
            Column(Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Xs)) {
                Row {
                    Text(tag, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${Amounts.text(amount)} $currency", style = MaterialTheme.typography.bodyMedium)
                }
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxWidth(amount.toFloat() / most).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        CurodavSectionHeader("Last 6 months")
        val peak = flow.maxOfOrNull { maxOf(it.second.spent, it.second.income) }?.coerceAtLeast(1) ?: 1L
        Row(Modifier.fillMaxWidth().height(160.dp).padding(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            flow.forEach { (month, sum) ->
                val name = month.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                Column(Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) { contentDescription = "$name: spent ${Amounts.text(sum.spent)}, income ${Amounts.text(sum.income)}" },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                        listOf(sum.spent to MaterialTheme.colorScheme.primary, sum.income to MaterialTheme.colorScheme.secondaryContainer).forEach { (value, color) ->
                            Box(Modifier.weight(1f).fillMaxHeight((value.toFloat() / peak).coerceAtLeast(0.01f)).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(color))
                        }
                    }
                    Text(name, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text("Dark: spent. Light: income.", Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Xs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        runway?.let {
            CurodavSectionHeader("At this pace")
            Text("Your money outside credit cards covers about $it months of $currency spending.", Modifier.padding(horizontal = CurodavSpacing.Lg))
        }
        CurodavRecapCard("Purse Receipts", { model.show(Screen.Review) }, Modifier.padding(CurodavSpacing.Lg))
    }
}
