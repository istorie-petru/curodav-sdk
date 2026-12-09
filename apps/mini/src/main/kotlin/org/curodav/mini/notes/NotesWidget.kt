package org.curodav.mini.notes

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.curodav.design.CurodavApp
import org.curodav.design.CurodavWidgetTheme
import org.curodav.design.R as Design
import org.curodav.design.WidgetEmpty
import org.curodav.design.WidgetIconButton
import org.curodav.design.WidgetLine
import org.curodav.design.WidgetPanel
import org.curodav.design.WidgetRow
import org.curodav.design.WidgetSizes
import org.curodav.design.WidgetStep
import org.curodav.design.WidgetTitle
import org.curodav.design.widgetStep
import org.curodav.mini.MainActivity
import org.curodav.sdk.ConnectionStore

private fun go(context: Context, what: String): Action = actionStartActivity(
    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse("curodav-notes://$what")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** A note on the widget: its title and when it was last changed. */
private class NoteLine(val uid: String, val title: String, val changed: String)

/** The pinned notes, newest change first; with none pinned, the notes changed last, so the widget is never empty. */
private fun shown(context: Context): Pair<Boolean, List<NoteLine>> {
    val notes = Notes.store(context).snapshot.value.notes.values.filter { !it.meta.template }
    val pinned = notes.filter { it.meta.pinned }
    val list = (pinned.ifEmpty { notes }).sortedByDescending { it.meta.updated_at }.take(10)
    return pinned.isNotEmpty() to list.map { NoteLine(it.uid, it.meta.title.ifBlank { "Untitled" }, it.meta.updated_at.take(10)) }
}

/**
 * Notes on the home screen: a new-note button when tiny, then the title row with New and This week, then the pinned
 * notes (or the last changed ones while nothing is pinned), as many as the size holds.
 */
class NotesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val connected = ConnectionStore(context).load() != null
        val (pinned, notes) = shown(context)
        provideContent { CurodavWidgetTheme(CurodavApp.Mini) { WidgetPanel(go(context, "notes")) { Content(context, connected, pinned, notes) } } }
    }

    @Composable
    private fun Content(context: Context, connected: Boolean, pinned: Boolean, notes: List<NoteLine>) {
        val step = widgetStep()
        if (step == WidgetStep.Tiny) {
            Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                WidgetIconButton(Design.drawable.widget_add, "New note", go(context, "new"), size = 40.dp)
            }
            return
        }
        if (!connected && notes.isEmpty()) { WidgetEmpty("Open Curodav Mini to connect"); return }
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) { WidgetTitle(if (pinned) "Pinned notes" else if (notes.isEmpty()) "Notes" else "Recent notes") }
                WidgetIconButton(Design.drawable.widget_week, "This week's journal", go(context, "week"), filled = false)
                Spacer(GlanceModifier.width(6.dp))
                WidgetIconButton(Design.drawable.widget_add, "New note", go(context, "new"))
            }
            val rows = when (step) { WidgetStep.Wide, WidgetStep.Long -> 0; WidgetStep.Small, WidgetStep.Medium -> 3; WidgetStep.Tall -> 6; else -> 10 }
            if (rows == 0) return@Column
            Spacer(GlanceModifier.height(4.dp))
            if (notes.isEmpty()) WidgetLine("No notes yet. Pin one from its top bar to keep it here.", secondary = true, maxLines = 3)
            // The date column only fits from four cells wide.
            val dated = step != WidgetStep.Small
            notes.take(rows).forEach { n -> WidgetRow("", n.title, go(context, "note/${n.uid}"), leadWidth = 0.dp, trailing = if (dated) day(n.changed) else null) }
            if (!pinned && notes.isNotEmpty() && step == WidgetStep.Full) WidgetLine("Pin a note from its top bar to keep it here.", secondary = true, size = 11.sp)
        }
    }

    /** "2026-12-09" as "9 Dec"; anything else as it is. */
    private fun day(iso: String): String = runCatching {
        java.time.LocalDate.parse(iso).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH))
    }.getOrDefault("")
}

/** Kept under its old name, so widgets already on the home screen stay where they are. */
class Widget : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NotesWidget()

    companion object {
        fun refresh(context: Context) {
            val app = context.applicationContext
            CoroutineScope(Dispatchers.Default).launch { runCatching { NotesWidget().updateAll(app) } }
        }
    }
}
