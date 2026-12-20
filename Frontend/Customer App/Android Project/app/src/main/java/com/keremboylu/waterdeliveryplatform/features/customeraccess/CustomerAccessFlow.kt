package com.keremboylu.waterdeliveryplatform.features.customeraccess

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keremboylu.waterdeliveryplatform.R
import com.keremboylu.waterdeliveryplatform.features.onboarding.OnboardingScreen
import com.keremboylu.waterdeliveryplatform.ui.theme.WaterDeliveryPlatformTheme

import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

internal enum class AccessStep { Onboarding, Phone, Code, Home }

@Composable
fun CustomerAccessFlow(modifier: Modifier = Modifier) {
    AccessFlow(AccessStep.Onboarding, modifier)
}

@Composable
internal fun AccessFlow(initialStep: AccessStep, modifier: Modifier = Modifier,
                        api: CustomerApi = remember { StoreApi() }, sessionAlias: String = "grad.customer") {
    val context = LocalContext.current.applicationContext
    val session = remember(sessionAlias) { CustomerSession(context, sessionAlias) }
    var restoring by remember { mutableStateOf(initialStep == AccessStep.Onboarding) }
    var step by remember { mutableStateOf(initialStep) }
    var countryCode by rememberSaveable { mutableStateOf("+90") }
    var phone by rememberSaveable { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    var challenge by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) {
        if (restoring) {
            withContext(Dispatchers.IO) { session.restore() }?.let {
                token = it
                step = AccessStep.Home
            }
            restoring = false
        }
    }
    val back = when (step) {
        AccessStep.Phone -> AccessStep.Onboarding
        AccessStep.Code -> AccessStep.Phone
        else -> null
    }

    fun goTo(destination: AccessStep) {
        if (!busy) focusManager.clearFocus()
        feedback = null
        step = destination
    }

    fun submit(block: suspend () -> Unit) {
        if (busy) return
        focusManager.clearFocus()
        busy = true
        feedback = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                feedback = when ((e as? ApiFailure)?.status) {
                    403 -> R.string.gateway_denied
                    400, 401 -> R.string.access_invalid_code
                    429 -> R.string.access_cooldown
                    else -> R.string.access_connection
                }
            } finally { busy = false }
        }
    }

    fun send() {
        if (phone.length != 10) {
            feedback = R.string.access_invalid_phone
            return
        }
        submit {
            challenge = api.start(countryCode + phone)
            code = ""
            goTo(AccessStep.Code)
        }
    }

    BackHandler(enabled = back != null) { if (!busy) back?.let(::goTo) }
    if (busy || restoring) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    val frameModifier = modifier.imePadding()
    when (step) {
        AccessStep.Onboarding -> OnboardingScreen(
            onStart = { goTo(AccessStep.Phone) },
            modifier = modifier
        )

        AccessStep.Phone -> AccessScreen(
            title = R.string.access_nav_phone,
            modifier = frameModifier,
            onBack = { goTo(AccessStep.Onboarding) },
            action = R.string.access_send,
            onAction = ::send
        ) {
            Introduction(R.string.access_phone_title, R.string.access_phone_subtitle)
            Spacer(Modifier.height(32.dp))
            FieldLabel(R.string.access_phone_label)
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp)
                    .border(1.5.dp, colorResource(R.color.onboarding_button), RoundedCornerShape(14.dp))
                    .padding(start = 5.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SelectMenu(
                    value = countryCode,
                    options = listOf("+90", "+44"),
                    onSelect = { countryCode = it; feedback = null },
                    label = R.string.access_country_code,
                    compact = true
                )
                AccessInput(
                    value = phone,
                    onChange = { phone = digits(it, 10); feedback = null },
                    label = R.string.access_phone_label,
                    hint = R.string.access_phone_hint,
                    keyboard = KeyboardType.Phone,
                    modifier = Modifier.weight(1f)
                )
            }
            Feedback(feedback)
        }

        AccessStep.Code -> AccessScreen(
            title = R.string.access_nav_phone,
            modifier = frameModifier,
            onBack = { goTo(AccessStep.Phone) },
            action = R.string.access_verify,
            onAction = {
                if (code.length != 6) feedback = R.string.access_invalid_code
                else submit {
                    val verified = api.verify(challenge, code)
                    withContext(Dispatchers.IO) { session.save(verified) }
                    token = verified
                    code = ""
                    goTo(AccessStep.Home)
                }
            }
        ) {
            Introduction(R.string.access_code_title, R.string.access_code_subtitle)
            Spacer(Modifier.height(32.dp))
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
                    .background(colorResource(R.color.access_soft_blue), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val shownPhone = phone.ifEmpty { stringResource(R.string.access_phone_hint) }
                Text(
                    text = "$countryCode $shownPhone",
                    modifier = Modifier.weight(1f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                InlineAction(R.string.access_edit_phone) { goTo(AccessStep.Phone) }
            }
            Spacer(Modifier.height(30.dp))
            FieldLabel(R.string.access_code_label)
            AccessInput(
                value = code,
                onChange = { code = digits(it, 6); feedback = null },
                label = R.string.access_code_label,
                hint = R.string.access_code_hint,
                keyboard = KeyboardType.Number,
                modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp)
                    .border(1.5.dp, colorResource(R.color.onboarding_button), RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                codeStyle = true
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.access_no_code),
                    color = colorResource(R.color.onboarding_secondary),
                    fontSize = 14.sp
                )
                InlineAction(R.string.access_resend, ::send)
            }
            Feedback(feedback)
        }
        AccessStep.Home -> StoreBrowser(api, token, frameModifier,
            maskedPhone = if (phone.length == 10) "$countryCode ${phone.take(3)} ••• •• ${phone.takeLast(2)}" else null) {
            val revokedToken = token
            session.clear()
            if (revokedToken.isNotEmpty()) scope.launch {
                try { api.revoke(revokedToken) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { /* Local sign-out has already completed. */ }
            }
            token = ""
            challenge = ""
            goTo(AccessStep.Phone)
        }
    }
}

