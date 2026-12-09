package org.curodav.mini.tasks

import org.curodav.mini.MainActivity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.curodav.design.CurodavWidgetTheme
import org.curodav.design.WidgetCheckRow
import org.curodav.design.WidgetEmpty
import org.curodav.design.WidgetIconButton
import org.curodav.design.WidgetLead
import org.curodav.design.WidgetLine
import org.curodav.design.WidgetPanel
import org.curodav.design.WidgetRow
import org.curodav.design.WidgetSizes
import org.curodav.design.WidgetStep
import org.curodav.design.WidgetTitle
import org.curodav.design.widgetStep
import org.curodav.mini.tasks.data.Agenda
import org.curodav.mini.tasks.data.Data
import org.curodav.mini.tasks.data.Dates
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.util.Locale

/** The agenda, month and habit widgets read the offline copy and are drawn again after every sync and every change. */
object Widgets {
    /** A widget still on screen redraws from the newest copy when this moves. */
    val version = MutableStateFlow(0)

    fun refresh(context: Context) {
        val app = context.applicationContext
        version.update { it + 1 }
        CoroutineScope(Dispatchers.Default).launch { runCatching { AgendaWidget().updateAll(app); MonthWidget().updateAll(app); HabitsWidget().updateAll(app); TodayWidget().updateAll(app) } }
    }
}

private fun open(context: Context, what: String): Action = actionStartActivity(
    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse("curodav-productivity://$what")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

private fun cached(context: Context): Data? = if (ConnectionStore(context).load() == null) null else PhoneReminders.data(context)

@Composable
private fun latest(context: Context): Data? {
    val version by Widgets.version.collectAsState()
    return remember(version) { cached(context) }
}

/** One line of the agenda: an event or a task, with when it happens ("All day" for an event without a time, empty for a task without one). */
private data class Entry(val day: LocalDate, val lead: String, val title: String, val task: String? = null, val sort: String)

private fun entries(data: Data, from: LocalDate, days: Int, now: LocalDateTime): List<Entry> = (0 until days).flatMap { i ->
    val day = from.plusDays(i.toLong())
    val events = Agenda.eventsOn(data.events, day).filter { e ->
        // Today, what has ended is gone; all-day events stay all day.
        day != now.toLocalDate() || e.all_day || (Dates.time(e.end_at) ?: Dates.time(e.start_at))?.let { day.atTime(it) >= now } != false
    }.map { e ->
        val time = Dates.time(e.start_at)?.takeIf { !e.all_day && Dates.date(e.start_at) == day }
        Entry(day, time?.let(Dates::clock) ?: "All day", e.title.ifBlank { "Event" }, sort = time?.let(Dates::clock) ?: "00:00")
    }
    val tasks = Agenda.tasksOn(data.tasks.filter { !it.finished }, day).map { t ->
        Entry(day, Dates.time(t.due_at)?.let(Dates::clock).orEmpty(), t.title.ifBlank { "Task" }, t.uid, Dates.time(t.due_at)?.let(Dates::clock) ?: "99:99")
    }
    (events + tasks).sortedBy { it.sort }
}

/** Events show their time in the first column; tasks show a tick box there, and their time, if any, at the end. */
@Composable
private fun EntryLine(context: Context, e: Entry) {
    if (e.task == null) WidgetRow(e.lead, e.title, open(context, "agenda"), leadWidth = WidgetLead)
    else WidgetCheckRow(false, e.title, actionRunCallback<TickTask>(actionParametersOf(TickTask.Uid to e.task)), trailing = e.lead)
}

/** Today's agenda: the next thing when small, then today, then today and the days after with tick boxes. */
class AgendaWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { CurodavWidgetTheme(org.curodav.design.CurodavApp.Mini) { WidgetPanel(open(context, "agenda")) { Content(context, latest(context)) } } }
    }

    @Composable
    private fun Content(context: Context, data: Data?) {
        if (data == null) { WidgetEmpty("Open Curodav Mini to connect"); return }
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val step = widgetStep()
        val upcoming = entries(data, today, 7, now)
        val next = upcoming.firstOrNull()
        when (step) {
            WidgetStep.Tiny -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                // Never the bare date: that is the Month widget's face, and a resized agenda must still read as the agenda.
                val head = when {
                    next == null -> "Free"
                    next.day == today && next.lead.length == 5 -> next.lead
                    next.day == today -> "Today"
                    else -> next.day.dayOfWeek.getDisplayName(DayStyle.SHORT, Locale.ENGLISH)
                }
                Text(head, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                WidgetLine(next?.title ?: "this week", secondary = true, size = 11.sp)
            }
            WidgetStep.Wide, WidgetStep.Long -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (next == null) WidgetLine("Nothing ahead this week", secondary = true)
                else { WidgetTitle(if (next.day == today) "Next" else Dates.day(next.day, today)); EntryLine(context, next) }
            }
            else -> Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) {
                        WidgetTitle(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)))
                        val late = Agenda.overdue(data.tasks.filter { !it.finished }, today).size
                        if (late > 0 && step != WidgetStep.Small) WidgetLine(if (late == 1) "1 overdue task" else "$late overdue tasks", secondary = true, size = 11.sp)
                    }
                    if (step != WidgetStep.Small) WidgetIconButton(org.curodav.design.R.drawable.widget_add, "New task or event", open(context, "new"))
                }
                Spacer(GlanceModifier.height(6.dp))
                val rows = when (step) { WidgetStep.Small -> 3; WidgetStep.Medium -> 3; WidgetStep.Tall -> 6; else -> 10 }
                val shown = if (step == WidgetStep.Full) upcoming else upcoming.filter { it.day == today }.ifEmpty { upcoming }
                if (shown.isEmpty()) WidgetLine("Nothing ahead this week", secondary = true)
                var day: LocalDate? = null
                shown.take(rows).forEach { e ->
                    if (e.day != day && (e.day != today || day != null)) WidgetLine(Dates.day(e.day, today), secondary = true, size = 11.sp)
                    day = e.day
                    EntryLine(context, e)
                }
                if (shown.size > rows) WidgetLine("and ${shown.size - rows} more", secondary = true, size = 11.sp)
            }
        }
    }
}

