package io.github.formathyun.acortube.ui

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.formathyun.acortube.Battery
import io.github.formathyun.acortube.R
import io.github.formathyun.acortube.Settings
import io.github.formathyun.acortube.SubCore
import io.github.formathyun.acortube.Subscription
import io.github.formathyun.acortube.Subscriptions
import io.github.formathyun.acortube.extractUrl

/** 구독할 주소를 확인하고 있는 중 (다이얼로그에 띄울 값) */
private data class Pending(val url: String, val kind: String, val title: String)

@Composable
fun SubscriptionsScreen(padding: PaddingValues, onMessage: (String) -> Unit) {
    val subs by Subscriptions.items.collectAsState()
    val checking by Subscriptions.checking.collectAsState()
    val busy by Subscriptions.busy.collectAsState()
    val prefs by Settings.prefs.collectAsState()
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<Pending?>(null) }

    // 배터리 최적화 제외 여부 (설정 화면에서 돌아올 때마다 다시 확인)
    var batteryOk by remember { mutableStateOf(true) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        batteryOk = Battery.isIgnoring(ctx)
        onPauseOrDispose { }
    }

    fun tryAdd(text: String?) {
        val (kind, url) = SubCore.classify(extractUrl(text) ?: text)
        when {
            kind == null -> onMessage(ctx.getString(R.string.subs_not_subscribable))
            Subscriptions.findByUrl(url) != null -> onMessage(ctx.getString(R.string.subs_already))
            else -> pending = Pending(url, kind, "")
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = padding.calculateTopPadding() + 8.dp,
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { AddRow(::tryAdd) }

        if (prefs.subsAuto && subs.any { it.enabled } && !batteryOk) {
            item { BatteryNotice { Battery.request(ctx) } }
        }

        if (subs.isEmpty()) {
            item { EmptySubs() }
        } else {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.subs_count, subs.size),
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                    )
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.subs_checking), color = TG.Muted, fontSize = 13.sp)
                    } else {
                        TextButton(
                            onClick = { Subscriptions.checkNow() },
                            enabled = subs.any { it.enabled },
                        ) { Text(stringResource(R.string.subs_check_all)) }
                    }
                }
            }
            items(subs, key = { it.id }) { sub -> SubRow(sub, checking == sub.id, busy, onMessage) }
            item {
                Text(
                    if (prefs.subsAuto) stringResource(
                        R.string.subs_footer_auto, prefs.subsInterval,
                        stringResource(if (prefs.subsWifiOnly) R.string.subs_wifi_only else R.string.subs_any_network),
                    ) else stringResource(R.string.subs_footer_off),
                    color = TG.Placeholder, fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    pending?.let { p ->
        SubscribeDialog(
            kind = p.kind, title = p.title, url = p.url,
            onDismiss = { pending = null },
            onConfirm = { initial, shorts, live ->
                pending = null
                if (Subscriptions.subscribe(p.url, p.kind, p.title, initial, shorts, live) != null) {
                    onMessage(ctx.getString(R.string.subs_added))
                } else {
                    onMessage(ctx.getString(R.string.subs_already))
                }
            },
        )
    }
}

@Composable
private fun AddRow(onAdd: (String?) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var text by rememberSaveable { mutableStateOf("") }
    fun submit(value: String?) {
        focus.clearFocus(); keyboard?.hide()
        onAdd(value)
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(stringResource(R.string.subs_add_hint), color = TG.Placeholder) },
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            if (text.isNotBlank()) { submit(text); text = "" }
        }),
        trailingIcon = {
            if (text.isEmpty()) {
                // 비어 있으면 복사해 둔 주소를 바로 넣는다
                TextButton(onClick = { submit(clipboard.getText()?.text) }) {
                    Icon(painterResource(R.drawable.ic_paste), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.subs_paste))
                }
            } else {
                TextButton(onClick = { submit(text); text = "" }) {
                    Text(stringResource(R.string.subs_add))
                }
            }
        },
    )
}

@Composable
private fun BatteryNotice(onAllow: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = TG.Surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.subs_battery), fontSize = 13.sp, color = TG.Muted)
            OutlinedButton(onClick = onAllow) { Text(stringResource(R.string.subs_battery_button)) }
        }
    }
}