@Composable
internal fun AccessScreen(
    @StringRes title: Int,
    modifier: Modifier,
    onBack: (() -> Unit)? = null,
    @StringRes action: Int? = null,
    onAction: (() -> Unit)? = null,
    topSpace: Int = 38,
    content: @Composable ColumnScope.() -> Unit
) {
    val navy = colorResource(R.color.onboarding_title)
    val blue = colorResource(R.color.onboarding_button)
    CompositionLocalProvider(LocalContentColor provides navy) {
        Column(modifier.fillMaxSize().background(Color.White), horizontalAlignment = Alignment.CenterHorizontally) {
            if (onBack != null) {
                Box(
                    Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(horizontal = 20.dp).height(56.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(stringResource(title), Modifier.padding(horizontal = 68.dp),
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 19.sp)
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.align(Alignment.CenterStart).heightIn(min = 44.dp)
                            .background(colorResource(R.color.access_soft_blue), RoundedCornerShape(12.dp)),
                        colors = ButtonDefaults.textButtonColors(contentColor = blue),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Text("‹  " + stringResource(R.string.access_back), fontWeight = FontWeight.SemiBold)
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(horizontal = 20.dp),
                    color = colorResource(R.color.access_border)
                )
            }

            Column(
                modifier = Modifier.weight(1f).widthIn(max = 460.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, top = topSpace.dp, end = 20.dp, bottom = 24.dp),
                content = content
            )
            if (action != null && onAction != null) {
                Button(
                    onClick = onAction,
                    modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)
                        .heightIn(min = 54.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = blue, contentColor = Color.White)
                ) {
                    Text(stringResource(action), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun Introduction(@StringRes title: Int, @StringRes detail: Int) {
    Text(
        stringResource(title), fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.8).sp,
        fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() }
    )
    Spacer(Modifier.height(12.dp))
    Text(
        stringResource(detail), color = colorResource(R.color.onboarding_secondary),
        fontSize = 16.sp, lineHeight = 24.sp
    )
}

@Composable
private fun FieldLabel(@StringRes label: Int) {
    Text(stringResource(label), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun AccessInput(
    value: String,
    onChange: (String) -> Unit,
    @StringRes label: Int,
    @StringRes hint: Int,
    keyboard: KeyboardType,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    codeStyle: Boolean = false
) {
    val labelText = stringResource(label)
    val style = MaterialTheme.typography.bodyLarge.copy(
        color = colorResource(R.color.onboarding_title),
        fontSize = if (codeStyle) 22.sp else 16.sp,
        letterSpacing = if (codeStyle) 4.sp else 0.sp
    )
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.semantics { contentDescription = labelText },
        textStyle = style,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        cursorBrush = SolidColor(colorResource(R.color.onboarding_button)),
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 4,
        decorationBox = { input ->
            Box {
                if (value.isEmpty()) Text(
                    stringResource(hint),
                    style = style.copy(color = colorResource(R.color.access_hint))
                )
                input()
            }
        }
    )
}

@Composable
private fun SelectMenu(
    value: String,
    options: List<String>,
    onSelect: (String) -> Unit,
    @StringRes label: Int,
    compact: Boolean = false
) {
    var open by remember { mutableStateOf(false) }
    val labelText = stringResource(label)
    val shape = RoundedCornerShape(if (compact) 10.dp else 14.dp)
    Box {
        val layout = if (compact) {
            Modifier.width(79.dp).height(48.dp).background(colorResource(R.color.access_soft_blue), shape)
        } else {
            Modifier.fillMaxWidth().heightIn(min = 58.dp)
                .border(1.dp, colorResource(R.color.access_border), shape)
        }
        TextButton(
            onClick = { open = true },
            modifier = layout.semantics { contentDescription = labelText },
            shape = shape,
            contentPadding = PaddingValues(horizontal = if (compact) 8.dp else 16.dp)
        ) {
            Text(
                text = value.ifEmpty { stringResource(R.string.access_pick_region) },
                color = colorResource(if (value.isEmpty()) R.color.access_hint else R.color.onboarding_title),
                fontSize = if (compact) 15.sp else 16.sp,
                modifier = if (compact) Modifier else Modifier.weight(1f)
            )
            Text(" ▾", color = colorResource(R.color.access_hint), fontSize = 12.sp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { onSelect(option); open = false })
            }
        }
    }
}

@Composable
private fun InlineAction(@StringRes label: Int, action: () -> Unit) {
    TextButton(
        onClick = action,
        colors = ButtonDefaults.textButtonColors(contentColor = colorResource(R.color.onboarding_button)),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Text(stringResource(label), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Feedback(@StringRes message: Int?) {
    if (message != null) {
        Spacer(Modifier.height(12.dp))
        Text(stringResource(message), color = colorResource(R.color.onboarding_secondary), fontSize = 13.sp)
    }
}

private fun digits(value: String, limit: Int) = value.filter { it in '0'..'9' }.take(limit)

@Composable
private fun AccessPreview(step: AccessStep) {
    WaterDeliveryPlatformTheme(darkTheme = false) { AccessFlow(step) }
}

@Preview(name = "C02 · Türkçe", locale = "tr", widthDp = 393, heightDp = 755)
@Composable
private fun PhonePreview() = AccessPreview(AccessStep.Phone)

@Preview(name = "C03 · Türkçe", locale = "tr", widthDp = 393, heightDp = 755)
@Composable
private fun CodePreview() = AccessPreview(AccessStep.Code)
