/** The three tabs, the screens above them, and the pieces they share. */
package org.curodav.purse

import org.curodav.design.curodavSwipeTabs
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.curodav.design.AskForNotifications
import org.curodav.design.CurodavAlertHost
import org.curodav.design.CurodavBottomBarSlot
import org.curodav.design.CurodavScreens
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavStatusStrip
import org.curodav.design.TonalIcon
import org.curodav.design.rememberCurodavAlerts
import org.curodav.purse.data.Amounts
import org.curodav.purse.data.PurseState
import org.curodav.sdk.Money

@Composable
fun PurseApp(shell: Shell, model: PurseViewModel) {
    AskForNotifications()
    val state by model.state.collectAsState()
    val alerts = rememberCurodavAlerts()
    LaunchedEffect(shell.message) { shell.message?.let { alerts.show(it); model.clearMessage() } }
    BackHandler(enabled = shell.screens.isNotEmpty() || shell.tab != Tab.Home) { model.back() }
    val saved = rememberSaveableStateHolder()
    val root = shell.screens.isEmpty()
    // Wide screens: a rail on the left instead of the bottom bar (design-system Adaptive.kt).
    val wide = org.curodav.design.curodavWide()
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { CurodavAlertHost(alerts) },
        floatingActionButton = { if (root) ExtendedFloatingActionButton(onClick = { model.adding() }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add") }) },
        bottomBar = {
            Column(if (root) Modifier else Modifier.navigationBarsPadding()) {
                if ((root || state.offline) && shell.screens.lastOrNull() != Screen.Review) CurodavStatusStrip(state.offline, syncing = state.syncing, waiting = if (state.offline) state.waiting else 0,
                    offlineText = "Offline, showing what this phone saved", onRetry = model::refresh)
                if (!wide) CurodavBottomBarSlot(root) {
                    NavigationBar {
                        listOf(Tab.Home to Icons.Filled.Home, Tab.History to Icons.AutoMirrored.Filled.ReceiptLong, Tab.Insights to Icons.Filled.Insights).forEach { (tab, icon) ->
                            NavigationBarItem(shell.tab == tab, { model.tab(tab) }, { Icon(icon, null) }, label = { Text(tab.name) })
                        }
                    }
                }
            }
        },
    ) { pad ->
        org.curodav.design.CurodavRailFrame(wide, {
            val tabs = listOf(Tab.Home to Icons.Filled.Home, Tab.History to Icons.AutoMirrored.Filled.ReceiptLong, Tab.Insights to Icons.Filled.Insights)
            org.curodav.design.CurodavRail(tabs.map { (tab, icon) -> org.curodav.design.CurodavNavItem(tab.name, icon) }, tabs.indexOfFirst { it.first == shell.tab }) { model.tab(tabs[it].first) }
        }) {
        CurodavScreens(shell.tab to shell.screens, { it.second.size }, { (tab, screens) -> if (screens.isEmpty()) tab else screenKey(screens) },
            Modifier.padding(pad).fillMaxSize().curodavSwipeTabs(shell.tab.ordinal, Tab.entries.size, root) { model.tab(Tab.entries[it]) },
            order = { it.first.ordinal }) { (tab, screens) ->
            val screen = screens.lastOrNull()
            saved.SaveableStateProvider(if (screen == null) tab.name else screenKey(screens)) {
                when (screen) {
                    null -> when (tab) {
                        Tab.Home -> HomeTab(state, model)
                        Tab.History -> HistoryTab(state, model)
                        Tab.Insights -> InsightsTab(state, model)
                    }
                    is Screen.Entry -> EntryScreen(screen.editing, state, model)
                    Screen.Settings -> SettingsScreen(shell, state, model)
                    Screen.Review -> PurseReview(state, model::back)
                    Screen.Statistics -> org.curodav.design.CurodavStatisticsPage("Your Purse Receipts ${java.time.LocalDate.now().year}", model::back) { model.show(Screen.Review) }
                    Screen.About -> AboutScreen(shell, model)
                }
            }
        }
        }
    }
}

/** One transaction in a list: what it was, where from, and the amount with its sign. */
@Composable
fun MoneyRow(m: Money, state: PurseState, onClick: () -> Unit) {
    val accounts = state.kept.overview.accounts
    val from = accounts.firstOrNull { it.uid == m.account_uid }
    val to = accounts.firstOrNull { it.uid == m.to_account_uid }
    val waiting = state.ops.any { it.money.uid == m.uid && it.problem.isEmpty() }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
        val colors = MaterialTheme.colorScheme
        TonalIcon(when (m.type) { "income" -> Icons.Filled.ArrowDownward; "transfer" -> Icons.Filled.SwapHoriz; else -> Icons.Filled.ArrowUpward },
            container = if (m.type == "income") colors.primaryContainer else colors.secondaryContainer, tint = if (m.type == "income") colors.onPrimaryContainer else colors.onSecondaryContainer)
        Column(Modifier.weight(1f)) {
            Text(m.description.ifBlank { m.tags.firstOrNull() ?: m.type.replaceFirstChar { it.uppercase() } }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val where = if (m.type == "transfer") "${from?.short.orEmpty()} → ${to?.short.orEmpty()}" else from?.short.orEmpty()
            Text(listOf(where, m.tags.joinToString(", "), if (waiting) "waiting to send" else "").filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(signed(m) + " " + from?.currency.orEmpty(), fontWeight = FontWeight.Medium, color = if (m.type == "income") colors.primary else colors.onSurface, maxLines = 1)
    }
}

fun signed(m: Money): String = when (m.type) { "income" -> "+"; "expense" -> "-"; else -> "" } + Amounts.text(m.amount)
