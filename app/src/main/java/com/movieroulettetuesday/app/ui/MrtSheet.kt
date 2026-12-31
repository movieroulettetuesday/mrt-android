package com.movieroulettetuesday.app.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing

/** Test tags shared by every modal bottom sheet's chrome. */
object SheetChrome {
    const val DRAG_HANDLE = "sheet-drag-handle"
    const val CLOSE = "sheet-close"
}

/**
 * The app's one modal bottom sheet (1.4 HIG parity): Material 3 [ModalBottomSheet] with the shared
 * drag handle, 20 dp top corners ([MrtRadius.sheetShape]) and the default 640 dp max width.
 * Every sheet in the app goes through here so the chrome stays consistent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MrtModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = MrtRadius.sheetShape,
        dragHandle = { BottomSheetDefaults.DragHandle(Modifier.testTag(SheetChrome.DRAG_HANDLE)) },
        content = content,
    )
}

/**
 * Shared sheet header: the title (wraps at large font scales, never clipped by the control) and a
 * trailing Close / Done text button with a 48 dp touch target.
 */
@Composable
fun MrtSheetHeader(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    closeLabel: String = "Close",
    closeTag: String = SheetChrome.CLOSE,
    titleTag: String? = null,
    titleStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleLarge,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = MrtSpacing.minTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            Modifier.weight(1f).padding(end = MrtSpacing.sm).semantics { heading() }
                .then(if (titleTag != null) Modifier.testTag(titleTag) else Modifier),
            style = titleStyle,
            fontWeight = FontWeight.Bold,
        )
        TextButton(onClose, Modifier.testTag(closeTag).heightIn(min = MrtSpacing.minTouchTarget)) { Text(closeLabel) }
    }
}
