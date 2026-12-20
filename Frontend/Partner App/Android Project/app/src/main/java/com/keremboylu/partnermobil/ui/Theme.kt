package com.keremboylu.partnermobil.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.data.OrderStatus

/** Colors from the Figma "Mobil Partner" page, kept in res/values/colors.xml. */
object Palette {
    val primary @Composable get() = colorResource(R.color.partner_primary)
    val ink @Composable get() = colorResource(R.color.partner_ink)
    val secondaryText @Composable get() = colorResource(R.color.partner_secondary_text)
    val border @Composable get() = colorResource(R.color.partner_border)
    val fieldBorder @Composable get() = colorResource(R.color.partner_field_border)
    val softBlue @Composable get() = colorResource(R.color.partner_soft_blue)
    val success @Composable get() = colorResource(R.color.partner_success)
    val warning @Composable get() = colorResource(R.color.partner_warning)
    val danger @Composable get() = colorResource(R.color.partner_danger)
    val muted @Composable get() = colorResource(R.color.partner_muted)
    val background @Composable get() = colorResource(R.color.partner_background)
}

@Composable
fun statusTint(status: OrderStatus): Color = when (status) {
    OrderStatus.Pending -> Palette.warning
    OrderStatus.Confirmed, OrderStatus.Preparing -> Palette.primary
    OrderStatus.OutForDelivery, OrderStatus.Delivered -> Palette.success
    OrderStatus.DeliveryFailed -> Palette.danger
    OrderStatus.Cancelled, OrderStatus.Unknown -> Palette.secondaryText
}

@Composable
fun PartnerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Palette.primary,
            onPrimary = Color.White,
            background = Palette.background,
            surface = Palette.background,
            onBackground = Palette.ink,
            onSurface = Palette.ink,
            secondaryContainer = Palette.softBlue,
            onSecondaryContainer = Palette.primary,
            error = Palette.danger,
        ),
        content = content,
    )
}
