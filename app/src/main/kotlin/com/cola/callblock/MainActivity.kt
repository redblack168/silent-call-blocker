package com.cola.callblock

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val refresh = MutableStateFlow(0)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> refresh.value++ }

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ -> refresh.value++ }

    override fun onResume() {
        super.onResume()
        seedDefaults()
        refresh.value++
    }

    private fun seedDefaults() {
        val sims = SimRepo.listSims(this)
        if (sims.isEmpty()) return
        val seedPrefs = getSharedPreferences("seed", MODE_PRIVATE)
        val unseeded = sims.filter { !seedPrefs.getBoolean("seeded_${it.subId}", false) }
        if (unseeded.isEmpty()) return
        lifecycleScope.launch {
            unseeded.forEach { sim ->
                Settings.setSimMode(this@MainActivity, sim.subId, SimMode.UNKNOWN)
                seedPrefs.edit().putBoolean("seeded_${sim.subId}", true).apply()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val isDark = androidx.compose.foundation.isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (isDark) darkColorScheme() else lightColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    HomeScreen(
                        refresh = refresh.asStateFlow(),
                        onRequestPerms = ::requestNeededPermissions,
                        onRequestRole = ::requestScreenerRole,
                    )
                }
            }
        }
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            perms += Manifest.permission.READ_CONTACTS
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
            perms += Manifest.permission.READ_PHONE_STATE
        if (perms.isNotEmpty()) permissionLauncher.launch(perms.toTypedArray())
    }

    private fun requestScreenerRole() {
        val rm = getSystemService(RoleManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
            !rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        ) {
            roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    refresh: StateFlow<Int>,
    onRequestPerms: () -> Unit,
    onRequestRole: () -> Unit,
) {
    val ctx = LocalContext.current
    val tick by refresh.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var sims by remember { mutableStateOf(SimRepo.listSims(ctx)) }
    var hasContacts by remember { mutableStateOf(hasPerm(ctx, Manifest.permission.READ_CONTACTS)) }
    var hasPhone by remember { mutableStateOf(hasPerm(ctx, Manifest.permission.READ_PHONE_STATE)) }
    var isScreener by remember { mutableStateOf(isCallScreener(ctx)) }

    LaunchedEffect(tick) {
        sims = SimRepo.listSims(ctx)
        hasContacts = hasPerm(ctx, Manifest.permission.READ_CONTACTS)
        hasPhone = hasPerm(ctx, Manifest.permission.READ_PHONE_STATE)
        isScreener = isCallScreener(ctx)
    }

    val master by Settings.masterFlow(ctx).collectAsState(initial = false)

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Silent Block", fontWeight = FontWeight.SemiBold) })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MasterCard(
                on = master,
                onChange = { v -> scope.launch { Settings.setMaster(ctx, v) } },
            )

            if (!isScreener || !hasContacts || !hasPhone) {
                StatusCard(
                    isScreener = isScreener,
                    hasContacts = hasContacts,
                    hasPhone = hasPhone,
                    onRequestPerms = onRequestPerms,
                    onRequestRole = onRequestRole,
                )
            }

            Text(
                "Per-SIM rules",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp)
            )

            if (sims.isEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (!hasPhone) "Grant Phone permission to detect SIMs."
                        else "No active SIM detected.",
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                sims.forEach { sim ->
                    SimCard(sim = sim, masterOn = master)
                }
            }

            BlockedHistoryCard()

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun BlockedHistoryCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries by BlockLog.changes(ctx).collectAsStateWithLifecycle(initialValue = emptyList())
    val sims = remember(entries) { SimRepo.listSims(ctx).associateBy { it.subId } }

    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Blocked calls", fontWeight = FontWeight.SemiBold)
                    Text(
                        "${entries.size} stored · not in phone call log",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (entries.isNotEmpty()) {
                    TextButton(onClick = { scope.launch { BlockLog.clear(ctx) } }) {
                        Text("Clear")
                    }
                }
            }

            if (entries.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Nothing blocked yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Spacer(Modifier.height(8.dp))
                entries.take(50).forEachIndexed { idx, entry ->
                    if (idx > 0) HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )
                    BlockedRow(entry = entry, simName = sims[entry.subId]?.displayName)
                }
                if (entries.size > 50) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "+ ${entries.size - 50} older",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockedRow(entry: BlockEntry, simName: String?) {
    val time = remember(entry.timestampMs) { formatTime(entry.timestampMs) }
    val reasonLabel = when (entry.reason) {
        "master" -> "Master"
        "all" -> "Block All"
        "unknown" -> "Unknown"
        else -> entry.reason
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.number, fontWeight = FontWeight.Medium)
            Text(
                buildString {
                    append(time)
                    if (!simName.isNullOrBlank()) {
                        append(" · ")
                        append(simName)
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box(
            Modifier
                .background(
                    MaterialTheme.colorScheme.errorContainer,
                    RoundedCornerShape(6.dp)
                )
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(
                reasonLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - ms
    return when {
        diff < 60_000 -> "just now"
        diff < 3_600_000 -> "${diff / 60_000}m ago"
        diff < 86_400_000 -> "${diff / 3_600_000}h ago"
        else -> java.text.SimpleDateFormat("MMM d, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))
    }
}

@Composable
private fun MasterCard(on: Boolean, onChange: (Boolean) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (on) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.surfaceVariant
        ),
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier.padding(20.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text("Block all incoming", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (on) "Every call rejected silently" else "Falls through to per-SIM rules",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(checked = on, onCheckedChange = onChange)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimCard(sim: SimInfo, masterOn: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val mode by Settings.simModeFlow(ctx, sim.subId).collectAsState(initial = SimMode.UNKNOWN)
    val labels = listOf("Off", "Unknown", "All")
    val values = listOf(SimMode.OFF, SimMode.UNKNOWN, SimMode.ALL)
    val selected = values.indexOf(mode).coerceAtLeast(0)

    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(36.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${sim.slotIndex + 1}",
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.size(12.dp))
                Column {
                    Text(sim.displayName, fontWeight = FontWeight.Medium)
                    Text(
                        "Slot ${sim.slotIndex + 1}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                labels.forEachIndexed { idx, lbl ->
                    SegmentedButton(
                        selected = idx == selected,
                        onClick = { scope.launch { Settings.setSimMode(ctx, sim.subId, values[idx]) } },
                        shape = SegmentedButtonDefaults.itemShape(idx, labels.size),
                        enabled = !masterOn,
                    ) { Text(lbl) }
                }
            }
            if (masterOn) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Overridden by master switch",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StatusCard(
    isScreener: Boolean,
    hasContacts: Boolean,
    hasPhone: Boolean,
    onRequestPerms: () -> Unit,
    onRequestRole: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Setup needed", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            StatusRow("Default call screener", isScreener)
            StatusRow("Contacts permission", hasContacts)
            StatusRow("Phone permission", hasPhone)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isScreener) TextButton(onClick = onRequestRole) { Text("Set as screener") }
                if (!hasContacts || !hasPhone) TextButton(onClick = onRequestPerms) { Text("Grant permissions") }
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (ok) "✓" else "✗", color = if (ok) Color(0xFF16A34A) else Color(0xFFDC2626), fontWeight = FontWeight.Bold)
        Spacer(Modifier.size(8.dp))
        Text(label)
    }
}

private fun hasPerm(ctx: Context, perm: String): Boolean =
    ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

private fun isCallScreener(ctx: Context): Boolean {
    val rm = ctx.getSystemService(RoleManager::class.java) ?: return false
    return rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
            rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
}
