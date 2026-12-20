package com.keremboylu.partnermobil.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.data.OrderStatus
import com.keremboylu.partnermobil.data.PartnerRole

private val CardShape = RoundedCornerShape(16.dp)
private val ButtonShape = RoundedCornerShape(14.dp)

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val base = modifier
        .fillMaxWidth()
        .border(1.dp, Palette.border, CardShape)
        .background(Palette.background, CardShape)
    Column(
        modifier = (if (onClick != null) base.clickable(onClick = onClick) else base).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                  loading: Boolean = false, tint: Color = Palette.primary) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = ButtonShape,
        colors = ButtonDefaults.buttonColors(containerColor = tint, disabledContainerColor = tint.copy(alpha = 0.4f),
            contentColor = Color.White, disabledContentColor = Color.White),
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        if (loading) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        else Text(text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                    tint: Color = Palette.primary) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = ButtonShape,
        colors = ButtonDefaults.buttonColors(containerColor = Palette.softBlue, contentColor = tint,
            disabledContainerColor = Palette.softBlue, disabledContentColor = tint.copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp) }
}

@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Palette.primary) {
    TextButton(onClick = onClick, modifier = modifier.heightIn(min = 44.dp)) {
        Text(text, color = tint, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun PageTitle(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Palette.ink,
            modifier = Modifier.semantics { heading() })
        if (subtitle != null) Text(subtitle, fontSize = 15.sp, color = Palette.secondaryText)
    }
}

/** Store name and role at the top of each tab, then the big page title. */
@Composable
fun ScreenHeader(storeName: String, role: PartnerRole, title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(storeName, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Palette.ink)
        Text(stringResource(roleRes(role)), fontSize = 13.sp, color = Palette.secondaryText)
        HorizontalDivider(color = Palette.border, modifier = Modifier.padding(vertical = 8.dp))
        PageTitle(title, subtitle)
    }
}

@Composable
fun SectionTitle(title: String, trailing: String? = null, onTrailing: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.ink,
            modifier = Modifier.weight(1f).semantics { heading() })
        if (trailing != null) {
            if (onTrailing != null) LinkButton(trailing, onTrailing)
            else Text(trailing, fontSize = 14.sp, color = Palette.secondaryText)
        }
    }
}

@Composable
fun StatusBadge(text: String, tint: Color) {
    Text(
        text,
        color = Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.background(tint, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

@Composable
fun StatusBadge(status: OrderStatus) = StatusBadge(stringResource(statusRes(status)), statusTint(status))

@Composable
fun MetricCard(label: String, value: String, modifier: Modifier = Modifier, note: String? = null,
               noteTint: Color = Palette.success) {
    Card(modifier = modifier.semantics(mergeDescendants = true) {}) {
        Text(label, fontSize = 14.sp, color = Palette.secondaryText)
        Text(value, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Palette.ink, maxLines = 1)
        if (note != null) Text(note, fontSize = 12.sp, color = noteTint)
    }
}

@Composable
fun CountRow(count: Int, title: String, subtitle: String, tint: Color = Palette.warning, onClick: (() -> Unit)? = null) {
    val base = Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics(mergeDescendants = true) {}
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = if (onClick != null) base.clickable(onClick = onClick) else base,
    ) {
        Box(Modifier.size(32.dp).background(tint, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Text("$count", color = Color.White, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Palette.ink)
            Text(subtitle, fontSize = 13.sp, color = Palette.secondaryText)
        }
        if (onClick != null) Text("›", fontSize = 22.sp, color = Palette.secondaryText)
    }
}

@Composable
fun InitialsAvatar(text: String) {
    Box(
        Modifier.size(48.dp).background(Palette.softBlue, RoundedCornerShape(12.dp)).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Palette.primary, fontWeight = FontWeight.Bold) }
}

@Composable
fun InfoRow(label: String, value: String) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, fontSize = 13.sp, color = Palette.secondaryText)
        Text(value, fontWeight = FontWeight.SemiBold, color = Palette.ink)
    }
}

@Composable
fun ErrorBanner(message: String, onRetry: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .background(Palette.danger.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Text("⚠", color = Palette.danger, modifier = Modifier.clearAndSetSemantics {})
        Spacer(Modifier.width(10.dp))
        Text(message, color = Palette.ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (onRetry != null) LinkButton(stringResource(R.string.try_again), onRetry)
    }
}

@Composable
fun EmptyState(title: String, message: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
    ) {
        Text(title, fontWeight = FontWeight.SemiBold, color = Palette.ink)
        Text(message, color = Palette.secondaryText, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun FieldLabel(text: String) {
    Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.ink)
}

@Composable
fun RadioCard(title: String, subtitle: String? = null, selected: Boolean, onClick: () -> Unit,
              leading: (@Composable RowScope.() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
            .border(BorderStroke(1.dp, if (selected) Palette.primary else Palette.border), CardShape)
            .clickable(onClick = onClick)
            .padding(16.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        leading?.invoke(this)
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Palette.ink)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Palette.secondaryText)
        }
        androidx.compose.material3.RadioButton(selected = selected, onClick = onClick)
    }
}

/** Map area. No maps SDK for now, so this is a placeholder. */
@Composable
fun MapPlaceholder(label: String) {
    val description = stringResource(R.string.map_placeholder)
    Box(
        Modifier.fillMaxWidth().height(140.dp)
            .background(Palette.muted, CardShape)
            .border(1.dp, Palette.border, CardShape)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        Text("📍", fontSize = 36.sp, modifier = Modifier.align(Alignment.Center))
        Text(label, fontSize = 12.sp, color = Palette.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
    }
}
