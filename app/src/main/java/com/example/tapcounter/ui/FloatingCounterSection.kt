package com.example.tapcounter.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tapcounter.floating.FloatingCounterService
import com.example.tapcounter.floating.FloatingPrefs

/** Settings card: a small pad that floats over other apps so one hand can count with the screen only. */
@Composable
fun FloatingCounterSection() {
    val context = LocalContext.current
    val prefs = remember { FloatingPrefs(context) }
    val running by FloatingCounterService.running.collectAsStateWithLifecycle()

    var mode by remember { mutableIntStateOf(prefs.mode) }
    var sizeDp by remember { mutableIntStateOf(prefs.sizeDp) }
    var opacity by remember { mutableIntStateOf(prefs.opacityPct) }
    var showNumber by remember { mutableStateOf(prefs.showNumber) }
    var locked by remember { mutableStateOf(prefs.positionLocked) }

    SectionCard(
        "Floating counter",
        "Count with just the screen while you watch a video or write with the other hand. A small pad floats over any app: touch it = +1.",
    ) {
        SwitchRow("Show the floating counter", running) { on ->
            if (!on) {
                FloatingCounterService.stop(context)
            } else if (!FloatingCounterService.canDraw(context)) {
                Toast.makeText(
                    context,
                    "Allow \"Display over other apps\" for this app, come back, then turn this on.",
                    Toast.LENGTH_LONG,
                ).show()
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)),
                )
            } else {
                FloatingCounterService.start(context)
            }
        }
        Text("Shape", style = MaterialTheme.typography.labelMedium)
        SegmentedControl(listOf("Round button", "Side strip"), mode) { i ->
            mode = i
            prefs.mode = i
        }
        Text(
            if (mode == FloatingPrefs.MODE_STRIP) {
                "The strip is tall: touch it anywhere, without looking. Drag it to the left or right side."
            } else {
                "A round button with the ring and the number. Drag it where your thumb rests."
            },
            style = MaterialTheme.typography.bodySmall,
        )
        IntSlider("Size", sizeDp, 56..140, "dp") { v ->
            sizeDp = v
            prefs.sizeDp = v
        }
        IntSlider("See-through (higher = easier to see)", opacity, 20..100, "%") { v ->
            opacity = v
            prefs.opacityPct = v
        }
        SwitchRow("Show the number (off = only the ring, more private)", showNumber) { v ->
            showNumber = v
            prefs.showNumber = v
        }
        SwitchRow("Lock the position (counts the instant you touch)", locked) { v ->
            locked = v
            prefs.positionLocked = v
        }
        OutlinedButton(
            onClick = { prefs.resetPositions() },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Put it back in the default place") }
        OutlinedButton(
            onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Keep it running (battery settings)") }
        Text(
            "Counts go to the open counter, with the same history and mala as the main screen. Turn it off from this switch or the Stop button in the notification. Some phones (Xiaomi, Oppo, Vivo) also need Battery > No restrictions for this app so they do not close it.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
