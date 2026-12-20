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
import java.util.UUID
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.CameraPosition
import com.google.maps.android.compose.*

@Composable
private fun Notice(title: Int, detail: Int) {
    Column(Modifier.fillMaxWidth().background(Color(0xFFFFF3DB), RoundedCornerShape(14.dp)).padding(13.dp)) {
        Text(stringResource(title), color = Color(0xFF774A00), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(detail), color = Color(0xFF774A00), fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun DeliveryMap(point: Point?, select: ((Point) -> Unit)? = null) {
    val interactive = select != null
    val modifier = Modifier.fillMaxWidth().height(if (interactive) 390.dp else 136.dp)
        .clip(RoundedCornerShape(17.dp))
    if (!BuildConfig.HAS_MAPS_KEY || androidx.compose.ui.platform.LocalInspectionMode.current) {
        Column(modifier.background(colorResource(R.color.access_soft_blue)).padding(18.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (point == null) Text(stringResource(R.string.map_missing), textAlign = TextAlign.Center)
            else Text("%.5f, %.5f".format(point.lat, point.lon), fontWeight = FontWeight.SemiBold)
        }
        return
    }
    val target = point?.let { LatLng(it.lat, it.lon) }
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(target ?: LatLng(35.125, 33.938), if (target == null) 13f else 16f)
    }
    LaunchedEffect(target) {
        if (target != null) camera.position = CameraPosition.fromLatLngZoom(target, maxOf(camera.position.zoom, 16f))
    }
    GoogleMap(modifier, cameraPositionState = camera,
        uiSettings = MapUiSettings(scrollGesturesEnabled = interactive, zoomGesturesEnabled = interactive,
            rotationGesturesEnabled = false, tiltGesturesEnabled = false, zoomControlsEnabled = false,
            mapToolbarEnabled = false),
        onMapClick = { select?.invoke(Point(it.latitude, it.longitude)) }) {
        if (target != null) Marker(state = rememberUpdatedMarkerState(position = target))
    }
}

@Composable
internal fun LocationPicker(point: Point?, select: (Point) -> Unit, search: () -> Unit, locate: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.address_region_search_hint), Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp)).background(colorResource(R.color.access_soft_blue))
            .clickable(onClick = search).padding(16.dp), color = colorResource(R.color.onboarding_secondary))
        Box {
            DeliveryMap(point, select)
            Button(locate, Modifier.align(Alignment.BottomEnd).padding(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White,
                    contentColor = colorResource(R.color.onboarding_button))) {
                Text(stringResource(R.string.address_recenter))
            }
        }
        Notice(R.string.address_entrance_title, R.string.address_entrance_detail)
    }
}

@Composable
internal fun AddressSearch(api: CustomerApi, choose: (Point) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<SearchResult>()) }
    var message by remember { mutableStateOf<Int?>(null) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        val text = query.trim()
        results = emptyList()
        message = null
        loading = text.length >= 2
        if (!loading) return@LaunchedEffect
        delay(300)
        try {
            results = api.search(text)
            if (results.isEmpty()) message = R.string.address_live_no_results
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            message = if ((e as? ApiFailure)?.status == 403) R.string.gateway_denied else R.string.address_live_search_error
        } finally { loading = false }
    }
    OutlinedTextField(query, { query = it.take(100) }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text(stringResource(R.string.address_region_search_hint)) }, shape = RoundedCornerShape(14.dp))
    Spacer(Modifier.height(16.dp))
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    message?.let { Text(stringResource(it)) }
    results.forEach { item ->
        OutlinedButton({ choose(item.point) }, Modifier.fillMaxWidth().padding(vertical = 5.dp),
            shape = RoundedCornerShape(14.dp)) {
            Text(item.name, Modifier.weight(1f).padding(vertical = 8.dp))
            Text("›", fontSize = 20.sp)
        }
    }
}

