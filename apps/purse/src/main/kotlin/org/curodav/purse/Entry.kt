/** Writing down money: the amount first on a large keypad, then as much or as little else as wanted. */
package org.curodav.purse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.UUID
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavDateDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSegments
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTopBar
import org.curodav.purse.data.Amounts
import org.curodav.purse.data.Ledger
import org.curodav.purse.data.PurseState
import org.curodav.sdk.Money

@Composable
fun EntryScreen(editing: Money?, state: PurseState, model: PurseViewModel) {
    val accounts = state.kept.overview.accounts
    var type by rememberSaveable { mutableStateOf(editing?.type ?: "expense") }
    var typed by rememberSaveable { mutableStateOf(editing?.let { Amounts.typed(it.amount) } ?: "") }
    var from by rememberSaveable { mutableStateOf(editing?.account_uid ?: state.lastAccount.orEmpty()) }
    var to by rememberSaveable { mutableStateOf(editing?.to_account_uid.orEmpty()) }
    var date by rememberSaveable { mutableStateOf(editing?.date ?: LocalDate.now().toString()) }
    var note by rememberSaveable { mutableStateOf(editing?.description.orEmpty()) }
    var tags by rememberSaveable { mutableStateOf(editing?.tags ?: emptyList()) }
    var picked by rememberSaveable { mutableStateOf(editing != null) }
    var choosing by remember { mutableStateOf("") }
    var dating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val account = accounts.firstOrNull { it.uid == from } ?: accounts.firstOrNull()
    // A transfer goes between two accounts of one currency.
    val targets = accounts.filter { it.uid != account?.uid && it.currency == account?.currency }
    val target = targets.firstOrNull { it.uid == to } ?: targets.firstOrNull()
    val amount = Amounts.minor(typed)
    val early = account != null && date < account.opening_date
    val ready = amount > 0 && account != null && !early && (type != "transfer" || target != null)
    val haptic = LocalHapticFeedback.current
    Scaffold(topBar = {
        CurodavTopBar(if (editing == null) "New entry" else "Edit entry", onBack = model::back) {
            if (editing != null) IconButton({ deleting = true }) { Icon(Icons.Filled.Delete, "Delete") }
        }
    }) { pad ->
        if (account == null) { CurodavEmpty("Add an account in Curodav on the web first.", Modifier.padding(pad).fillMaxSize()); return@Scaffold }
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Lg), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                CurodavSegments(listOf("expense" to "Expense", "income" to "Income", "transfer" to "Transfer"), type, { type = it })
                Text("${typed.ifEmpty { "0" }} ${account.currency}", Modifier.fillMaxWidth().padding(vertical = CurodavSpacing.Md), style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, color = if (amount == 0L) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                if (type != "transfer" && state.kept.overview.tags.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                    // The picked tags lead, so what is chosen is always in sight.
                    val names = (tags + state.kept.overview.tags.map { it.name }).distinct()
                    names.forEach { name -> FilterChip(name in tags, { picked = true; tags = if (name in tags) tags - name else tags + name }, { Text(name) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                    TextButton({ choosing = "from" }) { Text("${if (type == "income") "To" else "From"}: ${account.short} ▾") }
                    if (type == "transfer") TextButton({ choosing = "to" }, enabled = targets.isNotEmpty()) { Text("To: ${target?.short ?: "no other ${account.currency} account"} ▾") }
                    TextButton({ dating = true }) { Text("${if (date == LocalDate.now().toString()) "Today" else shortDay(date)} ▾") }
                }
                if (early) Text("${account.name} starts on ${shortDay(account.opening_date)}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(note, { next ->
                    note = next.take(500)
                    // A shop written before brings its tags, unless the tags were chosen by hand.
                    if (!picked) tags = Ledger.tagsFor(state.items, next)
                }, Modifier.fillMaxWidth(), label = { Text("Note or shop name") }, singleLine = true)
            }
            Column(Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
                listOf("123", "456", "789", ".0<").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
                        row.forEach { key ->
                            Surface(Modifier.weight(1f).height(54.dp).clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); typed = Amounts.key(typed, key) }
                                .semantics { if (key == '<') contentDescription = "Erase" }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (key == '<') Icon(Icons.AutoMirrored.Filled.Backspace, null) else Text(key.toString(), style = MaterialTheme.typography.headlineSmall)
                                }
                            }
                        }
                    }
                }
                CurodavButton("Save", {
                    val entry = Money(editing?.uid ?: UUID.randomUUID().toString(), date, note.trim(), account.uid, if (type == "transfer") target?.uid else null, type, amount,
                        if (type == "transfer") emptyList() else tags, editing?.created_at)
                    if (editing == null) model.purse.add(entry) else model.purse.change(entry)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    model.back()
                    model.say(if (editing == null) "Saved ${Amounts.text(amount)} ${account.currency}" else "Changed")
                    model.refresh()
                }, Modifier.fillMaxWidth().padding(top = CurodavSpacing.Xs), enabled = ready)
            }
        }
    }
    if (choosing.isNotEmpty()) {
        val list = if (choosing == "to") targets else accounts
        CurodavChoiceDialog("Account", list.map { it.uid to "${it.name} (${it.currency})" }, (if (choosing == "to") target?.uid else account?.uid).orEmpty(),
            { if (choosing == "to") to = it else from = it }, { choosing = "" })
    }
    if (dating) CurodavDateDialog(LocalDate.parse(date), { date = it.toString() }) { dating = false }
    if (deleting && editing != null) CurodavConfirmDialog("Delete this entry?", "${signed(editing)} ${account?.currency.orEmpty()}, ${shortDay(editing.date)}", "Delete", danger = true,
        onConfirm = { deleting = false; model.purse.delete(editing); model.back(); model.refresh() }, onDismiss = { deleting = false })
}
