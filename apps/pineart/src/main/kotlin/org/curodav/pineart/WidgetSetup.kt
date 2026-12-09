/** Which pictures a picture widget shows, all of them or one board's, and how the widget looks. */
package org.curodav.pineart

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavTheme
import org.curodav.design.WidgetStyles
import org.curodav.design.WidgetStyleChooser
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavButton
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import org.curodav.sdk.ArtCollection

class WidgetSetupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widget = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
        setResult(Activity.RESULT_CANCELED, result)
        val mine = widget != AppWidgetManager.INVALID_APPWIDGET_ID &&
            AppWidgetManager.getInstance(this).getAppWidgetInfo(widget)?.provider?.packageName == packageName
        if (!mine) { finish(); return }
        val app = org.curodav.design.CurodavApp.Pineart
        var board by mutableStateOf(WidgetChoice.board(this, widget))
        var style by mutableStateOf(WidgetStyles.load(this, widget))
        fun done() {
            WidgetChoice.set(this, widget, board)
            WidgetStyles.save(this, widget, style)
            lifecycleScope.launch {
                PictureWidget().update(this@WidgetSetupActivity, GlanceAppWidgetManager(this@WidgetSetupActivity).getGlanceIdBy(widget))
                setResult(Activity.RESULT_OK, result)
                finish()
            }
        }
        setContent {
            CurodavTheme(app = app) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val art by produceState<ArtCollection?>(null) { value = widgetArt(applicationContext) ?: ArtCollection() }
                    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            CurodavSectionHeader("Show pictures from")
                            // Boards with nothing the widget may show are left out.
                            val boards = art?.let { a -> a.boards.filter { widgetPictures(a, it.uid).isNotEmpty() } }.orEmpty()
                            (listOf("" to "All pictures") + boards.map { it.uid to it.name }).forEach { (uid, name) ->
                                ListItem(headlineContent = { Text(name) }, leadingContent = { RadioButton(uid == board, null) }, modifier = Modifier.clickable { board = uid })
                            }
                            WidgetStyleChooser(style, app) { style = it }
                        }
                        CurodavButton("Done", { done() }, Modifier.fillMaxWidth().padding(CurodavSpacing.Lg))
                    }
                }
            }
        }
    }
}