/** The month: today's date when small, the week with marks, then the whole month with a mark on each busy day. */
class MonthWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val sundayFirst = context.getSharedPreferences("settings_tasks", Context.MODE_PRIVATE).getBoolean("sunday", false)
        provideContent { CurodavWidgetTheme(org.curodav.design.CurodavApp.Mini) { WidgetPanel(open(context, "agenda")) { Month(context, latest(context), sundayFirst) } } }
    }

    @Composable
    private fun Month(context: Context, data: Data?, sundayFirst: Boolean) {
        val today = LocalDate.now()
        val busy = { day: LocalDate -> data != null && (Agenda.eventsOn(data.events, day).isNotEmpty() || Agenda.tasksOn(data.tasks.filter { !it.finished }, day).isNotEmpty()) }
        val counts = data?.let { "${Agenda.eventsOn(it.events, today).size} events, ${Agenda.tasksOn(it.tasks.filter { t -> !t.finished }, today).size} tasks" } ?: ""
        val first = if (sundayFirst) 7 else 1
        when (val step = widgetStep()) {
            WidgetStep.Tiny, WidgetStep.Small -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                WidgetLine(today.dayOfWeek.getDisplayName(DayStyle.SHORT, Locale.ENGLISH), secondary = true, size = 11.sp)
                Text("${today.dayOfMonth}", style = TextStyle(color = GlanceTheme.colors.primary, fontSize = if (step == WidgetStep.Tiny) 22.sp else 40.sp, fontWeight = FontWeight.Bold))
                if (step == WidgetStep.Small) { WidgetLine(today.month.getDisplayName(DayStyle.FULL, Locale.ENGLISH), size = 12.sp); WidgetLine(counts, secondary = true, size = 11.sp) }
            }
            // In one row it stays a calendar: today's date in its circle, or the whole week, so it never reads like the agenda.
            WidgetStep.Wide -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.size(30.dp).cornerRadius(15.dp).background(GlanceTheme.colors.primary), contentAlignment = Alignment.Center) {
                    Text("${today.dayOfMonth}", style = TextStyle(color = GlanceTheme.colors.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                }
                Column(GlanceModifier.defaultWeight().padding(start = 8.dp)) {
                    WidgetLine(today.dayOfWeek.getDisplayName(DayStyle.FULL, Locale.ENGLISH), size = 12.sp)
                    WidgetLine(today.month.getDisplayName(DayStyle.FULL, Locale.ENGLISH), secondary = true, size = 11.sp)
                }
            }
            WidgetStep.Long -> Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val start = today.minusDays(((today.dayOfWeek.value - first + 7) % 7).toLong())
                Week(context, (0..6).map { start.plusDays(it.toLong()) }, today, today.month.value, busy, false, circle = 22.dp)
            }
            WidgetStep.Medium -> Column(GlanceModifier.fillMaxSize()) {
                WidgetTitle(today.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)))
                Spacer(GlanceModifier.height(6.dp))
                val start = today.minusDays(((today.dayOfWeek.value - first + 7) % 7).toLong())
                Week(context, (0..6).map { start.plusDays(it.toLong()) }, today, today.month.value, busy, true)
                Spacer(GlanceModifier.height(6.dp))
                WidgetLine(counts, secondary = true, size = 12.sp)
            }
            else -> Column(GlanceModifier.fillMaxSize()) {
                WidgetTitle(today.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)))
                Spacer(GlanceModifier.height(4.dp))
                val firstOfMonth = today.withDayOfMonth(1)
                val start = firstOfMonth.minusDays(((firstOfMonth.dayOfWeek.value - first + 7) % 7).toLong())
                val weeks = ((today.lengthOfMonth() + (firstOfMonth.toEpochDay() - start.toEpochDay()).toInt() + 6) / 7)
                Row(GlanceModifier.fillMaxWidth()) {
                    (0..6).forEach { i ->
                        Text(start.plusDays(i.toLong()).dayOfWeek.getDisplayName(DayStyle.NARROW, Locale.ENGLISH), GlanceModifier.defaultWeight(),
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp, textAlign = TextAlign.Center))
                    }
                }
                // The weeks share the height, so a taller widget spreads the month instead of leaving space below.
                (0 until weeks).forEach { w -> Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) {
                    Week(context, (0..6).map { start.plusDays((w * 7 + it).toLong()) }, today, today.month.value, busy, false) } }
            }
        }
    }

    @Composable
    private fun Week(context: Context, days: List<LocalDate>, today: LocalDate, month: Int, busy: (LocalDate) -> Boolean, names: Boolean, circle: Dp = 26.dp) {
        Row(GlanceModifier.fillMaxWidth()) {
            days.forEach { day ->
                Column(GlanceModifier.defaultWeight().padding(vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (names) Text(day.dayOfWeek.getDisplayName(DayStyle.NARROW, Locale.ENGLISH), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp))
                    val isToday = day == today
                    Box(GlanceModifier.size(circle).cornerRadius(circle / 2).let { if (isToday) it.background(GlanceTheme.colors.primary) else it },
                        contentAlignment = Alignment.Center) {
                        Text("${day.dayOfMonth}", style = TextStyle(fontSize = 12.sp, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            color = when { isToday -> GlanceTheme.colors.onPrimary; day.monthValue != month -> GlanceTheme.colors.outline; else -> GlanceTheme.colors.onSurface }))
                    }
                    Box(GlanceModifier.size(4.dp).cornerRadius(2.dp).let { if (busy(day)) it.background(GlanceTheme.colors.tertiary) else it }) {}
                }
            }
        }
    }
}

