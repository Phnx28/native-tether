package app.tether.client.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tether.client.R
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.checkbox.Checkbox

internal data class LinkSettingRowItem(
    val iconRes: Int,
    val title: String,
    val subtitle: String,
    val onClick: () -> Unit,
)

/** Grouped settings menu card (First call, Network, Pairing, Diagnostics) in pure COUI-Kit Compose. */
internal fun Context.createLinkSettingsMenuComposeView(
    items: List<LinkSettingRowItem>,
): ComposeView = couiComposeView {
    val text = colorResource(R.color.text)
    val muted = colorResource(R.color.muted)
    val tileBg = colorResource(R.color.chip_unselected_bg)

    Column(modifier = Modifier.fillMaxWidth()) {
        CouiCard(paddingDp = 0) {
            items.forEachIndexed { index, item ->
                if (index > 0) CouiHairline(startPaddingDp = 68, endPaddingDp = 16)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = item.onClick)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CouiTileShape)
                            .background(tileBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(item.iconRes),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(text),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        CouiText(text = item.title, size = 16f, medium = true, maxLines = 1)
                        Spacer(modifier = Modifier.height(2.dp))
                        CouiText(text = item.subtitle, size = 13f, color = muted, maxLines = 2)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Image(
                        painter = painterResource(R.drawable.ic_link_chevron),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(muted),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

/** Low battery alert card rendered in pure COUI-Kit Compose. */
internal fun Context.createLinkBatteryAlertComposeView(
    title: String,
    valueText: String,
    helpText: String,
    onClick: () -> Unit,
): ComposeView = couiComposeView {
    val muted = colorResource(R.color.muted)
    Column(modifier = Modifier.fillMaxWidth()) {
        CouiCard(paddingDp = 16) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CouiText(text = title, size = 15f, medium = true, modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.width(8.dp))
                CouiPillButton(
                    text = valueText,
                    modifier = Modifier.semantics { contentDescription = "$title, $valueText" },
                    onClick = onClick,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            CouiText(text = helpText, size = 12f, color = muted)
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

/** Link › Calls card rendered in pure COUI-Kit Compose with spring `Switch` and action pills. */
internal fun Context.createLinkCallsComposeView(
    defaultPhoneLabel: String?,
    onDefaultPhone: (() -> Unit)?,
    showAllowPhoneCalls: Boolean,
    onAllowPhoneCalls: () -> Unit,
    defaultLineLabel: String?,
    onDefaultLine: (() -> Unit)?,
    callSimTitle: String?,
    callSimValue: String?,
    callSimHelp: String?,
    onCallSim: (() -> Unit)?,
    initialUsePhoneApp: Boolean,
    onUsePhoneAppChanged: (Boolean) -> Unit,
    phoneStatusText: String,
    phoneStatusColorRes: Int,
    showOpenAccounts: Boolean,
    onOpenAccounts: () -> Unit,
    showPhonePermAfterSwitch: Boolean,
    showFullScreenBanner: Boolean,
    onAllowFullScreen: () -> Unit,
): ComposeView = couiComposeView {
    var usePhoneApp by remember { mutableStateOf(initialUsePhoneApp) }
    val accent = colorResource(R.color.accent)
    val muted = colorResource(R.color.muted)
    val warn = colorResource(R.color.warn)
    val statusColor = colorResource(phoneStatusColorRes)
    val usePhoneTitle = stringResource(R.string.use_phone_app)

    Column(modifier = Modifier.fillMaxWidth()) {
        CouiCard(paddingDp = 16) {
            CouiText(
                text = stringResource(R.string.calls_title).uppercase(),
                size = 12f,
                color = accent,
                medium = true,
            )
            if (defaultPhoneLabel != null && onDefaultPhone != null) {
                Spacer(modifier = Modifier.height(10.dp))
                CouiPillButton(
                    text = defaultPhoneLabel,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onDefaultPhone,
                )
            }
            if (showAllowPhoneCalls) {
                Spacer(modifier = Modifier.height(8.dp))
                CouiPillButton(
                    text = stringResource(R.string.allow_phone_calls),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onAllowPhoneCalls,
                )
            }
            if (defaultLineLabel != null && onDefaultLine != null) {
                Spacer(modifier = Modifier.height(8.dp))
                CouiPillButton(
                    text = defaultLineLabel,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onDefaultLine,
                )
            } else if (callSimTitle != null && callSimValue != null && onCallSim != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CouiText(text = callSimTitle, size = 15f, medium = true, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(8.dp))
                    CouiPillButton(
                        text = callSimValue,
                        modifier = Modifier.semantics { contentDescription = "$callSimTitle, $callSimValue" },
                        onClick = onCallSim,
                    )
                }
                if (callSimHelp != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    CouiText(text = callSimHelp, size = 12f, color = muted)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = usePhoneTitle }
                    .clickable {
                        val next = !usePhoneApp
                        usePhoneApp = next
                        onUsePhoneAppChanged(next)
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CouiText(text = usePhoneTitle, size = 16f, modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.width(12.dp))
                com.itos.coui.switch.Switch(
                    checked = usePhoneApp,
                    onCheckedChange = { next ->
                        usePhoneApp = next
                        onUsePhoneAppChanged(next)
                    },
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            CouiText(text = phoneStatusText, size = 13f, color = statusColor)
            if (showOpenAccounts) {
                Spacer(modifier = Modifier.height(8.dp))
                CouiPillButton(
                    text = stringResource(R.string.phone_app_open_accounts),
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenAccounts,
                )
            }
            if (showPhonePermAfterSwitch) {
                Spacer(modifier = Modifier.height(8.dp))
                CouiText(text = stringResource(R.string.phone_app_permission), size = 13f, color = muted)
                Spacer(modifier = Modifier.height(6.dp))
                CouiPillButton(
                    text = stringResource(R.string.allow_phone_calls),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onAllowPhoneCalls,
                )
            }
            if (showFullScreenBanner) {
                Spacer(modifier = Modifier.height(10.dp))
                CouiText(text = stringResource(R.string.full_screen_off), size = 13f, color = warn)
                Spacer(modifier = Modifier.height(8.dp))
                CouiPillButton(
                    text = stringResource(R.string.full_screen_allow),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onAllowFullScreen,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

/** Link › Messages › SIM for texts card rendered in pure COUI-Kit Compose. */
internal fun Context.createLinkTextSimComposeView(
    title: String,
    valueText: String,
    helpText: String,
    onClick: () -> Unit,
): ComposeView = couiComposeView {
    val accent = colorResource(R.color.accent)
    val muted = colorResource(R.color.muted)
    Column(modifier = Modifier.fillMaxWidth()) {
        CouiCard(paddingDp = 16) {
            CouiText(
                text = stringResource(R.string.tab_messages).uppercase(),
                size = 12f,
                color = accent,
                medium = true,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CouiText(text = title, size = 16f, modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.width(8.dp))
                CouiPillButton(
                    text = valueText,
                    modifier = Modifier.semantics { contentDescription = "$title, $valueText" },
                    onClick = onClick,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            CouiText(text = helpText, size = 12f, color = muted)
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

/**
 * Renders the top Host Status and Metrics cards using COUI-Kit G2 squircle cards
 * (`CouiShape(20.dp)`) and Be Vietnam Pro typography.
 */
internal fun Context.createLinkHostMetricsComposeView(
    peerName: String,
    status: String,
    isConnected: Boolean,
    battery: String?,
    transport: String?,
    rtt: String,
): ComposeView = couiComposeView {
    Column(modifier = Modifier.fillMaxWidth()) {
        HostStatusCard(peerName, status, isConnected, battery, transport)
        Spacer(modifier = Modifier.height(10.dp))
        MetricsCard(rtt, transport ?: "—")
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
private fun HostStatusCard(
    name: String,
    state: String,
    isConnected: Boolean,
    battery: String?,
    transport: String?,
) {
    val accent = colorResource(R.color.accent)
    val muted = colorResource(R.color.muted)
    val statusTint = if (isConnected) colorResource(R.color.ok) else muted

    CouiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.ic_link_phone),
                contentDescription = null,
                colorFilter = ColorFilter.tint(accent),
                modifier = Modifier.size(width = 48.dp, height = 64.dp),
            )
            Spacer(modifier = Modifier.width(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                CouiText(name, size = 21f, medium = true, maxLines = 1)
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(statusTint),
                    )
                    Spacer(modifier = Modifier.width(9.dp))
                    CouiText(state, size = 16f, color = statusTint, medium = true, maxLines = 1)
                }
                if (battery != null || transport != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (battery != null) {
                            Image(
                                painter = painterResource(R.drawable.ic_link_battery),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(accent),
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            CouiText(battery, size = 15f, tabular = true)
                        }
                        if (battery != null && transport != null) {
                            Spacer(modifier = Modifier.width(12.dp))
                        }
                        if (transport != null) {
                            Image(
                                painter = painterResource(R.drawable.ic_link_transport),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(muted),
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            CouiText(transport, size = 15f, tabular = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricsCard(rtt: String, transport: String) {
    val divider = colorResource(R.color.divider)
    CouiCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetricItem(
                iconRes = R.drawable.ic_link_latency,
                value = rtt,
                label = stringResource(R.string.link_latency),
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(38.dp)
                    .background(divider),
            )
            MetricItem(
                iconRes = R.drawable.ic_link_transport,
                value = transport,
                label = stringResource(R.string.link_transport),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MetricItem(
    iconRes: Int,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val accent = colorResource(R.color.accent)
    val muted = colorResource(R.color.muted)
    Row(
        modifier = modifier.padding(start = 8.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(accent),
            modifier = Modifier.size(23.dp),
        )
        Spacer(modifier = Modifier.width(11.dp))
        Column {
            CouiText(value, size = 20f, medium = true, tabular = true, maxLines = 1)
            Spacer(modifier = Modifier.height(2.dp))
            CouiText(label, size = 14f, color = muted, maxLines = 1)
        }
    }
}

internal data class LinkSwitchItem(
    val label: String,
    val checked: Boolean,
    val enabled: Boolean,
    val onToggle: (Boolean) -> Unit,
)

internal data class LinkDataSimItem(
    val label: String,
    val selected: Boolean,
    val enabled: Boolean,
    val onClick: () -> Unit,
)

internal data class LinkNetworkModeItem(
    val label: String,
    val value: String,
    val enabled: Boolean,
    val onClick: () -> Unit,
)

/**
 * Renders the Network sub-page switches and SIM/mode selectors using real
 * COUI-Kit spring `Switch`es and pill `Button`s inside a squircle section.
 */
internal fun Context.createLinkNetworkSwitchesComposeView(
    switches: List<LinkSwitchItem>,
    vpnUpText: String?,
    proxyLines: List<String>,
    dataSims: List<LinkDataSimItem>,
    networkModes: List<LinkNetworkModeItem>,
    pendingText: String?,
    errorText: String?,
): ComposeView = couiComposeView {
    val accent = colorResource(R.color.accent)
    val muted = colorResource(R.color.muted)
    val ok = colorResource(R.color.ok)
    val warn = colorResource(R.color.warn)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
    ) {
        CouiText(
            text = stringResource(R.string.switches).uppercase(),
            size = 12f,
            color = accent,
            medium = true,
        )
        Spacer(modifier = Modifier.height(6.dp))
        switches.forEachIndexed { index, item ->
            CouiSwitchRow(
                label = item.label,
                checked = item.checked,
                enabled = item.enabled,
                onCheckedChange = item.onToggle,
            )
            if (index < switches.lastIndex) CouiHairline()
        }
        if (vpnUpText != null) {
            Spacer(modifier = Modifier.height(4.dp))
            CouiText(vpnUpText, size = 13f, color = ok)
        }
        if (proxyLines.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            proxyLines.forEach { line ->
                CouiText(line, size = 12f, color = muted, tabular = true)
            }
        }
        if (dataSims.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CouiText(
                    text = stringResource(R.string.data_sim),
                    size = 15f,
                    modifier = Modifier.weight(1f),
                )
                dataSims.forEach { sim ->
                    CouiPillButton(
                        text = sim.label,
                        primary = sim.selected,
                        enabled = sim.enabled,
                        onClick = sim.onClick,
                    )
                }
            }
        }
        networkModes.forEach { mode ->
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CouiText(
                    text = mode.label,
                    size = 15f,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    style = CouiButtonStyle.Secondary,
                    enabled = mode.enabled,
                    onClick = mode.onClick,
                ) {
                    CouiText(
                        text = mode.value,
                        size = 14f,
                        medium = true,
                        tabular = true,
                        maxLines = 1,
                    )
                }
            }
        }
        if (pendingText != null) {
            Spacer(modifier = Modifier.height(8.dp))
            CouiText(pendingText, size = 13f, color = muted)
        }
        if (errorText != null) {
            Spacer(modifier = Modifier.height(6.dp))
            CouiText(errorText, size = 13f, color = warn)
        }
    }
}

/**
 * Renders the Wi-Fi LAN / Hotspot link toggle card (with COUI-Kit spring `Switch`)
 * and the Oppo Messages & Shizuku integration card (with COUI-Kit pill `Button`s).
 */
internal fun Context.createLinkControlsComposeView(
    initialWifiEnabled: Boolean,
    onWifiChanged: (Boolean) -> Unit,
    onEnableNativeIntegrations: () -> Unit,
    showGrantPermissions: Boolean,
    onGrantPermissions: () -> Unit,
): ComposeView = couiComposeView {
    var wifiOn by remember { mutableStateOf(initialWifiEnabled) }
    val muted = colorResource(R.color.muted)
    val accent = colorResource(R.color.accent)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CouiCard {
            CouiSwitchRow(
                label = "Wi-Fi LAN / Hotspot link",
                subtitle = "Optional encrypted TCP link (off by default). Bluetooth stays the default.",
                checked = wifiOn,
                onCheckedChange = { enabled ->
                    wifiOn = enabled
                    onWifiChanged(enabled)
                },
            )
        }

        CouiCard {
            CouiText("Oppo Messages & Shizuku", size = 15f, medium = true)
            Spacer(modifier = Modifier.height(4.dp))
            CouiText(
                "Uses Shizuku to project texts into Oppo Messages and enable Calling Accounts on ColorOS.",
                size = 12f,
                color = muted,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                modifier = Modifier.fillMaxWidth(),
                style = CouiButtonStyle.Primary,
                colors = CouiButtonDefaults.primaryColors(accent),
                onClick = onEnableNativeIntegrations,
            ) {
                CouiText(
                    "Enable native SMS + Calling Accounts",
                    size = 15f,
                    color = Color.White,
                    medium = true,
                    maxLines = 1,
                )
            }
            if (showGrantPermissions) {
                Spacer(modifier = Modifier.height(8.dp))
                CouiPillButton(
                    text = "Grant SMS & Contacts access",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onGrantPermissions,
                )
            }
        }
    }
}

/** Link › Pairing rendered in pure COUI-Kit 17.0.3 Compose. */
internal fun Context.createLinkPairingComposeView(
    isPaired: Boolean,
    onPair: () -> Unit,
    onUnpair: () -> Unit,
): ComposeView = couiComposeView {
    val muted = colorResource(R.color.muted)
    CouiCard(paddingDp = 16) {
        if (!isPaired) {
            CouiText(text = stringResource(R.string.pair_guide), size = 13f, color = muted)
            Spacer(modifier = Modifier.height(10.dp))
        }
        CouiPillButton(
            text = stringResource(if (isPaired) R.string.pair_again else R.string.pair),
            primary = !isPaired,
            modifier = Modifier.fillMaxWidth(),
            onClick = onPair,
        )
        if (isPaired) {
            Spacer(modifier = Modifier.height(8.dp))
            CouiPillButton(
                text = stringResource(R.string.unpair),
                danger = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = onUnpair,
            )
        }
    }
}

/** Link › Test your first call rendered in pure COUI-Kit Compose with animated `Checkbox`es. */
internal fun Context.createLinkFirstCallComposeView(
    readinessRes: Int,
    defaultPhoneLabel: String?,
    onDefaultPhone: (() -> Unit)?,
    initialChecks: Int,
    onSaveChecks: (Int) -> Unit,
    onOpenDiagnostics: () -> Unit,
): ComposeView = couiComposeView {
    var checksMask by remember { mutableStateOf(initialChecks) }
    val muted = colorResource(R.color.muted)
    val checkTitles = listOf(R.string.first_call_ring, R.string.first_call_hear, R.string.first_call_heard)
    val allMask = (1 shl checkTitles.size) - 1

    CouiCard(paddingDp = 16) {
        CouiText(text = stringResource(R.string.first_call_setup), size = 16f, medium = true)
        if (defaultPhoneLabel != null && onDefaultPhone != null) {
            Spacer(modifier = Modifier.height(8.dp))
            CouiPillButton(
                text = defaultPhoneLabel,
                primary = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = onDefaultPhone,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        CouiText(text = stringResource(readinessRes), size = 14f, color = muted)
        Spacer(modifier = Modifier.height(12.dp))
        CouiText(text = stringResource(R.string.first_call_ring_instructions), size = 15f)
        Spacer(modifier = Modifier.height(8.dp))
        CouiText(text = stringResource(R.string.first_call_audio_instructions), size = 15f)
        Spacer(modifier = Modifier.height(12.dp))
        CouiText(text = stringResource(R.string.first_call_results), size = 16f, medium = true)
        Spacer(modifier = Modifier.height(6.dp))
        checkTitles.forEachIndexed { index, titleRes ->
            val flag = 1 shl index
            val checked = checksMask and flag != 0
            if (index > 0) CouiHairline()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val next = if (!checked) checksMask or flag else checksMask and flag.inv()
                        checksMask = next
                        onSaveChecks(next)
                    }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = checked)
                Spacer(modifier = Modifier.width(12.dp))
                CouiText(text = stringResource(titleRes), size = 16f, modifier = Modifier.weight(1f))
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        CouiText(
            text = stringResource(if (checksMask == allMask) R.string.first_call_confirmed else R.string.first_call_unconfirmed),
            size = 13f,
            color = muted,
        )
        Spacer(modifier = Modifier.height(8.dp))
        CouiPillButton(
            text = stringResource(R.string.first_call_clear),
            enabled = checksMask != 0,
            onClick = {
                checksMask = 0
                onSaveChecks(0)
            },
        )
        Spacer(modifier = Modifier.height(10.dp))
        CouiText(text = stringResource(R.string.first_call_diagnostics_help), size = 13f, color = muted)
        Spacer(modifier = Modifier.height(8.dp))
        CouiPillButton(
            text = stringResource(R.string.link_diagnostics),
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenDiagnostics,
        )
    }
}

/** Link › Diagnostics rendered in pure COUI-Kit 17.0.3 Compose. */
internal fun Context.createLinkDiagnosticsComposeView(
    showAllowBackground: Boolean,
    onAllowBackground: () -> Unit,
    showGrantPermissions: Boolean,
    onGrantPermissions: () -> Unit,
    roundTripText: String?,
    onReport: () -> Unit,
    updateButtonText: String?,
    onUpdateTap: () -> Unit,
    dailyButtonText: String,
    onDailyToggle: () -> Unit,
    updateStatusText: String?,
    onShowLog: () -> Unit,
    showSelftest: Boolean,
    onSelftest: () -> Unit,
    selftestLines: String?,
): ComposeView = couiComposeView {
    val accent = colorResource(R.color.accent)
    val muted = colorResource(R.color.muted)
    CouiCard(paddingDp = 16) {
        CouiText(text = stringResource(R.string.this_phone).uppercase(), size = 12f, color = accent, medium = true)
        Spacer(modifier = Modifier.height(10.dp))
        if (showAllowBackground) {
            CouiPillButton(
                text = stringResource(R.string.allow_background),
                modifier = Modifier.fillMaxWidth(),
                onClick = onAllowBackground,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        if (showGrantPermissions) {
            CouiPillButton(
                text = stringResource(R.string.grant_permissions),
                primary = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = onGrantPermissions,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        if (roundTripText != null) {
            CouiText(text = roundTripText, size = 13f, color = muted, tabular = true)
            Spacer(modifier = Modifier.height(8.dp))
        }
        CouiPillButton(
            text = stringResource(R.string.report_title),
            modifier = Modifier.fillMaxWidth(),
            onClick = onReport,
        )
        Spacer(modifier = Modifier.height(4.dp))
        CouiText(text = stringResource(R.string.report_hint), size = 13f, color = muted)
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (updateButtonText != null) {
                CouiPillButton(
                    text = updateButtonText,
                    modifier = Modifier.weight(1f),
                    onClick = onUpdateTap,
                )
            }
            CouiPillButton(
                text = dailyButtonText,
                modifier = Modifier.weight(1f),
                onClick = onDailyToggle,
            )
        }
        if (updateStatusText != null) {
            Spacer(modifier = Modifier.height(6.dp))
            CouiText(text = updateStatusText, size = 13f, color = muted)
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CouiPillButton(
                text = stringResource(R.string.link_log),
                modifier = Modifier.weight(1f),
                onClick = onShowLog,
            )
            if (showSelftest) {
                CouiPillButton(
                    text = stringResource(R.string.selftest),
                    modifier = Modifier.weight(1f),
                    onClick = onSelftest,
                )
            }
        }
        if (selftestLines != null) {
            Spacer(modifier = Modifier.height(8.dp))
            CouiText(text = selftestLines, size = 12f, color = muted, tabular = true)
        }
    }
}
