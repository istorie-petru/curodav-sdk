package org.curodav.mini.files

import androidx.compose.runtime.collectAsState

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavTopBar
import org.curodav.design.CurodavValueRow

private enum class Pick { Sort, View }

/** The files rows of the app's settings. */
@Composable
fun FilesSettings(model: FilesViewModel) {
    val state by model.state.collectAsState()
    val settings by model.settings.collectAsState()
    var pick by remember { mutableStateOf<Pick?>(null) }
    var confirm by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { model.refreshSaved() }
    CurodavSectionHeader("Files")
    CurodavValueRow("Sort by", settings.sortBy.label + if (settings.descending) ", descending" else "") { pick = Pick.Sort }
    CurodavSwitchRow("Descending order", settings.descending, { v -> model.updateSettings { it.copy(descending = v) } })
    CurodavValueRow("Folder view", settings.view.label + if (settings.view == ViewMode.Auto) " (pictures as a grid)" else "") { pick = Pick.View }
    CurodavSwitchRow("Show sizes and dates", settings.showDetails, { v -> model.updateSettings { it.copy(showDetails = v) } })
    CurodavSwitchRow("Send waiting uploads on mobile data", settings.uploadOnMobile, { v -> model.updateSettings { it.copy(uploadOnMobile = v) } }, "Off: they wait for Wi-Fi")
    CurodavValueRow("Files saved on this phone", "${state.saved.size} file(s), ${sizeText(state.cacheBytes)} including folder lists") { confirm = true }
    when (pick) {
        Pick.View -> CurodavChoiceDialog("Folder view", ViewMode.entries.map { it to it.label }, settings.view, { v -> model.updateSettings { it.copy(view = v) } }, { pick = null })
        Pick.Sort -> CurodavChoiceDialog("Sort by", SortBy.entries.map { it to it.label }, settings.sortBy, { v -> model.updateSettings { it.copy(sortBy = v) } }, { pick = null })
        null -> {}
    }
    if (confirm) CurodavConfirmDialog("Remove saved copies?", "Files you kept on this device and the saved folder lists are deleted. The server is not changed.", "Remove",
        onConfirm = { model.clearDeviceCopies(); confirm = false }, onDismiss = { confirm = false }, danger = true)
}