/** Today's habits with a tick each; an amount counts one more. */
class HabitsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { CurodavWidgetTheme(org.curodav.design.CurodavApp.Mini) { WidgetPanel(open(context, "habits")) { Content(context, latest(context)) } } }
    }

    @Composable
    private fun Content(context: Context, data: Data?) {
        if (data == null) { WidgetEmpty("Open Curodav Mini to connect"); return }
        val habits = data.habits.filter { !it.paused_today && !it.is_avoid && (it.due_today || it.done_today) }.sortedWith(compareBy({ it.done_today }, { it.title.lowercase() }))
        val done = habits.count { it.done_today }
        val step = widgetStep()
        if (step == WidgetStep.Tiny) Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$done/${habits.size}", style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 18.sp, fontWeight = FontWeight.Bold))
            WidgetLine("habits", secondary = true, size = 11.sp)
        } else Column(GlanceModifier.fillMaxSize()) {
            WidgetTitle(if (habits.isEmpty()) "Habits" else "Habits, $done of ${habits.size}")
            if (habits.isEmpty()) WidgetLine("Nothing due today", secondary = true)
            val rows = when (step) { WidgetStep.Wide, WidgetStep.Long -> 1; WidgetStep.Small, WidgetStep.Medium -> 3; WidgetStep.Tall -> 7; else -> 10 }
            habits.take(rows).forEach { h ->
                val tick = actionRunCallback<TickHabit>(actionParametersOf(TickHabit.Uid to h.uid))
                // An amount not reached yet shows how far it is; a tap counts one more.
                if (h.is_quantity && !h.done_today) WidgetRow("${habitAmount(h.today_value)}/${habitAmount(h.target)}", h.title, tick, leadWidth = WidgetLead)
                else WidgetCheckRow(h.done_today, h.title, tick)
            }
            if (habits.size > rows) WidgetLine("and ${habits.size - rows} more", secondary = true, size = 11.sp)
        }
    }
}

