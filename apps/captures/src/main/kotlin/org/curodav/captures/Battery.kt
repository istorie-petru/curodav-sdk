package org.curodav.captures

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavValueRow

/**
 * Backup runs in the background for hours; many phones stop such work unless the app is let off battery optimisation. The app
 * asks once, explained first, when backup is first turned on, and Backup settings shows the state with a way to ask again.
 */
object Battery {
    fun exempt(context: Context): Boolean = (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)

    // Asking directly is allowed for apps whose core job is background sync; Curodav is not on Google Play.
    @SuppressLint("BatteryLife")
    fun request(context: Context): Intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))

    /** The phone's own list, when the direct question is not offered (some phones refuse it). */
    fun list(): Intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
}

/** One asker per screen: [ask] shows the one-line explanation, then Android's question; [exempt] follows the answer. */
class BatteryAsk(val exempt: Boolean, val ask: () -> Unit)

@Composable
fun rememberBatteryAsk(): BatteryAsk {
    val context = LocalContext.current
    var exempt by remember { mutableStateOf(Battery.exempt(context)) }
    var explaining by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { exempt = Battery.exempt(context) }
    if (explaining) CurodavConfirmDialog("Let backup run in the background?",
        "Android may stop a long backup to save battery. Allowing Captures to run unrestricted lets it finish; it still waits for Wi-Fi and charging as you set.",
        "Continue", onConfirm = {
            explaining = false
            runCatching { launcher.launch(Battery.request(context)) }.onFailure { runCatching { launcher.launch(Battery.list()) } }
        }, onDismiss = { explaining = false })
    return BatteryAsk(exempt) { if (!Battery.exempt(context)) explaining = true else exempt = true }
}

/** The row in Backup settings. */
@Composable
fun BatteryRow(battery: BatteryAsk) {
    CurodavValueRow("Battery optimisation", if (battery.exempt) "Off for Captures: backup can finish in the background" else "On: Android may pause backup. Tap to allow") {
        battery.ask()
    }
}
