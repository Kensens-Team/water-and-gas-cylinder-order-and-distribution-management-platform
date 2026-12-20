package com.keremboylu.waterdeliveryplatform.features.customeraccess

import com.keremboylu.waterdeliveryplatform.R
import android.content.Context
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Figma "GRAD · Müşteri Uygulaması" renkleri (iOS `Grad` ile aynı). */
internal object Grad {
    val ink = Color(0xFF112C42)
    val blue = Color(0xFF175BD8)
    val muted = Color(0xFF536B80)
    val softBlue = Color(0xFFEDF4FF)
    val line = Color(0xFFDFE7ED)
    val border = Color(0xFFD1D9E0)
    val cardBorder = Color(0xFFDCE6EF)
    val addressSurface = Color(0xFFEEF3F9)
    val searchSurface = Color(0xFFEFF2F6)
    val rating = Color(0xFF08724D)
    val closedSurface = Color(0xFFFDE6E8)
    val closedText = Color(0xFFA32033)
    val cartGreen = Color(0xFF067554)
    val badgeRed = Color(0xFFE5383B)   // aktif sipariş rozeti
    val surface = Color(0xFFF6F9FC)
    val emptySurface = Color(0xFFF4F8FB)
    val pendingSurface = Color(0xFFFFF0D5)
    val pendingText = Color(0xFF97530A)
    val timelineDone = Color(0xFF007966)
    val page = Color(0xFFF4F7FA)
    val rowBorder = Color(0xFFD8E4F1)
    val repeatSurface = Color(0xFFE5F0FF)
    val selectedSurface = Color(0xFFEFF6FF)
    val optionBorder = Color(0xFFD6E0EA)
    val optionMuted = Color(0xFF65788C)
    val verifiedSurface = Color(0xFFE0F4EE)
    val verifiedText = Color(0xFF087362)
    val mint = Color(0xFFE4F5EF)
    val lilac = Color(0xFFF0EAFF)
    val teal = Color(0xFF08796E)
    val purple = Color(0xFF6451A8)
}

/** Beyaz zemin, 1 dp kenarlık: Figma kart yüzeyi. */
internal fun Modifier.gradCard(radius: Dp = 16.dp, border: Color = Grad.border, fill: Color = Color.White) =
    clip(RoundedCornerShape(radius)).background(fill).border(1.dp, border, RoundedCornerShape(radius))

