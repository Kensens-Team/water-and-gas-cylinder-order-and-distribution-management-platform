package com.keremboylu.partnermobil.features.account

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.data.PartnerRole
import com.keremboylu.partnermobil.data.StaffMember
import com.keremboylu.partnermobil.data.StoreAccess
import com.keremboylu.partnermobil.features.AppModel
import com.keremboylu.partnermobil.features.orders.BackColumn
import com.keremboylu.partnermobil.features.orders.StoreModel
import com.keremboylu.partnermobil.ui.Card
import com.keremboylu.partnermobil.ui.InfoRow
import com.keremboylu.partnermobil.ui.InitialsAvatar
import com.keremboylu.partnermobil.ui.LinkButton
import com.keremboylu.partnermobil.ui.PageTitle
import com.keremboylu.partnermobil.ui.Palette
import com.keremboylu.partnermobil.ui.PrimaryButton
import com.keremboylu.partnermobil.ui.ScreenHeader
import com.keremboylu.partnermobil.ui.SectionTitle
import com.keremboylu.partnermobil.ui.initials
import com.keremboylu.partnermobil.ui.roleRes
import kotlinx.coroutines.launch

/** MP11 / MP24 / MP35 · Account, store switch and sign out. Managers also see Staff. */
@Composable
fun AccountScreen(app: AppModel, store: StoreAccess, onStaff: (() -> Unit)?) {
    val scope = rememberCoroutineScope()
    var confirmSignOut by remember { mutableStateOf(false) }
    val roleText = stringResource(roleRes(store.partnerRole))
    val name = app.email?.substringBefore("@") ?: roleText

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader(store.name, store.partnerRole, stringResource(R.string.tab_account), stringResource(R.string.account_subtitle))
        Card {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InitialsAvatar(initials(name))
                Column {
                    Text(name, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.ink)
                    Text(roleText, color = Palette.secondaryText)
                }
            }
            HorizontalDivider(color = Palette.border)
            app.email?.let { InfoRow(stringResource(R.string.email), it) }
            InfoRow(stringResource(R.string.store), store.name)
        }
        SectionTitle(stringResource(R.string.account_actions))
        if (store.partnerRole == PartnerRole.Manager && onStaff != null) {
            AccountRow(stringResource(R.string.staff_and_roles), stringResource(R.string.staff_subtitle), onStaff)
        }
        if (app.stores.size > 1) {
            AccountRow(stringResource(R.string.switch_store), stringResource(R.string.store_count, app.stores.size)) {
                app.switchStore()
            }
        }
        AccountRow(stringResource(R.string.sign_out), stringResource(R.string.sign_out_subtitle), tint = true) {
            confirmSignOut = true
        }
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(R.string.sign_out_title)) },
            confirmButton = {
                TextButton({
                    confirmSignOut = false
                    scope.launch { app.signOut() }
                }) { Text(stringResource(R.string.sign_out), color = Palette.danger) }
            },
            dismissButton = { TextButton({ confirmSignOut = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun AccountRow(title: String, subtitle: String, onClick: () -> Unit) = AccountRow(title, subtitle, false, onClick)

@Composable
private fun AccountRow(title: String, subtitle: String, tint: Boolean, onClick: () -> Unit) {
    Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, color = if (tint) Palette.primary else Palette.ink)
                Text(subtitle, fontSize = 13.sp, color = Palette.secondaryText)
            }
            Text("›", fontSize = 22.sp, color = Palette.secondaryText)
        }
    }
}

/** MP12 · Staff list. Managers can make a password reset code for couriers and operators. */
@Composable
fun StaffScreen(model: StoreModel, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var target by remember { mutableStateOf<StaffMember?>(null) }
    var token by remember { mutableStateOf<String?>(null) }

    BackColumn(onBack) {
        PageTitle(stringResource(R.string.staff_and_roles), stringResource(R.string.staff_invite_hint))
        model.workspace?.staff.orEmpty().forEach { member ->
            Card {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    InitialsAvatar(initials(member.displayName))
                    Column(Modifier.weight(1f)) {
                        Text(member.displayName, fontWeight = FontWeight.SemiBold, color = Palette.ink)
                        val role = stringResource(roleRes(member.partnerRole))
                        Text(if (member.isActive) role else stringResource(R.string.inactive_role, role), color = Palette.secondaryText)
                    }
                    if (member.partnerRole == PartnerRole.Courier || member.partnerRole == PartnerRole.Operator) {
                        LinkButton(stringResource(R.string.reset_password), { target = member })
                    }
                }
            }
        }
    }

    target?.let { member ->
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text(stringResource(R.string.reset_link_title)) },
            text = { Text(stringResource(R.string.reset_link_message, member.displayName)) },
            confirmButton = {
                TextButton({
                    target = null
                    scope.launch { token = model.resetLink(member) }
                }) { Text(stringResource(R.string.create_link)) }
            },
            dismissButton = { TextButton({ target = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    token?.let { code ->
        AlertDialog(
            onDismissRequest = { token = null },
            title = { Text(stringResource(R.string.reset_code_ready)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.reset_code_hint))
                    SelectionContainer { Text(code, fontFamily = FontFamily.Monospace) }
                    PrimaryButton(stringResource(R.string.share_code), {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code)
                        context.startActivity(Intent.createChooser(send, null))
                    })
                }
            },
            confirmButton = { TextButton({ token = null }) { Text(stringResource(R.string.done)) } },
        )
    }
}
