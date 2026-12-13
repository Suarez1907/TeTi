package com.teti.iptv.ui.screen

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.teti.iptv.billing.ProFeature
import java.text.DateFormat
import java.util.Date
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.teti.iptv.R
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.data.local.entity.PlaylistType
import com.teti.iptv.player.BufferProfile
import com.teti.iptv.ui.components.ScreenHeading
import com.teti.iptv.ui.components.tetiClickable
import com.teti.iptv.ui.theme.DarkRed
import com.teti.iptv.ui.theme.DarkSurface
import com.teti.iptv.ui.theme.TeTiAmberDeep
import com.teti.iptv.ui.theme.TeTiMuted
import com.teti.iptv.ui.theme.TeTiText
import com.teti.iptv.ui.viewmodel.SettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenPaywall: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val profiles by viewModel.profiles.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    val bufferProfile by viewModel.bufferProfile.collectAsState()
    val useSoftwareDecoder by viewModel.useSoftwareDecoder.collectAsState()
    val omdbApiKey by viewModel.omdbApiKey.collectAsState()
    val tmdbApiKey by viewModel.tmdbApiKey.collectAsState()
    val syncStatus by viewModel.syncStatus.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()
    val epgStatus by viewModel.epgStatus.collectAsState()
    val epgLastUpdated by viewModel.epgLastUpdated.collectAsState()
    val autoSyncHours by viewModel.autoSyncHours.collectAsState()
    val liteMode by viewModel.liteMode.collectAsState()
    val resumeLastChannel by viewModel.resumeLastChannel.collectAsState()
    val isPro by viewModel.isPro.collectAsState()
    val message by viewModel.message.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }
    var showDisclaimer by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<PlaylistProfileEntity?>(null) }

    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            uri?.let(viewModel::exportBackup)
        }
    val importLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(viewModel::importBackup)
        }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
    ) {
        ScreenHeading(title = stringResource(R.string.settings_title), subtitle = stringResource(R.string.settings_subtitle))
        SectionTitle(stringResource(R.string.settings_playlists))

        profiles.forEach { profile ->
            val isActive = profile.id == activeProfile?.id
            Surface(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .tetiClickable(shape = RoundedCornerShape(14.dp)) { viewModel.selectProfile(profile.id) },
                color = DarkSurface,
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.name,
                            color = if (isActive) MaterialTheme.colorScheme.primary else Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                        // Sunucu adresi gösterilmez: ekran görüntüsünde hesap bilgisi sızmasın.
                        Text(
                            text = profileTypeLabel(profile.type) + lastSyncLabel(profile.lastSyncedAt),
                            color = Color.Gray,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                    if (isActive) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = stringResource(R.string.settings_active),
                            tint = DarkRed,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                    IconButton(onClick = { deleteCandidate = profile }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.settings_delete), tint = Color.Gray)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            Button(
                onClick = {
                    if (viewModel.isAllowed(ProFeature.MULTIPLE_PLAYLISTS) || profiles.isEmpty()) showAddDialog = true else onOpenPaywall()
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(8.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.settings_add_profile))
            }
            if (activeProfile != null) {
                OutlinedButton(onClick = { viewModel.syncCurrentProfile() }, enabled = !isSyncing, shape = RoundedCornerShape(8.dp)) {
                    if (isSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White)
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.settings_sync))
                }
            }
        }
        syncStatus?.let {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = it, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp))
        }

        // --- EPG ---
        SectionTitle("EPG (TV Rehberi)")
        Hint(
            if (epgLastUpdated > 0) {
                "Son güncelleme: " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(epgLastUpdated))
            } else {
                "Henüz indirilmedi. Xtream listelerinde rehber otomatik alınır; M3U için profilde EPG adresi girin."
            },
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = viewModel::refreshEpg,
            enabled = activeProfile != null,
            modifier = Modifier.padding(horizontal = 16.dp),
            shape = RoundedCornerShape(8.dp),
        ) { Text("EPG'yi şimdi güncelle") }
        epgStatus?.let { Hint(it) }

        // --- Otomatik senkron (Pro) ---
        SectionTitle("Otomatik senkron" + if (isPro) "" else " · Pro")
        Hint("Liste ve rehber arka planda, şarj yeterliyken ve internet varken yenilenir.")
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            listOf(0 to "Kapalı", 12 to "12 saat", 24 to "24 saat").forEach { (hours, label) ->
                OptionChip(label = label, selected = isPro && autoSyncHours == hours || !isPro && hours == 0) {
                    if (hours == 0 || isPro) viewModel.setAutoSyncHours(hours) else onOpenPaywall()
                }
            }
        }

        // --- Oynatıcı ---
        SectionTitle(stringResource(R.string.settings_player))
        Hint(stringResource(R.string.settings_buffer_mode))
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            BufferProfile.entries.forEach { p ->
                OptionChip(label = p.title, selected = p == bufferProfile) { viewModel.setBufferProfile(p) }
            }
        }
        SwitchRow(
            title = stringResource(R.string.settings_software_decoder),
            hint = stringResource(R.string.settings_software_decoder_hint),
            checked = useSoftwareDecoder,
            onChange = viewModel::setSoftwareDecoder,
        )
        SwitchRow(
            title = "Son kanaldan devam et",
            hint = "Uygulama açılınca en son izlenen canlı kanal başlar.",
            checked = resumeLastChannel,
            onChange = viewModel::setResumeLastChannel,
        )
        SwitchRow(
            title = "Hafif mod (zayıf TV kutuları)",
            hint = "Animasyonları ve büyük logoları kapatır, daha küçük tampon kullanır.",
            checked = liteMode,
            onChange = viewModel::setLiteMode,
        )

        ParentalSection(viewModel)
        HiddenChannelsSection(viewModel)

        // --- Puan servisleri ---
        SectionTitle(stringResource(R.string.settings_rating_services) + if (isPro) "" else " · Pro")
        var tmdbInput by remember(tmdbApiKey) { mutableStateOf(tmdbApiKey) }
        SecretField(value = tmdbInput, label = "TMDB API anahtarı (v3)") {
            tmdbInput = it
            viewModel.setTmdbApiKey(it)
        }
        Spacer(modifier = Modifier.height(8.dp))
        var omdbInput by remember(omdbApiKey) { mutableStateOf(omdbApiKey) }
        SecretField(value = omdbInput, label = "OMDb API anahtarı (isteğe bağlı)") {
            omdbInput = it
            viewModel.setOmdbApiKey(it)
        }

        // --- Yedekleme (Pro) ---
        SectionTitle("Yedekle ve geri yükle" + if (isPro) "" else " · Pro")
        Hint("Profiller, favoriler, gizli kanallar, izleme geçmişi ve ayarlar tek dosyaya yazılır. Dosya liste şifrelerini içerir; güvenli bir yerde saklayın.")
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            OutlinedButton(onClick = {
                if (isPro) exportLauncher.launch("teti-yedek.json") else onOpenPaywall()
            }, shape = RoundedCornerShape(8.dp)) { Text("Yedekle") }
            OutlinedButton(onClick = {
                if (isPro) importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) else onOpenPaywall()
            }, shape = RoundedCornerShape(8.dp)) { Text("Geri yükle") }
        }

        MetricsSection(viewModel)

        // --- Pro ---
        SectionTitle(stringResource(R.string.settings_pro_title))
        Hint(stringResource(R.string.settings_pro_subtitle))
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onOpenPaywall,
            modifier = Modifier.padding(horizontal = 16.dp).height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(12.dp),
        ) { Text(stringResource(R.string.settings_pro_button)) }

        SectionTitle(stringResource(R.string.settings_legal_title))
        OutlinedButton(
            onClick = { showDisclaimer = true },
            modifier = Modifier.padding(horizontal = 16.dp).height(52.dp),
            shape = RoundedCornerShape(12.dp),
        ) { Text(stringResource(R.string.settings_disclaimer_button)) }
        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showDisclaimer) {
        DisclaimerDialog(onAccept = { showDisclaimer = false }, onDismiss = { showDisclaimer = false })
    }

    message?.let {
        AlertDialog(
            onDismissRequest = viewModel::dismissMessage,
            text = { Text(it) },
            confirmButton = { TextButton(onClick = viewModel::dismissMessage) { Text("Tamam") } },
        )
    }

    deleteCandidate?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Profil silinsin mi?") },
            text = { Text("\"${profile.name}\" ile birlikte kanalları, rehberi, favorileri ve izleme geçmişi silinir.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteProfile(profile)
                    deleteCandidate = null
                }) { Text("Sil", color = DarkRed) }
            },
            dismissButton = { TextButton(onClick = { deleteCandidate = null }) { Text("İptal") } },
        )
    }

    if (showAddDialog) {
        AddProfileDialog(
            onDismiss = { showAddDialog = false },
            onPickedLocalFile = viewModel::persistLocalFile,
            onSave = { profile ->
                viewModel.addProfile(
                    profile,
                    onAdded = { showAddDialog = false },
                    onLimitReached = {
                        showAddDialog = false
                        onOpenPaywall()
                    },
                )
            },
        )
    }
}

