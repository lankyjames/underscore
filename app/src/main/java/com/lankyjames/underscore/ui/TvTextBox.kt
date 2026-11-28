package com.lankyjames.underscore.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/**
 * A text box that behaves on a TV: D-pad focus passes over it without popping the keyboard
 * (this keyboard ignores showKeyboardOnFocus = false), OK swaps in the real text field and
 * opens the keyboard, and the keyboard's action key or Up/Down end editing. A focused text
 * field would otherwise keep the arrow keys for its cursor and trap D-pad focus.
 *
 * [onImeAction] runs after editing ends via the keyboard's action key. [startEditing] opens
 * the keyboard straight away (e.g. a rename dialog).
 */
@Composable
fun TvTextBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    startEditing: Boolean = false,
) {
    var editing by remember { mutableStateOf(startEditing) }
    val editor = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val boxFocused by interaction.collectIsFocusedAsState()
    var editorFocused by remember { mutableStateOf(false) }
    val focused = boxFocused || editorFocused
    val shape = RoundedCornerShape(10.dp)

    fun stopEditing() {
        keyboard?.hide()
        editing = false
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(editing) {
        if (editing) {
            withFrameNanos { }
            runCatching { editor.requestFocus() }
            keyboard?.show()
        }
    }

    Box(
        modifier
            .focusRequester(focusRequester)
            .onKeyEvent {
                val ok = it.key == Key.DirectionCenter || it.key == Key.Enter || it.key == Key.NumPadEnter
                if (ok && it.type == KeyEventType.KeyUp && !editing) {
                    editing = true
                    true
                } else {
                    ok // swallow the matching KeyDown too
                }
            }
            .focusable(interactionSource = interaction)
            .background(AmbiencePalette.Surface, shape)
            .border(BorderStroke(if (focused) 3.dp else 1.dp, if (focused) AmbienceTokens.FocusRing else AmbiencePalette.Outline), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (editing) {
            // Cursor at the end, so renaming can start by deleting or appending.
            var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
            BasicTextField(
                value = field,
                onValueChange = {
                    field = it
                    onValueChange(it.text)
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium.copy(color = AmbiencePalette.Linen),
                cursorBrush = SolidColor(AmbiencePalette.Linen),
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                keyboardActions = KeyboardActions(onAny = {
                    stopEditing()
                    onImeAction()
                }),
                modifier = Modifier
                    .focusRequester(editor)
                    .onFocusChanged {
                        if (editorFocused && !it.isFocused) editing = false
                        editorFocused = it.isFocused
                    }
                    .onPreviewKeyEvent {
                        if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (it.key) {
                            Key.DirectionDown -> { stopEditing(); focusManager.moveFocus(FocusDirection.Down) }
                            Key.DirectionUp -> { stopEditing(); focusManager.moveFocus(FocusDirection.Up) }
                            else -> false
                        }
                    },
            )
        } else if (value.isEmpty()) {
            Text(placeholder, style = MaterialTheme.typography.titleMedium, color = AmbienceTokens.TextSecondary.copy(alpha = 0.7f))
        } else {
            Text(value, style = MaterialTheme.typography.titleMedium, color = AmbiencePalette.Linen, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
