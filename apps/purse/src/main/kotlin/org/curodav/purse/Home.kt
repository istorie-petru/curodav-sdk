/** The month at a glance: spent and earned, what each account holds, and what is coming up. */
package org.curodav.purse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavRecapCard
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.design.recapSeason
import org.curodav.purse.data.Amounts
import org.curodav.purse.data.Ledger
import org.curodav.purse.data.Op
import org.curodav.purse.data.PurseState
import org.curodav.sdk.ScheduledMoney

private val day = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
fun shortDay(iso: String?): String = runCatching { LocalDate.parse(iso).format(day) }.getOrDefault("")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeTab(state: PurseState, model: PurseViewModel) {
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var posting by remember { mutableStateOf<ScheduledMoney?>(null) }
    var refused by remember { mutableStateOf<Op?>(null) }
    val shown = YearMonth.parse(month)
    val accounts = state.accounts
    val totals = remember(state, month) { Ledger.month(state.items, accounts, shown) }
    val currencies = remember(accounts) { accounts.map { it.currency }.distinct() }
    val oldest = state.kept.since.take(7)
    PullToRefreshBox(state.syncing, model::refresh, Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = CurodavSpacing.Xl * 4)) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xs, top = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
                    Text(shown.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton({ month = shown.minusMonths(1).toString() }, enabled = oldest.isEmpty() || month > oldest) { Icon(Icons.Filled.ChevronLeft, "Month before") }
                    IconButton({ month = shown.plusMonths(1).toString() }, enabled = shown < YearMonth.now()) { Icon(Icons.Filled.ChevronRight, "Month after") }
                    IconButton({ model.show(Screen.Settings) }) { Icon(Icons.Filled.Settings, "Settings") }
                }
            }
            items(currencies, key = { "m-$it" }) { currency ->
                val sum = totals[currency] ?: Ledger.Totals()
                Surface(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Xs), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.padding(CurodavSpacing.Xl)) {
                        Text("Spent", style = MaterialTheme.typography.labelLarge)
                        Text("${Amounts.text(sum.spent)} $currency", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                        Text("Income ${Amounts.text(sum.income)} $currency", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (recapSeason() && state.items.isNotEmpty()) item {
                CurodavRecapCard("Your Purse Receipts ${LocalDate.now().year}", { model.show(Screen.Review) }, Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Xs))
            }
            items(state.refused, key = { "x-${it.id}" }) { op ->
                Surface(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Xs), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
                    Row(Modifier.clickable { refused = op }.padding(CurodavSpacing.Md), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.ErrorOutline, null)
                        Column(Modifier.weight(1f)) {
                            Text("Not saved: ${op.money.description.ifBlank { Amounts.text(op.money.amount) }}")
                            Text(op.problem, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (accounts.isEmpty()) item { CurodavEmpty(if (state.syncing) "Reading your accounts" else "No accounts yet. Make one in Curodav on the web, Settings, Finance.", Modifier.fillMaxWidth()) }
            else item { CurodavSectionHeader("Accounts") }
            items(accounts, key = { "a-${it.uid}" }) { a ->
                Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm)) {
                    Text(a.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${Amounts.text(a.balance)} ${a.currency}", fontWeight = FontWeight.Medium, color = if (a.balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
            }
            val coming = state.kept.overview.scheduled
            if (coming.isNotEmpty()) item { CurodavSectionHeader("Coming up") }
            items(coming.take(8), key = { "s-${it.uid}" }) { row ->
                val currency = accounts.firstOrNull { it.uid == row.account_uid }?.currency.orEmpty()
                val late = row.date != null && row.date!! < LocalDate.now().toString()
                Row(Modifier.fillMaxWidth().padding(start = CurodavSpacing.Lg, end = CurodavSpacing.Xs), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(row.description.ifBlank { row.type.replaceFirstChar { it.uppercase() } }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(shortDay(row.date).ifEmpty { "No date" }, row.task_title).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                            color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${if (row.type == "expense") "-" else if (row.type == "income") "+" else ""}${Amounts.text(row.amount)} $currency")
                    IconButton({ posting = row }) { Icon(Icons.Filled.CheckCircle, "Post ${row.description}", tint = MaterialTheme.colorScheme.primary) }
                }
            }
        }
    }
    posting?.let { row ->
        CurodavConfirmDialog("Post this payment?", "“${row.description.ifBlank { Amounts.text(row.amount) }}” becomes a real transaction dated today.", "Post",
            onConfirm = { posting = null; model.post(row) }, onDismiss = { posting = null })
    }
    refused?.let { op ->
        CurodavConfirmDialog("Discard this change?", "The server refused it: ${op.problem}. Discarding keeps what the server has.", "Discard", danger = true,
            onConfirm = { refused = null; model.purse.forget(op) }, onDismiss = { refused = null })
    }
}