/**
 * The whole day in one widget: what is left of today's events, the tasks due (late ones first, marked) and the habits
 * still to do, each ticked where it stands. Tiny shows how much is left; a line shows the next thing and the counts.
 */
class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(WidgetSizes.all)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { CurodavWidgetTheme(org.curodav.design.CurodavApp.Mini) { WidgetPanel(open(context, "agenda")) { Content(context, latest(context)) } } }
    }

    @Composable
    private fun Content(context: Context, data: Data?) {
        if (data == null) { WidgetEmpty("Open Curodav Mini to connect"); return }
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val open = data.tasks.filter { !it.finished }
        val events = entries(data, today, 1, now).filter { it.task == null }
        val late = Agenda.overdue(open, today).map { t -> Entry(today, "late", t.title.ifBlank { "Task" }, t.uid, "") }
        val due = entries(data, today, 1, now).filter { it.task != null }
        val tasks = late + due.filter { d -> late.none { it.task == d.task } }
        val habits = data.habits.filter { !it.paused_today && !it.is_avoid && it.due_today && !it.done_today }.sortedBy { it.title.lowercase() }
        val left = events.size + tasks.size + habits.size
        val step = widgetStep()
        val counts = listOfNotNull(
            events.size.takeIf { it > 0 }?.let { if (it == 1) "1 event" else "$it events" },
            tasks.size.takeIf { it > 0 }?.let { if (it == 1) "1 task" else "$it tasks" },
            habits.size.takeIf { it > 0 }?.let { if (it == 1) "1 habit" else "$it habits" },
        ).joinToString(", ").ifEmpty { "Nothing left today" }
        when (step) {
            WidgetStep.Tiny -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                if (left == 0) WidgetLine("All done", secondary = true, size = 12.sp)
                else {
                    Text("$left", style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    WidgetLine("left", secondary = true, size = 11.sp)
                }
            }
            WidgetStep.Wide, WidgetStep.Long -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                val next = events.firstOrNull() ?: tasks.firstOrNull()
                WidgetTitle(next?.let { "${if (it.task == null) it.lead else "Task"} · ${it.title}" } ?: habits.firstOrNull()?.title ?: "Today")
                WidgetLine(counts, secondary = true, size = 12.sp)
            }
            else -> Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) {
                        WidgetTitle(today.format(DateTimeFormatter.ofPattern(if (step == WidgetStep.Small) "EEE d MMM" else "EEEE d MMMM", Locale.ENGLISH)))
                        if (step != WidgetStep.Small) WidgetLine(counts, secondary = true, size = 11.sp)
                    }
                    if (step != WidgetStep.Small) WidgetIconButton(org.curodav.design.R.drawable.widget_add, "New task or event", open(context, "new"))
                }
                Spacer(GlanceModifier.height(6.dp))
                if (left == 0) WidgetLine("Nothing left today", secondary = true)
                var rows = when (step) { WidgetStep.Small, WidgetStep.Medium -> 3; WidgetStep.Tall -> 6; else -> 10 }
                val shown = rows
                // Events first, as they keep their time; then tasks, then habits.
                events.take(rows).forEach { EntryLine(context, it) }
                rows -= minOf(rows, events.size)
                tasks.take(rows).forEach { t ->
                    WidgetCheckRow(false, t.title, actionRunCallback<TickTask>(actionParametersOf(TickTask.Uid to t.task!!)), trailing = t.lead)
                }
                rows -= minOf(rows, tasks.size)
                habits.take(rows).forEach { h ->
                    val tick = actionRunCallback<TickHabit>(actionParametersOf(TickHabit.Uid to h.uid))
                    if (h.is_quantity) WidgetRow("${habitAmount(h.today_value)}/${habitAmount(h.target)}", h.title, tick, leadWidth = WidgetLead) else WidgetCheckRow(false, h.title, tick)
                }
                if (left > shown) WidgetLine("and ${left - shown} more", secondary = true, size = 11.sp)
            }
        }
    }
}

