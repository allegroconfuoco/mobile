package com.callmetrinity.fuoco.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.callmetrinity.fuoco.account.ApiException
import com.callmetrinity.fuoco.ui.DialogAction
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.components.PrimaryButton
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.TextButton
import com.callmetrinity.fuoco.ui.components.TextInput
import com.callmetrinity.fuoco.ui.components.TopBar
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlinx.coroutines.launch

/** Longueur imposée par le serveur. */
private const val MIN_PASSWORD = 8

@Composable
fun AccountScreen() {
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    var isNew by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var email by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    // Volontairement pas enregistré avec l'état de l'écran.
    var password by remember { mutableStateOf(TextFieldValue()) }
    var error by remember { mutableStateOf<String?>(null) }
    var isSending by remember { mutableStateOf(false) }
    val canSend = email.text.isNotBlank() && password.text.length >= MIN_PASSWORD && !isSending

    fun signIn(replaceData: Boolean = false) {
        isSending = true
        error = null
        scope.launch {
            try {
                val address = email.text.trim()
                if (isNew) {
                    ui.app.account.signUp(address, password.text, name.text)
                    // Le compte existe : si la suite échoue, il ne reste qu'à se connecter.
                    isNew = false
                }
                if (ui.app.account.signIn(address, password.text, replaceData)) {
                    ui.nav.back()
                    ui.toast("Connecté", "check_circle")
                } else {
                    ui.overlays.confirm(
                        "Changer de compte",
                        "Les playlists et écoutes de ce téléphone appartiennent à un autre compte. Elles seront effacées d’ici et remplacées par celles de $address.",
                        DialogAction("Remplacer", destructive = true) { signIn(replaceData = true) },
                    )
                }
            } catch (e: ApiException) {
                error = e.message
            } finally {
                isSending = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(if (isNew) "Créer un compte" else "Se connecter")
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(ForgeSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(ForgeSpacing.md),
        ) {
            Text(
                "Un compte synchronise playlists et écoutes entre appareils. Il est facultatif, et ta musique reste sur ton téléphone.",
                ForgeType.body,
                Modifier.padding(bottom = ForgeSpacing.sm),
            )
            if (isNew) {
                TextInput(
                    name, { name = it }, "Nom affiché (facultatif)",
                    Modifier.fillMaxWidth().semantics { contentDescription = "Nom affiché" },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                )
            }
            TextInput(
                email, { email = it }, "Email",
                Modifier.fillMaxWidth().semantics {
                    contentDescription = "Email"
                    contentType = ContentType.EmailAddress
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            )
            TextInput(
                password, { password = it }, "Mot de passe ($MIN_PASSWORD caractères minimum)",
                Modifier.fillMaxWidth().semantics {
                    contentDescription = "Mot de passe"
                    contentType = if (isNew) ContentType.NewPassword else ContentType.Password
                },
                secret = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions { if (canSend) signIn() },
            )
            error?.let { Text(it, ForgeType.body, color = ForgeColors.danger) }
            PrimaryButton(
                when {
                    isSending -> "Un instant…"
                    isNew -> "Créer le compte"
                    else -> "Se connecter"
                },
                { signIn() },
                Modifier.fillMaxWidth().padding(top = ForgeSpacing.sm),
                enabled = canSend,
            )
            TextButton(if (isNew) "J’ai déjà un compte" else "Créer un compte", {
                isNew = !isNew
                error = null
            })
        }
    }
}