private fun profileTypeLabel(type: PlaylistType): String =
    when (type) {
        PlaylistType.XTREAM -> "Xtream Codes"
        PlaylistType.M3U_URL -> "M3U bağlantısı"
        PlaylistType.M3U_LOCAL -> "Yerel M3U dosyası"
    }

private fun lastSyncLabel(time: Long): String =
    if (time <= 0) {
        " • senkronize edilmedi"
    } else {
        " • " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(time))
    }

@Composable
private fun SectionTitle(text: String) {
    Spacer(modifier = Modifier.height(24.dp))
    Text(text, color = TeTiText, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
    Spacer(modifier = Modifier.height(6.dp))
}

@Composable
private fun Hint(text: String) {
    Text(text, color = TeTiMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
}

@Composable
private fun OptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.height(44.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = if (selected) DarkRed else DarkSurface,
                contentColor = if (selected) TeTiAmberDeep else TeTiText,
            ),
        shape = RoundedCornerShape(12.dp),
    ) { Text(label, fontSize = 12.sp) }
}

@Composable
private fun SwitchRow(
    title: String,
    hint: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Spacer(modifier = Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TeTiText, style = MaterialTheme.typography.bodyLarge)
            Text(hint, color = TeTiMuted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedThumbColor = DarkRed))
    }
}

