package com.keremboylu.partnermobil.features.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.features.AppModel
import com.keremboylu.partnermobil.ui.Card
import com.keremboylu.partnermobil.ui.ErrorBanner
import com.keremboylu.partnermobil.ui.FieldLabel
import com.keremboylu.partnermobil.ui.LinkButton
import com.keremboylu.partnermobil.ui.PageTitle
import com.keremboylu.partnermobil.ui.Palette
import com.keremboylu.partnermobil.ui.PrimaryButton
import com.keremboylu.partnermobil.ui.errorRes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class LoginPage { SignIn, Forgot, Reset, Activate }

@Composable
fun LoginFlow(app: AppModel) {
    var page by rememberSaveable { mutableStateOf(LoginPage.SignIn) }
    BackHandler(enabled = page != LoginPage.SignIn) {
        page = if (page == LoginPage.Reset) LoginPage.Forgot else LoginPage.SignIn
    }
    when (page) {
        LoginPage.SignIn -> SignInScreen(app, onForgot = { page = LoginPage.Forgot }, onInvite = { page = LoginPage.Activate })
        LoginPage.Forgot -> ForgotPasswordScreen(onHaveLink = { page = LoginPage.Reset }, onBack = { page = LoginPage.SignIn })
        LoginPage.Reset -> TokenPasswordScreen(app, activate = false, onDone = { page = LoginPage.SignIn })
        LoginPage.Activate -> TokenPasswordScreen(app, activate = true, onDone = { page = LoginPage.SignIn })
    }
}

@Composable
fun PartnerTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    isError: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = Palette.secondaryText) },
        modifier = modifier.fillMaxWidth(),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        isError = isError,
        singleLine = singleLine,
        minLines = minLines,
        trailingIcon = trailing,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = Palette.fieldBorder,
            focusedBorderColor = Palette.primary,
            errorBorderColor = Palette.danger,
        ),
    )
}

/** MP01 · Sign in with email and password. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SignInScreen(app: AppModel, onForgot: () -> Unit, onInvite: () -> Unit) {
    val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showsPassword by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val canSubmit = email.contains("@") && password.isNotEmpty() && !submitting

    fun submit() {
        if (!canSubmit) return
        submitting = true
        error = null
        scope.launch {
            try {
                app.signIn(email.trim(), password)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = errorRes(e)
            } finally {
                submitting = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(64.dp))
        PageTitle(stringResource(R.string.login_title), stringResource(R.string.login_subtitle))
        app.notice?.let { ErrorBanner(stringResource(it)) }

        FieldLabel(stringResource(R.string.email_address))
        PartnerTextField(
            value = email,
            onValueChange = { email = it },
            placeholder = stringResource(R.string.email_placeholder),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier.semantics { contentType = ContentType.Username + ContentType.EmailAddress },
        )
        FieldLabel(stringResource(R.string.password))
        PartnerTextField(
            value = password,
            onValueChange = { password = it },
            placeholder = stringResource(R.string.password_placeholder),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }),
            visualTransformation = if (showsPassword) VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier.semantics { contentType = ContentType.Password },
            trailing = {
                LinkButton(stringResource(if (showsPassword) R.string.hide else R.string.show), { showsPassword = !showsPassword })
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            LinkButton(stringResource(R.string.forgot_password), onForgot)
        }
        error?.let { ErrorBanner(stringResource(it)) }
        PrimaryButton(stringResource(R.string.sign_in), { submit() }, enabled = canSubmit, loading = submitting)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            LinkButton(stringResource(R.string.have_invitation), onInvite)
        }
    }
}

/** MP02 · The backend sends no email, so the manager shares a reset link instead. */
@Composable
private fun ForgotPasswordScreen(onHaveLink: () -> Unit, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LinkButton("‹ " + stringResource(R.string.back), onBack)
        PageTitle(stringResource(R.string.forgot_title), stringResource(R.string.forgot_subtitle))
        Card {
            Text("1. " + stringResource(R.string.forgot_step1), color = Palette.ink)
            Text("2. " + stringResource(R.string.forgot_step2), color = Palette.ink)
            Text("3. " + stringResource(R.string.forgot_step3), color = Palette.ink)
        }
        PrimaryButton(stringResource(R.string.have_reset_link), onHaveLink)
    }
}

/** New password from a reset link, or account activation from an invitation. */
@Composable
private fun TokenPasswordScreen(app: AppModel, activate: Boolean, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var link by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var doneEmail by remember { mutableStateOf<String?>(null) }

    val token = link.trim().substringAfterLast('#')
    val tooShort = password.isNotEmpty() && password.length < 12
    val mismatch = confirmation.isNotEmpty() && confirmation != password
    val canSubmit = token.isNotEmpty() && password.length >= 12 && password == confirmation && !submitting &&
        (!activate || name.isNotBlank())

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LinkButton("‹ " + stringResource(R.string.back), onDone)
        PageTitle(
            stringResource(if (activate) R.string.activate_title else R.string.reset_title),
            stringResource(if (activate) R.string.activate_subtitle else R.string.reset_subtitle),
        )
        val finished = doneEmail
        if (finished != null) {
            Card {
                Text(stringResource(R.string.reset_done, finished), color = Palette.ink)
                PrimaryButton(stringResource(R.string.back_to_sign_in), onDone)
            }
            return@Column
        }
        FieldLabel(stringResource(R.string.link_or_code))
        PartnerTextField(link, { link = it }, stringResource(R.string.link_placeholder))
        if (activate) {
            FieldLabel(stringResource(R.string.full_name))
            PartnerTextField(name, { name = it }, stringResource(R.string.name_placeholder))
        }
        FieldLabel(stringResource(R.string.new_password))
        PartnerTextField(
            password, { password = it }, stringResource(R.string.password_min_placeholder),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(), isError = tooShort,
        )
        if (tooShort) Text(stringResource(R.string.password_too_short), color = Palette.danger)
        FieldLabel(stringResource(R.string.repeat_password))
        PartnerTextField(
            confirmation, { confirmation = it }, stringResource(R.string.repeat_password_placeholder),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(), isError = mismatch,
        )
        if (mismatch) Text(stringResource(R.string.password_mismatch), color = Palette.danger)
        error?.let { ErrorBanner(stringResource(it)) }
        PrimaryButton(stringResource(R.string.save_password), {
            submitting = true
            error = null
            scope.launch {
                try {
                    val response = if (activate) app.repository.activate(token, name.trim(), password)
                    else app.repository.resetPassword(token, password)
                    password = ""
                    confirmation = ""
                    doneEmail = response.email ?: ""
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = errorRes(e)
                } finally {
                    submitting = false
                }
            }
        }, enabled = canSubmit, loading = submitting)
    }
}
