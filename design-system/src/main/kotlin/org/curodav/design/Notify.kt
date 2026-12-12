package org.curodav.design

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext

/** One channel of an app: each kind of notification has its own, so it can be silenced alone in the system settings. */
data class CurodavChannel(val id: String, val name: String, val description: String, val important: Boolean = false)

/** The notification look of every app: the app's monochrome mark, the brand green, grouped per app. */
object CurodavNotify {
    const val BRAND = 0xFF006B33.toInt()

    /** Makes the channels, each with a quiet twin ("<id>.quiet") used for Silent and during quiet hours, and lists them on the Notifications page. */
    fun channels(context: Context, channels: List<CurodavChannel>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        channels.forEach { c ->
            manager.createNotificationChannel(NotificationChannel(c.id, c.name, if (c.important) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = c.description })
            manager.createNotificationChannel(NotificationChannel(quiet(c.id), "${c.name}, silent", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "${c.description}. Used when it is set to Silent, and in quiet hours." })
        }
        CurodavSettingsStore.rememberChannels(context, channels)
    }

    fun quiet(channel: String) = "$channel.quiet"

    /**
     * The notification as the person's rules want it: null when its kind is Off, moved to the quiet twin channel when it is
     * Silent or the quiet hours are on, as it is otherwise.
     */
    fun ruled(context: Context, notification: Notification): Notification? {
        val channel = notification.channelId ?: return notification
        if (channel.endsWith(".quiet")) return notification
        val prefs = CurodavSettingsStore.get(context)
        val now = java.time.LocalTime.now().let { it.hour * 60 + it.minute }
        return when {
            prefs.rule(channel) == NotifyRule.Off -> null
            prefs.rule(channel) == NotifyRule.Silent || prefs.quietAt(now) -> {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager.getNotificationChannel(quiet(channel)) == null) notification
                else Notification.Builder.recoverBuilder(context, notification).setChannelId(quiet(channel)).build()
            }
            else -> notification
        }
    }

    fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** The app's own icon colour, so a notification is tinted like the app that sent it. */
    fun color(context: Context): Int = context.resources.getIdentifier("ic_launcher_background", "color", context.packageName)
        .takeIf { it != 0 }?.let { context.getColor(it) } ?: BRAND

    fun builder(context: Context, channel: String, icon: Int, group: String): Notification.Builder =
        Notification.Builder(context, channel).setSmallIcon(icon).setColor(color(context)).setGroup(group).setAutoCancel(true).setShowWhen(true)

    /** Shows one notification and keeps the app's notifications bundled once there are several. */
    fun show(context: Context, id: Int, notification: Notification, group: String, icon: Int, appName: String) {
        if (!allowed(context)) return
        val shown = ruled(context, notification) ?: return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.notify(id, shown)
        val ours = manager.activeNotifications.count { it.notification.group == group && it.id != group.hashCode() }
        if (ours > 1) manager.notify(group.hashCode(), Notification.Builder(context, notification.channelId).setSmallIcon(icon).setColor(color(context))
            .setGroup(group).setGroupSummary(true).setSubText(appName).setAutoCancel(true).build())
    }

    fun cancel(context: Context, id: Int) = context.getSystemService(NotificationManager::class.java).cancel(id)
}

/** Asks once for the notification permission (Android 13 and later), the first time a screen with reminders opens. */
@Composable
fun AskForNotifications(key: String = "notifications") {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        val seen = context.getSharedPreferences("asked", Context.MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 && !CurodavNotify.allowed(context) && !seen.getBoolean(key, false)) {
            seen.edit().putBoolean(key, true).apply()
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