@Composable
private fun SecretField(
    value: String,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    onChange: (String) -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = modifier,
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (visible) "Gizle" else "Göster",
                )
            }
        },
    )
}

@Composable
private fun ParentalSection(viewModel: SettingsViewModel) {
    val enabled by viewModel.parentalEnabled.collectAsState()
    val locked by viewModel.lockedCategories.collectAsState()
    val categories by viewModel.categories.collectAsState()
    var pinDialog by remember { mutableStateOf<PinMode?>(null) }
    var showCategories by remember { mutableStateOf(false) }

    SectionTitle("Ebeveyn kilidi")
    Hint(
        if (enabled) {
            "Açık. ${locked.size} kategori PIN girilene kadar listelerde ve aramada gizlenir."
        } else {
            "Seçtiğiniz kategorileri 4-8 haneli PIN ile gizler."
        },
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
        if (enabled) {
            OutlinedButton(onClick = { pinDialog = PinMode.UNLOCK_FOR_CATEGORIES }, shape = RoundedCornerShape(8.dp)) { Text("Kategoriler") }
            OutlinedButton(onClick = { pinDialog = PinMode.REMOVE }, shape = RoundedCornerShape(8.dp)) { Text("Kilidi kaldır") }
        } else {
            OutlinedButton(onClick = { pinDialog = PinMode.SET }, shape = RoundedCornerShape(8.dp)) { Text("PIN belirle") }
        }
    }

    pinDialog?.let { mode ->
        PinDialog(
            title =
                when (mode) {
                    PinMode.SET -> "Yeni PIN"
                    PinMode.REMOVE -> "Kilidi kaldırmak için PIN"
                    PinMode.UNLOCK_FOR_CATEGORIES -> "PIN"
                },
            onDismiss = { pinDialog = null },
            onSubmit = { pin ->
                val ok =
                    when (mode) {
                        PinMode.SET -> viewModel.setPin(pin)
                        PinMode.REMOVE -> viewModel.clearPin(pin)
                        PinMode.UNLOCK_FOR_CATEGORIES -> viewModel.verifyPin(pin).also { if (it) showCategories = true }
                    }
                if (ok) pinDialog = null
                ok
            },
        )
    }

    if (showCategories) {
        AlertDialog(
            onDismissRequest = { showCategories = false },
            title = { Text("Kilitli kategoriler") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(categories, key = { it }) { category ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { viewModel.toggleLockedCategory(category) }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = category in locked, onCheckedChange = { viewModel.toggleLockedCategory(category) })
                            Text(category, maxLines = 1)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCategories = false }) { Text("Tamam") } },
        )
    }
}

private enum class PinMode { SET, REMOVE, UNLOCK_FOR_CATEGORIES }

@Composable
private fun PinDialog(
    title: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Boolean,
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { v ->
                        pin = v.filter(Char::isDigit).take(8)
                        error = false
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    label = { Text("4-8 hane") },
                    isError = error,
                )
                if (error) Text("PIN hatalı", color = DarkRed, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(enabled = pin.length >= 4, onClick = { error = !onSubmit(pin) }) { Text("Tamam") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } },
    )
}

