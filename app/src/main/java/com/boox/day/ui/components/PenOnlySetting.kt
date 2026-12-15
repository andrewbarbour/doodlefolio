package com.boox.day.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.boox.day.data.datastore.GlobalAppSettings
import com.boox.day.data.db.KvProxy
import com.boox.day.ui.theme.EInkTheme

/** Preferences card "Pen only" (Dec 2026, compat/PenOnlyTouch). */
@Composable
fun PenOnlySetting() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(GlobalAppSettings.current.penOnlyTouch) }

    SettingCard(
        title = "Pen only",
        description = "Ignore finger touches everywhere in the app, so a hand resting on the screen " +
            "can't press buttons or close a popup. The keyboard still works with fingers. It starts once " +
            "the pen has touched the screen; if the pen is lost, restart the app to use fingers again."
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (enabled) "Pen only" else "Pen and fingers",
                fontSize = EInkTheme.Typography.bodyMedium,
                color = EInkTheme.Colors.darkGray
            )
            EInkToggle(
                checked = enabled,
                onCheckedChange = { on ->
                    enabled = on
                    KvProxy(context).setAppSettings(GlobalAppSettings.current.copy(penOnlyTouch = on))
                }
            )
        }
    }
}
