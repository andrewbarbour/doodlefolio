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
import com.boox.day.editor.ui.CardTyping
import com.boox.day.ui.theme.EInkTheme

/** Preferences card "DoodleFolio keyboard" (Dec 2026, editor/ui/CardKeyboard). */
@Composable
fun AppKeyboardSetting() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(GlobalAppSettings.current.appKeyboard) }

    SettingCard(
        title = "DoodleFolio keyboard",
        description = "Write or type in a panel at the bottom of the screen in tasks, voice notes and " +
            "document comments. When it's off, the tablet's keyboard opens there instead."
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (enabled) "DoodleFolio keyboard" else "Tablet's keyboard",
                fontSize = EInkTheme.Typography.bodyMedium,
                color = EInkTheme.Colors.darkGray
            )
            EInkToggle(
                checked = enabled,
                onCheckedChange = { on ->
                    enabled = on
                    if (on) CardTyping.bringBack(context)
                    KvProxy(context).setAppSettings(GlobalAppSettings.current.copy(appKeyboard = on))
                }
            )
        }
        // Gboard answers the pen with its small toolbar, unless its own setting says otherwise
        if (!enabled) Text(
            text = "If the pen opens only a small toolbar, turn on \"Show on-screen keyboard\" in Gboard's " +
                "settings, under \"Write in text fields\".",
            fontSize = EInkTheme.Typography.bodyMedium,
            color = EInkTheme.Colors.darkGray
        )
    }
}
