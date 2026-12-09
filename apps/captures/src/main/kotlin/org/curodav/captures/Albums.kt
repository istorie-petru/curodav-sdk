package org.curodav.captures

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.curodav.captures.cloud.CloudState
import org.curodav.captures.cloud.CloudViewModel
import org.curodav.captures.data.Logic
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavChoiceDialog
import org.curodav.design.CurodavDateDialog
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.CurodavValueRow
import org.curodav.sdk.CaptureAlbum
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/** An album's rules as the phone edits them: every value as text ("2025", "true", "video"). */
fun CaptureAlbum.ruleMap(): Map<String, String> =
    rules.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } ?: runCatching { k to v.jsonPrimitive.content }.getOrNull() }.toMap()

/**
 * Making or changing an auto album on the phone: its name, then one rule per row (each chosen from what the library holds), and how
 * many items they match now, counted by the server as the rules change.
 */
@Composable
fun AlbumRulesSheet(album: CaptureAlbum?, state: CloudState, model: CloudViewModel, close: () -> Unit, opened: (String) -> Unit = {}) {
    LaunchedEffect(Unit) { if (state.choices == null) model.loadChoices() }
    var name by remember { mutableStateOf(album?.name.orEmpty()) }
    var rules by remember { mutableStateOf(album?.ruleMap() ?: emptyMap()) }
    var count by remember { mutableStateOf<Int?>(null) }
    var asking by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(rules) { delay(300); count = model.preview(rules) }
    val choices = state.choices
    fun set(key: String, value: String) { rules = rules + (key to value) }
    fun shown(key: String, label: (String) -> String = { it }) = rules[key]?.takeIf { it.isNotEmpty() }?.let(label) ?: "Any"
    CurodavSheet(if (album == null) "New auto album" else "Rules of ${album.name}", close) {
        Column(verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            Text(count?.let { if (it == 1) "Matches 1 item now" else "Matches $it items now" } ?: "Counting…",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            CurodavValueRow("Match", if (rules["match"] == "any") "Any rule" else "Every rule") { asking = "match" }
            CurodavValueRow("Year", shown("year")) { asking = "year" }
            CurodavValueRow("Month", shown("month") { monthName(it) }) { asking = "month" }
            CurodavValueRow("Season", shown("season") { it.replaceFirstChar(Char::uppercase) }) { asking = "season" }
            CurodavValueRow("Kind", shown("kind") { if (it == "video") "Videos" else "Photos" }) { asking = "kind" }
            CurodavValueRow("Shape", shown("orientation") { it.replaceFirstChar(Char::uppercase) }) { asking = "orientation" }
            CurodavValueRow("Place", shown("place")) { asking = "place" }
            CurodavValueRow("Country", shown("country")) { asking = "country" }
            CurodavValueRow("Camera", shown("camera")) { asking = "camera" }
            CurodavValueRow("Has a place", shown("gps") { if (it == "yes") "Yes" else "No" }) { asking = "gps" }
            CurodavValueRow("From", shown("date_from")) { asking = "date_from" }
            CurodavValueRow("To", shown("date_to")) { asking = "date_to" }
            if (!rules["date_from"].isNullOrEmpty() || !rules["date_to"].isNullOrEmpty()) CurodavValueRow("Clear dates", "Any date") { set("date_from", ""); set("date_to", "") }
            OutlinedTextField(rules["path"].orEmpty(), { set("path", it) }, Modifier.fillMaxWidth(), label = { Text("Folder contains") }, singleLine = true)
            CurodavSwitchRow("Favourites only", rules["favourite"] == "true", { set("favourite", if (it) "true" else "") })
            CurodavButton(if (album == null) "Make album" else "Save", {
                val n = name.trim().ifEmpty { "Auto album" }
                if (album == null) model.newAutoAlbum(n, rules, opened) else model.saveAlbum(album.uid, name = n, rules = rules)
                close()
            }, Modifier.fillMaxWidth())
        }
    }
    fun <T> pick(title: String, options: List<Pair<T, String>>, selected: T, apply: (T) -> Unit) =
        @Composable { CurodavChoiceDialog(title, options, selected, { apply(it); asking = null }) { asking = null } }
    val any = listOf("" to "Any")
    when (val key = asking) {
        null -> {}
        "match" -> pick("Match", listOf("all" to "Every rule", "any" to "Any rule"), rules["match"] ?: "all") { set("match", it) }()
        "year" -> pick("Year", any + choices?.years.orEmpty().map { "$it" to "$it" }, rules["year"].orEmpty()) { set("year", it) }()
        "month" -> pick("Month", any + (1..12).map { "$it" to monthName("$it") }, rules["month"].orEmpty()) { set("month", it) }()
        "season" -> pick("Season", any + listOf("spring", "summer", "autumn", "winter").map { it to it.replaceFirstChar(Char::uppercase) }, rules["season"].orEmpty()) { set("season", it) }()
        "kind" -> pick("Kind", any + listOf("photo" to "Photos", "video" to "Videos"), rules["kind"].orEmpty()) { set("kind", it) }()
        "orientation" -> pick("Shape", any + listOf("landscape" to "Landscape", "portrait" to "Portrait", "square" to "Square"), rules["orientation"].orEmpty()) { set("orientation", it) }()
        "place" -> pick("Place", any + choices?.places.orEmpty().map { it to it }, rules["place"].orEmpty()) { set("place", it) }()
        "country" -> pick("Country", any + choices?.countries.orEmpty().map { it to it }, rules["country"].orEmpty()) { set("country", it) }()
        "camera" -> pick("Camera", any + choices?.cameras.orEmpty().map { it to it }, rules["camera"].orEmpty()) { set("camera", it) }()
        "gps" -> pick("Has a place", any + listOf("yes" to "Yes", "no" to "No"), rules["gps"].orEmpty()) { set("gps", it) }()
        "date_from", "date_to" -> CurodavDateDialog(runCatching { LocalDate.parse(rules[key]) }.getOrDefault(LocalDate.now()),
            { day -> set(key, day.toString()); asking = null }) { asking = null }
    }
}

private fun monthName(n: String) = n.toIntOrNull()?.takeIf { it in 1..12 }?.let { Month.of(it).getDisplayName(TextStyle.FULL, Locale.ENGLISH) } ?: n