@Composable
private fun Dropdown(label: Int, options: List<Area>, selected: UUID?, modifier: Modifier = Modifier,
                     optional: Boolean = true, needsRegion: Boolean = false, choose: (UUID?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val value = options.firstOrNull { it.id == selected }?.name
    Column(modifier) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium,
            color = colorResource(R.color.onboarding_secondary))
        Spacer(Modifier.height(6.dp))
        Box {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .border(1.dp, colorResource(R.color.access_border), RoundedCornerShape(10.dp))
                .clickable(enabled = options.isNotEmpty()) { expanded = true }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(value ?: stringResource(if (needsRegion) R.string.region_first else R.string.address_select),
                    Modifier.weight(1f), fontSize = 14.sp)
                Text("▾", color = colorResource(R.color.onboarding_button))
            }
            DropdownMenu(expanded, { expanded = false }, Modifier.heightIn(max = 320.dp)) {
                if (optional) DropdownMenuItem(text = { Text(stringResource(R.string.address_select)) },
                    onClick = { expanded = false; choose(null) })
                options.forEach { area ->
                    DropdownMenuItem(text = { Text(area.name) }, onClick = { expanded = false; choose(area.id) })
                }
            }
        }
    }
}

@Composable
private fun Field(label: Int, value: String, max: Int, modifier: Modifier = Modifier,
                  multiline: Boolean = false, edit: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= max) edit(it) }, modifier.fillMaxWidth(),
        label = { Text(stringResource(label), maxLines = 1) },
        singleLine = !multiline, minLines = if (multiline) 3 else 1,
        placeholder = if (multiline) {{ Text(stringResource(R.string.address_full_hint)) }} else null,
        supportingText = if (multiline) {{ Text("${value.length}/$max") }} else null,
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colorResource(R.color.access_border),
            focusedBorderColor = colorResource(R.color.onboarding_button)))
}

@Composable
internal fun AddressForm(
    point: Point, areas: Localities, selection: Selection, choose: (Selection) -> Unit,
    draft: AddressDraft, update: (AddressDraft) -> Unit, edit: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Notice(R.string.address_delivery_title, R.string.address_delivery_detail)
        DeliveryMap(point)
        TextButton(edit, Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.textButtonColors(containerColor = colorResource(R.color.access_soft_blue),
                contentColor = colorResource(R.color.onboarding_button))) { Text(stringResource(R.string.address_change_location)) }
        Text(stringResource(R.string.address_details), fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Dropdown(R.string.address_district, areas.districts, selection.district, Modifier.weight(1f), optional = false) {
                if (it != null) choose(selection.district(it))
            }
            Dropdown(R.string.address_subdistrict, areas.children(selection.district), selection.region, Modifier.weight(1f)) {
                choose(selection.region(it))
            }
        }
        Dropdown(R.string.address_neighborhood, areas.children(selection.region), selection.neighborhood,
            needsRegion = selection.region == null) { choose(selection.copy(neighborhood = it)) }
        Field(R.string.address_street, draft.street, 300) { update(draft.copy(street = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(R.string.address_building, draft.building, 30, Modifier.weight(1f)) { update(draft.copy(building = it)) }
            Field(R.string.address_floor, draft.floor, 30, Modifier.weight(1f)) { update(draft.copy(floor = it)) }
            Field(R.string.address_unit, draft.unit, 30, Modifier.weight(1f)) { update(draft.copy(unit = it)) }
        }
        Field(R.string.address_label, draft.title, 80) { update(draft.copy(title = it)) }
        Field(R.string.address_full, draft.details, 500, multiline = true) { update(draft.copy(details = it)) }
    }
}

@Preview(name = "C05", locale = "tr", widthDp = 393, heightDp = 960, showBackground = true)
@Composable
private fun FormPreview() {
    val areas = Localities.load(LocalContext.current)
    AddressForm(Point(35.125, 33.938), areas, Selection(areas.districts.first().id, null, null),
        {}, AddressDraft("Ev"), {}, {})
}
