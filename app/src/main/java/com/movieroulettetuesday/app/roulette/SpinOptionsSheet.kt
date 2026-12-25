package com.movieroulettetuesday.app.roulette

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import com.movieroulettetuesday.app.taste.SpinOptions

/** The sliders (Tune) button on the Roulette header: the entry point to [SpinOptionsSheet]. Distinct from the Settings gear, matching iOS `slider.horizontal.3`. */
@Composable
fun SpinOptionsButton(onClick: () -> Unit) {
    IconButton(onClick, Modifier.testTag("roulette-spin-options")) {
        Icon(Icons.Filled.Tune, contentDescription = "Spin options")
    }
}

/**
 * Spin options (sliders button on Roulette; iOS mockup `rewatch.png` frame 2): Spin for me, Include rewatches,
 * Only my services. Everything is off by default, so a classic spin stays the default and stays fair.
 * Spin for me and Include rewatches are hidden while Personalize for me is off (a classic spin runs).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpinOptionsSheet(
    options: SpinOptions,
    personalize: Boolean,
    hasServices: Boolean,
    onChange: (SpinOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SpinOptionsContent(options, personalize, hasServices, onChange, onDismiss)
    }
}

@Composable
fun SpinOptionsContent(
    options: SpinOptions,
    personalize: Boolean,
    hasServices: Boolean,
    onChange: (SpinOptions) -> Unit,
    onDone: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp)
            .padding(bottom = 24.dp)
            .testTag("spin-options"),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Spin options", Modifier.semantics { heading() }.testTag("spin-options-title"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            TextButton(onDone, Modifier.testTag("spin-options-done")) { Text("Done") }
        }
        if (personalize) {
            OptionRow(SpinOptions.SPIN_FOR_ME_TITLE, SpinOptions.SPIN_FOR_ME_DETAIL, options.spinForMe, true, "spin-option-for-me") {
                onChange(options.copy(spinForMe = it))
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            OptionRow(SpinOptions.REWATCH_TITLE, SpinOptions.REWATCH_DETAIL, options.includeRewatches, options.spinForMe, "spin-option-rewatch") {
                onChange(options.copy(includeRewatches = it))
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        }
        OptionRow(
            SpinOptions.SERVICES_TITLE,
            if (hasServices) SpinOptions.SERVICES_DETAIL else SpinOptions.SERVICES_NEEDS_PICK,
            options.onlyMyServices && hasServices,
            hasServices,
            "spin-option-services",
        ) { onChange(options.copy(onlyMyServices = it)) }
        if (!personalize) {
            Text(
                "Turn on Personalize for me in Settings to use Spin for me.",
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("spin-options-personalize-off"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            SpinOptions.FOOTER,
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp).testTag("spin-options-footer"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OptionRow(title: String, detail: String, checked: Boolean, enabled: Boolean, tag: String, onToggle: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(detail) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onToggle)
            .testTag(tag),
    )
}
