/** Settings and About. */
package org.curodav.feeds

import org.curodav.design.CurodavSettingsScreen
import org.curodav.design.CurodavSignOut
import org.curodav.design.CurodavAboutScreen
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.time.format.DateTimeFormatter
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavProfileRow
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavTimeDialog
import org.curodav.design.CurodavTopBar
import org.curodav.design.CurodavValueRow
import org.curodav.design.ThemeMode
import org.curodav.sdk.person
import org.curodav.design.CurodavSettingsPage
import org.curodav.design.CurodavSettingsSection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule

/** Signing out of Feeds, for Settings and the avatar menu. */
fun feedsSignOut(waiting: Int, model: FeedsViewModel) = CurodavSignOut("the server, the token and its copy of your articles", waiting, model::disconnect)

@Composable
fun SettingsScreen(shell: Shell, model: FeedsViewModel) {
    val settings by model.settings.flow.collectAsState()
    val state by model.state.collectAsState()
    val plan = settings.plan
    var time by remember { mutableStateOf<String?>(null) }
    var count by remember { mutableStateOf(false) }
    val clock = DateTimeFormatter.ofPattern("HH:mm")
    val pages = listOf(CurodavSettingsPage("Digest", Icons.Outlined.Schedule,
        if (plan.on) "${plan.morning.format(clock)} and ${plan.evening.format(clock)}, ${plan.count} articles" else "Off") {
        CurodavSwitchRow("Quiet digest", plan.on, { on -> model.settings.update { it.copy(plan = it.plan.copy(on = on)) } },
            "One notification in the morning and one in the evening. Only high-importance feeds; medium ones when there are none; low never")
        CurodavValueRow("Morning", plan.morning.format(clock)) { time = "morning" }
        CurodavValueRow("Evening", plan.evening.format(clock)) { time = "evening" }
        CurodavValueRow("Articles in a digest", "${plan.count}") { count = true }
    })
    CurodavSettingsScreen(model::back, feedsApp(), shell.connection, settings.theme, { v -> model.settings.update { it.copy(theme = v) } }, feedsSignOut(state.waiting, model),
        pages = pages,
        sync = CurodavSettingsSection(if (state.waiting == 0) "Everything is on the server" else "${state.waiting} marks waiting") {
            CurodavValueRow("Read and star marks waiting", if (state.waiting == 0) "None" else "${state.waiting} not yet on the server") {}
        })
    if (count) CurodavChoiceDialog("Articles in a digest", (1..5).map { it to "$it" }, plan.count, { v -> model.settings.update { it.copy(plan = it.plan.copy(count = v)) } }, { count = false })
    time?.let { which ->
        CurodavTimeDialog(if (which == "morning") plan.morning else plan.evening, { t -> model.settings.update { it.copy(plan = if (which == "morning") it.plan.copy(morning = t) else it.plan.copy(evening = t)) } }, { time = null })
    }
}

@Composable
fun AboutScreen(shell: Shell, model: FeedsViewModel) = CurodavAboutScreen(feedsApp(), shell.connection?.baseUrl.orEmpty(), model::back)