/** An amount short enough for the first column: 2000 is "2k", 1500 is "1.5k". */
internal fun habitAmount(v: Double): String = when {
    v >= 1000 -> "%.1f".format(Locale.ENGLISH, v / 1000).removeSuffix(".0") + "k"
    v == Math.floor(v) -> v.toLong().toString()
    else -> "%.1f".format(Locale.ENGLISH, v)
}

/** What one tap adds to an amount: 1 up to a target of 10, then a round tenth of it (2,000 ml goes up by 200). */
internal fun habitStep(target: Double): Double {
    if (target <= 10) return 1.0
    val tenth = target / 10
    val power = Math.pow(10.0, Math.floor(Math.log10(tenth)))
    return listOf(1.0, 2.0, 5.0, 10.0).map { it * power }.first { it >= tenth * 0.75 }
}

/** A tick in a widget is queued on the phone and sent at once when the server is reachable. */
private suspend fun sendNow(context: Context) {
    val connection = ConnectionStore(context).load() ?: return
    Widgets.refresh(context)
    val client = CurodavClient(connection)
    try {
        Pending.send(context, client)
        PhoneReminders.reschedule(context)
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
    } finally {
        client.close()
        Widgets.refresh(context)
    }
}

class TickTask : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val task = PhoneReminders.data(context).tasks.firstOrNull { it.uid == parameters[Uid] } ?: return
        Pending.change(context, task, JsonObject(mapOf("status" to JsonPrimitive("done"))))
        sendNow(context)
    }

    companion object { val Uid = ActionParameters.Key<String>("uid") }
}

class TickHabit : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val habit = PhoneReminders.data(context).habits.firstOrNull { it.uid == parameters[Uid] } ?: return
        val value = when { habit.is_quantity -> habit.today_value + habitStep(habit.target); habit.done_today -> 0.0; else -> 1.0 }
        Pending.day(context, habit, habit.uid, habit.today, value)
        sendNow(context)
    }

    companion object { val Uid = ActionParameters.Key<String>("habit") }
}

class AgendaWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = AgendaWidget() }
class MonthWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MonthWidget() }
class HabitsWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = HabitsWidget() }
class TodayWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }
