package com.callmetrinity.fuoco.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callmetrinity.fuoco.ui.Icon
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Screen
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeRadii
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType

@Composable
fun Text(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = style.color,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Unspecified,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.merge(color = color, textAlign = align),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun IconButton(
    icon: String,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    box: Dp = 44.dp,
    color: Color = ForgeColors.textPrimary,
    filled: Boolean = false,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.86f else 1f, spring(Spring.DampingRatioMediumBouncy, 380f), label = "press")
    Box(
        modifier
            .size(box)
            .clip(CircleShape)
            .clickable(interactions, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, Modifier.scale(scale), size, color, filled)
    }
}

@Composable
fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = null,
    enabled: Boolean = true,
    outlined: Boolean = false,
) {
    val content = when {
        !enabled -> ForgeColors.textMuted
        outlined -> ForgeColors.accentLabel
        else -> ForgeColors.onAccent
    }
    val shape = RoundedCornerShape(ForgeRadii.md)
    Row(
        modifier
            .height(46.dp)
            .clip(shape)
            .then(
                when {
                    outlined -> Modifier.border(1.dp, ForgeColors.borderStrong, shape)
                    enabled -> Modifier.background(ForgeColors.accent)
                    else -> Modifier.background(ForgeColors.surface)
                },
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = ForgeSpacing.xl),
        horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, size = 20.dp, color = content)
        Text(label, ForgeType.heading, color = content, maxLines = 1)
    }
}

/** En-tête des quatre onglets : grand titre, recherche et réglages. */
@Composable
fun TabHeader(title: String, subtitle: String? = null) {
    val nav = LocalUi.current.nav
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = ForgeSpacing.xxl, end = ForgeSpacing.md, top = ForgeSpacing.md, bottom = ForgeSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, ForgeType.display, Modifier.semantics { heading() }, maxLines = 1)
            if (subtitle != null) {
                Text(subtitle.uppercase(), ForgeType.label, Modifier.padding(top = ForgeSpacing.xs), maxLines = 1)
            }
        }
        IconButton("search", "Rechercher", { nav.open(Screen.Search) })
        IconButton("settings", "Réglages", { nav.open(Screen.Settings) })
    }
}

/** Barre d'un écran empilé : retour, titre facultatif, actions. */
@Composable
fun TopBar(title: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val nav = LocalUi.current.nav
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = ForgeSpacing.md, vertical = ForgeSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton("arrow_back", "Retour", onBack ?: nav::back)
        Text(
            title.orEmpty(),
            ForgeType.title,
            Modifier.weight(1f).padding(horizontal = ForgeSpacing.sm).semantics { if (title != null) heading() },
            maxLines = 1,
        )
        actions()
    }
}

@Composable
fun SectionLabel(label: String, modifier: Modifier = Modifier) {
    Text(
        label.uppercase(),
        ForgeType.label,
        modifier
            .fillMaxWidth()
            .padding(start = ForgeSpacing.xxl, end = ForgeSpacing.xxl, top = ForgeSpacing.xl, bottom = ForgeSpacing.sm)
            .semantics { heading() },
        ForgeColors.accentLabel,
    )
}

/** Message centré d'un écran vide ou bloqué. */
@Composable
fun StateMessage(
    icon: String,
    text: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Column(
        modifier.padding(horizontal = ForgeSpacing.xxl, vertical = 48.dp),
        verticalArrangement = Arrangement.spacedBy(ForgeSpacing.lg, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, size = 40.dp, color = ForgeColors.textMuted)
        Text(text, ForgeType.body, align = TextAlign.Center)
        if (action != null) PrimaryButton(action, onAction)
    }
}

/** Ligne de menu ou de réglage : icône, libellé, précision, élément de droite. */
@Composable
fun MenuRow(
    icon: String,
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    hint: String? = null,
    iconColor: Color = ForgeColors.accentIcon,
    iconFilled: Boolean = false,
    labelColor: Color = ForgeColors.textPrimary,
    padding: Dp = ForgeSpacing.lg,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ForgeRadii.sm))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 52.dp)
            .padding(horizontal = padding, vertical = ForgeSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = 22.dp, color = iconColor, filled = iconFilled)
        Column(Modifier.weight(1f)) {
            Text(label, ForgeType.heading, color = labelColor, maxLines = 1)
            if (hint != null) {
                Text(hint, hintStyle, Modifier.padding(top = 2.dp), maxLines = 2)
            }
        }
        trailing()
    }
}

val hintStyle = ForgeType.body.copy(fontSize = 12.sp, color = ForgeColors.textMuted)

@Composable
fun <T> SegmentedControl(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val index = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = ForgeSpacing.xxl).height(40.dp)) {
        val width = maxWidth / options.size
        val x by animateDpAsState(width * index, spring(stiffness = 320f), label = "segment")
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(1.dp).background(ForgeColors.border))
        Box(Modifier.align(Alignment.BottomStart).offset(x = x).size(width, 2.dp).background(ForgeColors.accent))
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, (value, label) ->
                Box(
                    Modifier
                        .width(width)
                        .height(40.dp)
                        .selectable(selected = i == index, role = Role.Tab) { onSelect(value) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        ForgeType.heading.copy(fontSize = 13.sp),
                        color = if (i == index) ForgeColors.accentLabel else ForgeColors.textMuted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun Switch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String) {
    val x by animateDpAsState(if (checked) 22.dp else 2.dp, label = "switch")
    Box(
        Modifier
            .size(46.dp, 26.dp)
            .clip(CircleShape)
            .background(if (checked) ForgeColors.accent else ForgeColors.borderStrong)
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = x).size(22.dp).background(ForgeColors.textPrimary, CircleShape))
    }
}

@Composable
fun CheckMark(checked: Boolean, modifier: Modifier = Modifier) {
    val scale by animateFloatAsState(if (checked) 1f else 0f, spring(0.6f, 380f), label = "check")
    val shape = RoundedCornerShape(ForgeRadii.sm)
    Box(modifier.size(24.dp).border(2.dp, ForgeColors.borderStrong, shape), contentAlignment = Alignment.Center) {
        if (scale > 0f) {
            Box(Modifier.fillMaxSize().scale(scale).background(ForgeColors.accent, shape), contentAlignment = Alignment.Center) {
                Icon("check", size = 16.dp, color = ForgeColors.onAccent)
            }
        }
    }
}

@Composable
fun TextInput(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    icon: String? = null,
    secret: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailing: @Composable () -> Unit = {},
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        textStyle = ForgeType.heading.copy(fontSize = 15.sp),
        singleLine = true,
        cursorBrush = SolidColor(ForgeColors.accent),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
    ) { field ->
        Row(
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .background(ForgeColors.surface, RoundedCornerShape(ForgeRadii.md))
                .border(1.dp, ForgeColors.border, RoundedCornerShape(ForgeRadii.md))
                .padding(start = ForgeSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, size = 20.dp, color = ForgeColors.textMuted)
            Box(Modifier.weight(1f)) {
                if (value.text.isEmpty()) {
                    Text(placeholder, ForgeType.body.copy(fontSize = 15.sp), color = ForgeColors.textMuted, maxLines = 1)
                }
                field()
            }
            trailing()
        }
    }
}

@Composable
fun SearchField(
    query: TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    TextInput(
        value = query,
        onValueChange = onQueryChange,
        placeholder = placeholder,
        modifier = modifier,
        icon = "search",
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        trailing = {
            if (query.text.isNotEmpty()) {
                IconButton("close", "Effacer la recherche", { onQueryChange(TextFieldValue()) }, size = 20.dp)
            }
        },
    )
}