@Composable
private fun EmptySubs() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(painterResource(R.drawable.ic_subscriptions), null, tint = TG.BorderStrong, modifier = Modifier.size(56.dp))
        Text(stringResource(R.string.subs_empty_title), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Text(stringResource(R.string.subs_empty_body), color = TG.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SubRow(sub: Subscription, isChecking: Boolean, busy: Boolean, onMessage: (String) -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var menu by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    Card(colors = CardDefaults.cardColors(containerColor = TG.Surface)) {
        Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    sub.displayTitle(), fontWeight = FontWeight.Medium, fontSize = 15.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (sub.enabled) androidx.compose.ui.graphics.Color.Unspecified else TG.Muted,
                )
                Text(
                    stringResource(if (sub.kind == "channel") R.string.subs_kind_channel else R.string.subs_kind_playlist) +
                        " · " + optionSummary(ctx, sub.options),
                    color = TG.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                when {
                    isChecking -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.subs_checking), color = TG.AccentText, fontSize = 12.sp)
                    }
                    sub.lastError.isNotEmpty() -> Text(
                        stringResource(R.string.subs_error, sub.lastError),
                        color = TG.Warning, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    sub.lastChecked > 0 -> Text(
                        stringResource(
                            R.string.subs_last,
                            if (System.currentTimeMillis() - sub.lastChecked < DateUtils.MINUTE_IN_MILLIS) stringResource(R.string.subs_just_now)
                            else DateUtils.getRelativeTimeSpanString(sub.lastChecked, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
                            sub.lastNew,
                        ),
                        color = TG.Placeholder, fontSize = 12.sp,
                    )
                    else -> Text(stringResource(R.string.subs_never), color = TG.Placeholder, fontSize = 12.sp)
                }
            }
            Switch(
                checked = sub.enabled,
                onCheckedChange = { Subscriptions.setEnabled(sub.id, it) },
                colors = SwitchDefaults.colors(checkedTrackColor = TG.Accent),
            )
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, null, tint = TG.Muted) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.subs_menu_check)) },
                        enabled = !busy,
                        onClick = { menu = false; Subscriptions.checkNow(listOf(sub.id)) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.subs_menu_use_current)) },
                        onClick = {
                            menu = false
                            Subscriptions.useCurrentSettings(sub.id)
                            onMessage(ctx.getString(R.string.subs_settings_updated, optionSummary(ctx, Subscriptions.currentOptions())))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.subs_menu_open)) },
                        onClick = {
                            menu = false
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(sub.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.subs_menu_copy)) },
                        onClick = {
                            menu = false
                            clipboard.setText(AnnotatedString(sub.url))
                            Toast.makeText(ctx, R.string.copied, Toast.LENGTH_SHORT).show()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.subs_menu_remove), color = TG.Danger) },
                        onClick = { menu = false; confirmRemove = true },
                    )
                }
            }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            text = { Text(stringResource(R.string.subs_remove_confirm, sub.displayTitle())) },
            confirmButton = {
                TextButton(onClick = { Subscriptions.remove(sub.id); confirmRemove = false }) {
                    Text(stringResource(R.string.subs_menu_remove), color = TG.Danger)
                }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.cancel)) } },
            containerColor = TG.Surface,
        )
    }
}

/**
 * 구독하기 창: 처음에 받을 범위, 쇼츠·지난 라이브 빼기. 받기 설정은 지금 카드에서 고른 값.
 * onConfirm(처음 범위, 쇼츠 빼기, 지난 라이브 빼기)
 */
@Composable
fun SubscribeDialog(
    kind: String,
    title: String,
    url: String,
    onDismiss: () -> Unit,
    onConfirm: (String, Boolean, Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    var initial by rememberSaveable { mutableStateOf(SubCore.INITIAL_FUTURE) }
    var skipShorts by rememberSaveable { mutableStateOf(true) }
    var skipLive by rememberSaveable { mutableStateOf(true) }
    val opts = Subscriptions.currentOptions()
    // 제목을 아직 모르면(구독 탭에서 주소만 넣은 경우) 첫 확인 때 채널·재생목록 이름으로 정해진다
    val folder = opts.outDir.trimEnd('/') + "/" +
        if (title.isBlank()) stringResource(R.string.subscribe_folder_auto) else io.github.formathyun.acortube.sanitizeName(title)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.subscribe_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    title.ifBlank { url }, fontWeight = FontWeight.Medium, fontSize = 14.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(if (kind == "channel") R.string.subs_kind_channel else R.string.subs_kind_playlist),
                    color = TG.Muted, fontSize = 12.sp,
                )
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.subscribe_initial), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                val choices = listOf(
                    SubCore.INITIAL_FUTURE to stringResource(R.string.subscribe_future),
                    SubCore.INITIAL_RECENT to stringResource(R.string.subscribe_recent, SubCore.RECENT_COUNT),
                    SubCore.INITIAL_ALL to stringResource(
                        if (kind == "channel") R.string.subscribe_all_channel else R.string.subscribe_all,
                        SubCore.CHANNEL_RECENT,
                    ),
                )
                choices.forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { initial = value },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = initial == value, onClick = { initial = value })
                        Text(label, fontSize = 14.sp)
                    }
                }
                if (kind == "channel") {
                    Row(Modifier.fillMaxWidth().clickable { skipShorts = !skipShorts }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = skipShorts, onCheckedChange = { skipShorts = it })
                        Text(stringResource(R.string.subscribe_skip_shorts), fontSize = 14.sp)
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { skipLive = !skipLive }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = skipLive, onCheckedChange = { skipLive = it })
                    Text(stringResource(R.string.subscribe_skip_live), fontSize = 14.sp)
                }
                Spacer(Modifier.size(4.dp))
                Text(
                    stringResource(R.string.subscribe_settings, optionSummary(ctx, opts), folder),
                    color = TG.Muted, fontSize = 12.sp,
                )
                Text(stringResource(R.string.subscribe_settings_note), color = TG.Placeholder, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(initial, skipShorts, skipLive) }) { Text(stringResource(R.string.subscribe_title)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        containerColor = TG.Surface,
    )
}
