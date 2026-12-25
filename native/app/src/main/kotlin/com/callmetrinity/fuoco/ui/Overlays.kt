package com.callmetrinity.fuoco.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.TextInput
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeRadii
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DialogAction(val label: String, val destructive: Boolean = false, val onClick: () -> Unit)

/** Messages, feuilles et dialogues : ouverts d'un appel, affichés par [OverlayHost]. */
@Stable
class Overlays {
    class Toast(val message: String, val icon: String)
    class Sheet(val title: String, val content: @Composable ColumnScope.() -> Unit)
    class Confirmation(val title: String, val text: String, val actions: List<DialogAction>, val dismissLabel: String)
    class Prompt(val title: String, val initial: String, val action: String, val onSubmit: (String) -> Unit)

    internal var toast by mutableStateOf<Toast?>(null)
    internal var sheet by mutableStateOf<Sheet?>(null)
        private set
    internal var confirmation by mutableStateOf<Confirmation?>(null)
    internal var prompt by mutableStateOf<Prompt?>(null)

    fun toast(message: String, icon: String) {
        toast = Toast(message, icon)
    }

    fun sheet(title: String, content: @Composable ColumnScope.() -> Unit) {
        sheet = Sheet(title, content)
    }

    fun closeSheet() {
        sheet = null
    }

    fun confirm(title: String, text: String, vararg actions: DialogAction, dismissLabel: String = "Annuler") {
        confirmation = Confirmation(title, text, actions.toList(), dismissLabel)
    }

    fun prompt(title: String, action: String, initial: String = "", onSubmit: (String) -> Unit) {
        prompt = Prompt(title, initial, action, onSubmit)
    }
}

@Composable
fun OverlayHost(overlays: Overlays, toastOffset: Dp) {
    SheetHost(overlays)
    overlays.confirmation?.let { ConfirmationDialog(it) { overlays.confirmation = null } }
    overlays.prompt?.let { PromptDialog(it) { overlays.prompt = null } }
    ToastHost(overlays, toastOffset)
}

@Composable
private fun SheetHost(overlays: Overlays) {
    val sheet = overlays.sheet
    BackHandler(enabled = sheet != null, onBack = overlays::closeSheet)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(sheet != null, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(interactionSource = null, indication = null, onClickLabel = "Fermer", onClick = overlays::closeSheet),
            )
        }
        AnimatedContent(
            targetState = sheet,
            transitionSpec = { slideInVertically { it } togetherWith slideOutVertically { it } using null },
            contentAlignment = Alignment.BottomCenter,
            label = "sheet",
        ) { shown ->
            if (shown != null) SheetBody(shown, overlays::closeSheet) else Box(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SheetBody(sheet: Overlays.Sheet, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var height by remember { mutableIntStateOf(0) }
    Column(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { height = it.height }
            .offset { IntOffset(0, offset.value.toInt()) }
            .clip(RoundedCornerShape(topStart = ForgeRadii.lg, topEnd = ForgeRadii.lg))
            .background(ForgeColors.surface)
            // Absorbe les taps qui passeraient au fond.
            .clickable(interactionSource = null, indication = null) {}
            .navigationBarsPadding()
            .padding(horizontal = ForgeSpacing.sm)
            .padding(bottom = ForgeSpacing.sm),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta ->
                        scope.launch { offset.snapTo((offset.value + delta).coerceAtLeast(0f)) }
                    },
                    onDragStopped = { velocity ->
                        if (offset.value > height * 0.3f || velocity > 900) onClose() else offset.animateTo(0f)
                    },
                )
                .padding(top = ForgeSpacing.sm, bottom = ForgeSpacing.md),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(36.dp, 4.dp)
                    .background(ForgeColors.borderStrong, RoundedCornerShape(ForgeRadii.pill)),
            )
            Text(
                sheet.title.uppercase(),
                ForgeType.label,
                Modifier.padding(start = ForgeSpacing.lg, end = ForgeSpacing.lg, top = ForgeSpacing.md),
                ForgeColors.textMuted,
                maxLines = 1,
            )
        }
        sheet.content(this)
    }
}

@Composable
private fun ToastHost(overlays: Overlays, offset: Dp) {
    val toast = overlays.toast
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2_500)
            overlays.toast = null
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(bottom = offset, start = ForgeSpacing.xxl, end = ForgeSpacing.xxl),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedContent(
            targetState = toast,
            transitionSpec = {
                (fadeIn() + slideInVertically { it / 2 }) togetherWith fadeOut(tween(120)) using null
            },
            contentAlignment = Alignment.Center,
            label = "toast",
        ) { shown ->
            if (shown != null) {
                Row(
                    Modifier
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .background(Color(0xFF2A221D), RoundedCornerShape(ForgeRadii.pill))
                        .padding(horizontal = ForgeSpacing.lg, vertical = ForgeSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(shown.icon, size = 18.dp, color = ForgeColors.accentIcon)
                    Text(shown.message, ForgeType.body, color = ForgeColors.textPrimary, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun DialogCard(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(ForgeColors.surface, RoundedCornerShape(ForgeRadii.lg))
                .padding(ForgeSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(ForgeSpacing.md),
        ) {
            Text(title, ForgeType.heading.copy(fontSize = 17.sp))
            content()
        }
    }
}

@Composable
private fun DialogButton(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        ForgeType.heading,
        Modifier
            .clip(RoundedCornerShape(ForgeRadii.sm))
            .clickable(onClick = onClick)
            .padding(horizontal = ForgeSpacing.md, vertical = ForgeSpacing.md),
        color,
    )
}

@Composable
private fun ConfirmationDialog(confirmation: Overlays.Confirmation, onDismiss: () -> Unit) {
    DialogCard(confirmation.title, onDismiss) {
        Text(confirmation.text, ForgeType.body)
        FlowRow(Modifier.align(Alignment.End)) {
            DialogButton(confirmation.dismissLabel, ForgeColors.textSecondary, onDismiss)
            for (action in confirmation.actions) {
                DialogButton(action.label, if (action.destructive) ForgeColors.danger else ForgeColors.accentLabel) {
                    onDismiss()
                    action.onClick()
                }
            }
        }
    }
}

@Composable
private fun PromptDialog(prompt: Overlays.Prompt, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(prompt.initial, TextRange(0, prompt.initial.length))) }
    val focus = remember { FocusRequester() }
    val submit = {
        val text = value.text.trim()
        if (text.isNotEmpty()) {
            onDismiss()
            prompt.onSubmit(text)
        }
    }
    DialogCard(prompt.title, onDismiss) {
        LaunchedEffect(Unit) { focus.requestFocus() }
        TextInput(
            value = value,
            onValueChange = { value = it },
            placeholder = "Nom",
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions { submit() },
        )
        Row(Modifier.align(Alignment.End)) {
            DialogButton("Annuler", ForgeColors.textSecondary, onDismiss)
            DialogButton(
                prompt.action,
                if (value.text.isBlank()) ForgeColors.textMuted else ForgeColors.accentLabel,
                submit,
            )
        }
    }
}
