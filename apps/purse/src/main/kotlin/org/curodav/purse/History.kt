/** Every entry of the last year, day by day, with a search and the kinds. */
package org.curodav.purse

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.purse.data.Amounts
import org.curodav.purse.data.PurseState

private fun heading(iso: String): String = runCatching {
    val date = LocalDate.parse(iso)
    when (date) {
        LocalDate.now() -> "Today"
        LocalDate.now().minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern(if (date.year == LocalDate.now().year) "EEE d MMM" else "d MMM yyyy", Locale.ENGLISH))
    }
}.getOrDefault(iso)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryTab(state: PurseState, model: PurseViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("") }
    var account by rememberSaveable { mutableStateOf("") }
    val accounts = state.kept.overview.accounts
    val found = remember(state.kept, state.ops, query, type, account) {
        val needle = query.trim().lowercase()
        state.items.filter { m ->
            (type.isEmpty() || m.type == type) && (account.isEmpty() || m.account_uid == account || m.to_account_uid == account) &&
                (needle.isEmpty() || needle in m.description.lowercase() || m.tags.any { needle in it.lowercase() } || needle in Amounts.text(m.amount))
        }
    }
    val days = remember(found) { found.groupBy { it.date }.toList() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), singleLine = true,
            placeholder = { Text("Search notes, tags, amounts") }, shape = CircleShape, leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Close, "Clear") } },
            colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            listOf("" to "All", "expense" to "Spent", "income" to "Income", "transfer" to "Transfers").forEach { (key, name) -> FilterChip(type == key, { type = key }, { Text(name) }) }
            if (accounts.size > 1) accounts.forEach { a -> FilterChip(account == a.uid, { account = if (account == a.uid) "" else a.uid }, { Text(a.short) }) }
        }
        PullToRefreshBox(state.syncing, model::refresh, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = CurodavSpacing.Xl * 4)) {
                if (days.isEmpty()) item { CurodavEmpty(if (state.items.isEmpty()) "Nothing written down yet. Add the first entry below." else "Nothing matches", Modifier.fillMaxWidth()) }
                days.forEach { (date, list) ->
                    item(key = "d-$date") { CurodavSectionHeader(heading(date)) }
                    items(list, key = { it.uid }) { m -> MoneyRow(m, state) { model.show(Screen.Entry(m)) } }
                }
                if (days.isNotEmpty()) item { CurodavEmpty("Older entries are on the web.", Modifier.fillMaxWidth()) }
            }
        }
    }
}
