package com.keremboylu.waterdeliveryplatform.features.customeraccess

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keremboylu.waterdeliveryplatform.BuildConfig
import com.keremboylu.waterdeliveryplatform.R
import kotlinx.coroutines.*

private enum class Step { Setup, Location, Search, Form }

@Composable
internal fun DeliveryFlow(
    api: CustomerApi, token: String, modifier: Modifier, fromHome: Boolean, initial: Point?,
    cancel: () -> Unit, signOut: () -> Unit, finish: (Destination, Boolean) -> Unit
) {
    var catalog by remember { mutableStateOf(Localities(emptyList())) }
    val defaultTitle = stringResource(R.string.address_default_label)
    var draft by remember { mutableStateOf(AddressDraft(defaultTitle)) }
    var step by remember { mutableStateOf(if (fromHome) Step.Location else Step.Setup) }
    var point by remember { mutableStateOf(initial) }
    var resolved by remember { mutableStateOf<Point?>(null) }
    var selection by remember { mutableStateOf<Selection?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun go(next: Step) {
        error = null
        step = next
    }
    fun back() {
        if (busy) return
        when (step) {
            Step.Setup -> exiting = true
            Step.Location -> if (fromHome) cancel() else go(Step.Setup)
            Step.Search, Step.Form -> go(Step.Location)
        }
    }
    BackHandler { back() }
    fun submit(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: ApiFailure) {
                if (e.status == 401) signOut()
                else error = when {
                    e.status == 403 -> R.string.gateway_denied
                    e.status == 404 || e.code == "OUTSIDE_SERVICE_AREA" -> R.string.address_outside_service_area
                    e.code == "INVALID_LOCATION_HIERARCHY" -> R.string.invalid_hierarchy
                    e.code == "LOCATION_MISMATCH" -> R.string.location_mismatch
                    e.status == 400 -> R.string.invalid_fields
                    else -> R.string.access_connection
                }
            } catch (_: Exception) { error = R.string.access_connection }
            finally { busy = false }
        }
    }
    val locate = rememberLocate { result ->
        busy = false
        if (result == null) error = R.string.home_location_unavailable
        else if (step == Step.Setup) submit {
            api.resolve(result)
            finish(Destination.Nearby(result), false)
        }
        else { error = null; point = result }
    }
    fun requestLocation() {
        error = null
        busy = true
        locate()
    }
    if (busy) {
        androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
            Surface(shape = RoundedCornerShape(18.dp), color = Color.White) {
                CircularProgressIndicator(Modifier.padding(20.dp))
            }
        }
    }
    if (exiting) AlertDialog(onDismissRequest = { exiting = false },
        title = { Text(stringResource(R.string.exit_confirm)) },
        confirmButton = { TextButton(signOut) { Text(stringResource(R.string.exit_session)) } },
        dismissButton = { TextButton({ exiting = false }) { Text(stringResource(android.R.string.cancel)) } })
    error?.let {
        AlertDialog(onDismissRequest = { error = null }, text = { Text(stringResource(it)) },
            confirmButton = { TextButton({ error = null }) { Text(stringResource(android.R.string.ok)) } })
    }
    when (step) {
        Step.Setup -> AccessScreen(R.string.access_nav_address, modifier, ::back) {
            SetupOptions({ go(Step.Location) }, ::requestLocation)
        }
        Step.Location -> AccessScreen(R.string.address_location_title, modifier, ::back,
            R.string.address_use_location, onAction = {
                val pin = point
                if (pin == null) error = R.string.choose_point
                else submit {
                    if (pin != resolved) {
                        val next = api.resolve(pin)
                        catalog = catalog.update(api, next, null)
                        selection = next
                        resolved = pin
                    }
                    go(Step.Form)
                }
            }, topSpace = 14) {
            LocationPicker(point, { point = it }, { go(Step.Search) }, ::requestLocation)
        }
        Step.Search -> AccessScreen(R.string.address_search_title, modifier, ::back, topSpace = 14) {
            AddressSearch(api) {
                point = it
                go(Step.Location)
            }
        }
        Step.Form -> {
            val pin = requireNotNull(resolved)
            val chosen = requireNotNull(selection)
            AccessScreen(R.string.address_form_title, modifier, ::back, R.string.access_save, onAction = {
                if (!draft.valid) error = R.string.invalid_fields
                else submit {
                    val place = api.save(token, draft, pin, chosen)
                    finish(Destination.Saved(place), draft.details.isNotBlank() && place.details != draft.details.trim())
                }
            }, topSpace = 14) {
                AddressForm(pin, catalog, chosen, { next ->
                    submit {
                        catalog = catalog.update(api, next, chosen)
                        selection = next
                    }
                }, draft, { draft = it }, ::back)
            }
        }
    }
}

@Composable
private fun SetupOptions(add: () -> Unit, locate: () -> Unit) {
    val blue = colorResource(R.color.onboarding_button)
    val soft = colorResource(R.color.access_soft_blue)
    val secondary = colorResource(R.color.onboarding_secondary)
    Text(stringResource(R.string.access_address_title).replace('\n', ' '), Modifier.fillMaxWidth(),
        fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Text(stringResource(R.string.access_setup_subtitle), Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp),
        textAlign = TextAlign.Center, fontSize = 14.sp, lineHeight = 20.sp, color = secondary)
    Column(Modifier.fillMaxWidth().background(soft, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        for (primary in listOf(true, false)) {
            val shape = RoundedCornerShape(14.dp)
            Column(Modifier.fillMaxWidth().heightIn(min = 70.dp).clip(shape)
                .background(if (primary) blue else Color.White)
                .border(1.dp, if (primary) blue else colorResource(R.color.access_option_border), shape)
                .clickable(onClick = if (primary) add else locate).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center) {
                Text(stringResource(if (primary) R.string.access_add_address else R.string.access_location),
                    color = if (primary) Color.White else blue, fontWeight = FontWeight.SemiBold)
                Text(stringResource(if (primary) R.string.address_manual_detail else R.string.home_location_only_detail),
                    fontSize = 13.sp, lineHeight = 18.sp, color = if (primary) soft else secondary)
            }
        }
    }
}

@Preview(name = "C04", locale = "tr", showBackground = true, widthDp = 393)
@Composable
private fun SetupPreview() = Column(Modifier.padding(20.dp)) { SetupOptions({}, {}) }