@Composable
private fun HiddenChannelsSection(viewModel: SettingsViewModel) {
    val hidden by viewModel.hiddenChannels.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    SectionTitle("Gizlenen kanallar")
    Hint(if (hidden.isEmpty()) "Gizlenen kanal yok. Canlı TV listesinde göz ikonuyla kanal gizleyebilirsiniz." else "${hidden.size} kanal gizli.")
    if (hidden.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            OutlinedButton(onClick = { expanded = !expanded }, shape = RoundedCornerShape(8.dp)) { Text(if (expanded) "Listeyi kapat" else "Listele") }
            OutlinedButton(onClick = viewModel::unhideAll, shape = RoundedCornerShape(8.dp)) { Text("Hepsini göster") }
        }
        if (expanded) {
            hidden.take(200).forEach { channel ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(channel.name, color = TeTiText, modifier = Modifier.weight(1f), maxLines = 1)
                    TextButton(onClick = { viewModel.unhide(channel) }) { Text("Göster") }
                }
            }
        }
    }
}

@Composable
private fun MetricsSection(viewModel: SettingsViewModel) {
    val summaries by viewModel.metricSummaries.collectAsState()
    SectionTitle("Performans (bu cihaz)")
    if (summaries.all { it.count == 0 }) {
        Hint("Henüz ölçüm yok. Kanal açtıkça, senkron ve arama yaptıkça süreler burada görünür.")
        return
    }
    summaries.filter { it.count > 0 }.forEach { s ->
        Hint("${s.metric.label}: medyan ${s.medianMs} ms · p90 ${s.p90Ms} ms · son ${s.lastMs} ms (${s.count} ölçüm)")
    }
    TextButton(onClick = viewModel::clearMetrics, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Ölçümleri sıfırla") }
}

@Composable
fun AddProfileDialog(
    onDismiss: () -> Unit,
    onPickedLocalFile: (Uri) -> Unit = {},
    onSave: (PlaylistProfileEntity) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(PlaylistType.XTREAM) }
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var epgUrl by remember { mutableStateOf("") }
    var userAgent by remember { mutableStateOf("") }
    var localName by remember { mutableStateOf<String?>(null) }

    val pickFile =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                onPickedLocalFile(uri)
                serverUrl = uri.toString()
                localName = uri.lastPathSegment?.substringAfterLast('/') ?: "dosya"
                if (name.isBlank()) name = localName.orEmpty().substringBeforeLast('.')
            }
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Yeni profil ekle") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Profil adı") }, singleLine = true)
                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(PlaylistType.XTREAM to "Xtream", PlaylistType.M3U_URL to "M3U URL", PlaylistType.M3U_LOCAL to "Dosya").forEach { (t, label) ->
                        Button(
                            onClick = {
                                if (type != t) serverUrl = ""
                                type = t
                                localName = null
                            },
                            modifier = Modifier.height(44.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = if (type == t) DarkRed else DarkSurface,
                                    contentColor = if (type == t) TeTiAmberDeep else Color.White,
                                ),
                        ) { Text(label, fontSize = 12.sp) }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                if (type == PlaylistType.M3U_LOCAL) {
                    OutlinedButton(
                        onClick = { pickFile.launch(arrayOf("audio/x-mpegurl", "application/x-mpegurl", "application/vnd.apple.mpegurl", "text/plain", "application/octet-stream", "*/*")) },
                        shape = RoundedCornerShape(8.dp),
                    ) { Text(localName?.let { "Seçildi: $it" } ?: "M3U dosyası seç") }
                } else {
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text(if (type == PlaylistType.XTREAM) "Sunucu URL (http://...:port)" else "M3U bağlantısı") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    )
                }

                if (type == PlaylistType.XTREAM) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Kullanıcı adı") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SecretField(value = password, label = "Şifre", modifier = Modifier) { password = it }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = epgUrl,
                    onValueChange = { epgUrl = it },
                    label = { Text("EPG URL (isteğe bağlı)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = userAgent,
                    onValueChange = { userAgent = it },
                    label = { Text("User-Agent (isteğe bağlı)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && serverUrl.isNotBlank(),
                onClick = {
                    onSave(
                        PlaylistProfileEntity(
                            name = name.trim(),
                            type = type,
                            serverUrl = serverUrl.trim(),
                            username = username.trim().ifBlank { null },
                            password = password.trim().ifBlank { null },
                            epgUrl = epgUrl.trim().ifBlank { null },
                            customUserAgent = userAgent.trim().ifBlank { "TeTi-IPTV/1.0" },
                        ),
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = DarkRed, contentColor = TeTiAmberDeep),
            ) { Text("Kaydet") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } },
    )
}