/** Figma: 76 × 44, #EDF4FF, köşe 12, "‹  Geri". */
@Composable
internal fun GradBackPill(action: () -> Unit) {
    Box(Modifier.size(76.dp, 44.dp).clip(RoundedCornerShape(12.dp)).background(Grad.softBlue)
        .clickable(role = Role.Button, onClick = action), contentAlignment = Alignment.Center) {
        Text("‹  " + s(R.string.shop_back), color = Grad.blue, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Figma C06/C08/C09 üst çubuğu: geri, ortada başlık, altta ayraç. */
@Composable
internal fun GradNavBar(title: String, back: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 15.dp).height(44.dp)) {
            if (back != null) Box(Modifier.align(Alignment.CenterStart)) { GradBackPill(back) }
            Text(title, Modifier.align(Alignment.Center).semantics { heading() }, color = Grad.ink,
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider(color = Grad.line)
    }
}

/** Figma metin bağlantısı: "‹  Ana sayfa" / "‹  Geri". */
@Composable
internal fun GradTextBack(title: String, size: Int = 16, action: () -> Unit) {
    Text("‹  $title", Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = action)
        .wrapContentHeight(Alignment.CenterVertically),
        color = Grad.blue, fontSize = size.sp, fontWeight = FontWeight.SemiBold)
}

/** Figma birincil buton: 54 yükseklik, köşe 14, #175BD8, 16 semibold beyaz. */
@Composable
internal fun GradPrimaryButton(title: String, modifier: Modifier = Modifier, enabled: Boolean = true,
                               height: Dp = 54.dp, action: () -> Unit) {
    Box(modifier.fillMaxWidth().heightIn(min = height).clip(RoundedCornerShape(14.dp))
        .background(if (enabled) Grad.blue else Grad.softBlue)
        .clickable(enabled = enabled, role = Role.Button, onClick = action),
        contentAlignment = Alignment.Center) {
        Text(title, color = if (enabled) Color.White else Grad.muted, fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Figma 46 × 27 anahtar. */
@Composable
internal fun GradSwitch(checked: Boolean, label: String, change: (Boolean) -> Unit) {
    val offset by animateDpAsState(if (checked) 22.dp else 3.dp, label = "switch")
    Box(Modifier.size(46.dp, 27.dp).clip(CircleShape).background(if (checked) Grad.blue else Grad.line)
        .semantics { contentDescription = label }
        .clickable(role = Role.Switch) { change(!checked) }) {
        Box(Modifier.padding(start = offset, top = 3.dp).size(21.dp).background(Color.White, CircleShape))
    }
}

/** Figma 18 / 23 dp onay kutusu. */
@Composable
internal fun GradCheckbox(checked: Boolean, size: Dp = 18.dp, radius: Dp = 4.dp, border: Color = Grad.border) {
    Box(Modifier.size(size).clip(RoundedCornerShape(radius)).background(if (checked) Grad.blue else Color.White)
        .border(1.dp, if (checked) Grad.blue else border, RoundedCornerShape(radius)),
        contentAlignment = Alignment.Center) {
        if (checked) Text("✓", color = Color.White, fontSize = (size.value * 0.6f).sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * Mağaza metinleri `res/values` (İngilizce) ve `res/values-tr` (Türkçe) dosyalarından gelir.
 * Compose dışındaki yardımcılar (durum başlıkları, hata metinleri) da uygulama dilini kullanabilsin diye
 * kök ekranlar [BindShopText] ile güncel `Resources`'ı bağlar.
 */
internal object ShopText {
    @Volatile var res: android.content.res.Resources? = null
    val turkish: Boolean get() = locale.language == "tr"
    val locale: Locale get() = res?.configuration?.locales?.get(0) ?: Locale.getDefault()
}

internal fun s(@androidx.annotation.StringRes id: Int, vararg args: Any): String =
    checkNotNull(ShopText.res) { "BindShopText() not called" }.getString(id, *args)

@Composable
internal fun BindShopText() {
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    androidx.compose.ui.platform.LocalConfiguration.current
    ShopText.res = resources
}

/** Figma metinlerindeki Türkçe ekler: "Karakol’a teslimat", "10.12’de alındı". */
internal object TurkishSuffix {
    private val turkish = Locale.forLanguageTag("tr-TR")
    private const val vowels = "aıoueiöü"

    fun dative(word: String): String {
        if (!ShopText.turkish) return word
        val lower = word.lowercase(turkish)
        val vowel = lower.lastOrNull { it in vowels } ?: return word
        val endsWithVowel = lower.lastOrNull()?.let { it in vowels } ?: false
        return word + "’" + (if (endsWithVowel) "y" else "") + (if (vowel in "aıou") "a" else "e")
    }

    fun locative(time: String): String {
        if (!ShopText.turkish) return time
        val parts = time.split(".").mapNotNull { it.toIntOrNull() }
        if (parts.size != 2) return time
        val number = if (parts[1] == 0) parts[0] else parts[1]
        val ones = listOf("sıfır", "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz")
        val tens = listOf("sıfır", "on", "yirmi", "otuz", "kırk", "elli")
        val word = if (number % 10 != 0) ones[number % 10] else tens[minOf(number / 10, 5)]
        val vowel = word.lastOrNull { it in vowels } ?: 'e'
        val hard = word.lastOrNull()?.let { it in "fstkçşhp" } ?: false
        return time + "’" + (if (hard) "t" else "d") + (if (vowel in "aıou") "a" else "e")
    }
}

/**
 * MOCK: Backend'de müşteri adı/soyadı alanı yok. C07/C08 akışı için ad ve soyad
 * yalnızca bu cihazda, hesap anahtarıyla saklanır. API eklenince kaldır.
 */
internal class CustomerProfileStore(context: Context, private val account: String?) {
    private val storage = context.getSharedPreferences("grad.customer.profile.v1", Context.MODE_PRIVATE)
    val name: Pair<String, String>?
        get() {
            val raw = account?.let { storage.getString(it, null) } ?: return null
            val row = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            val first = row.optString("first"); val last = row.optString("last")
            return if (first.isBlank() || last.isBlank()) null else first to last
        }

    fun save(first: String, last: String) {
        account ?: return
        storage.edit().putString(account, JSONObject().put("first", first).put("last", last).toString()).apply()
    }
}

/**
 * MOCK: Sipariş API'si teslim tercihlerini ve teslimat notunu almıyor.
 * Seçimler yalnızca cihazda tutulur, siparişe gönderilmez.
 */
internal data class DeliveryPreferences(val leaveAtDoor: Boolean = false, val noBell: Boolean = false, val note: String = "") {
    fun save(context: Context, account: String?) {
        account ?: return
        context.getSharedPreferences("grad.customer.delivery.v1", Context.MODE_PRIVATE).edit()
            .putString(account, JSONObject().put("door", leaveAtDoor).put("bell", noBell).put("note", note).toString())
            .apply()
    }

    companion object {
        fun load(context: Context, account: String?): DeliveryPreferences {
            val raw = account?.let {
                context.getSharedPreferences("grad.customer.delivery.v1", Context.MODE_PRIVATE).getString(it, null)
            } ?: return DeliveryPreferences()
            return runCatching {
                val row = JSONObject(raw)
                DeliveryPreferences(row.optBoolean("door"), row.optBoolean("bell"), row.optString("note"))
            }.getOrDefault(DeliveryPreferences())
        }
    }
}

/** MOCK: Backend teslimat ücreti ve teslimat süresi aralığı döndürmüyor. */
internal object ShopMock {
    /** Figma'daki s(R.string.shop_free) teslimat. */
    const val deliveryIsFree = true

    /** Figma "25–40 dk": ortalama süreden türetilen aralık. */
    fun window(average: Int?): String? {
        average ?: return null
        val low = maxOf(5, (average - 8) / 5 * 5)
        return "$low–${low + 15} " + s(R.string.shop_minutes_short)
    }
}

internal val Branch.window get() = ShopMock.window(minutes) ?: openLabel

/** Backend `statusLabel` Türkçe gelir; uygulama dilinde `open`'dan üretilir. */
internal val Branch.openLabel get() = s(if (open) R.string.shop_open else R.string.shop_closed)

internal val Product.detail: String
    get() {
        description?.takeIf { it.isNotBlank() }?.let { return it }
        size?.let { return "$it · $brand" }
        if (ml <= 0) return brand
        val liters = java.math.BigDecimal(count.toLong() * ml).movePointLeft(3).stripTrailingZeros().toPlainString()
            .replace('.', ',')
        return s(R.string.shop_liters, liters) + if (count > 1) s(R.string.shop_single_pack) else brand
    }

/** Sipariş satırından görsel seçimi (ürün görseli sipariş API'sinde yok). */
internal fun lineArt(name: String) = when {
    name.contains("damacana", true) || name.contains("19") -> com.keremboylu.waterdeliveryplatform.R.drawable.shop_jug
    name.contains("0,5") || name.contains("0.5") -> com.keremboylu.waterdeliveryplatform.R.drawable.shop_half
    else -> com.keremboylu.waterdeliveryplatform.R.drawable.shop_liter
}

/** "1 damacana" gibi kısa satır; damacana değilse "2 × ürün". */
internal fun orderLineShort(line: OrderLine) =
    if (line.name.contains("damacana", true)) s(R.string.shop_jug_count, line.quantity) else "${line.quantity} × " + line.name

// Tarih yardımcıları (Europe/Nicosia)
private val orderZone = ZoneId.of("Europe/Nicosia")
private val trLocale = Locale.forLanguageTag("tr-TR")

/** "10.44" */
internal fun orderTime(utc: String) = runCatching {
    DateTimeFormatter.ofPattern("HH.mm", ShopText.locale).format(OffsetDateTime.parse(utc).atZoneSameInstant(orderZone))
}.getOrDefault("—")

/** "12 Aralık" */
internal fun orderDay(utc: String) = runCatching {
    DateTimeFormatter.ofPattern("d MMMM", ShopText.locale).format(OffsetDateTime.parse(utc).atZoneSameInstant(orderZone))
}.getOrDefault("—")

internal fun orderIsToday(utc: String) = runCatching {
    OffsetDateTime.parse(utc).atZoneSameInstant(orderZone).toLocalDate() == LocalDate.now(orderZone)
}.getOrDefault(false)
