package com.hzyazilim.betalink.ui.campaigns

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import java.util.Calendar
import android.net.Uri
import android.os.Build
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.window.DialogProperties
import com.hzyazilim.betalink.core.data.Campaign
import com.hzyazilim.betalink.core.data.CampaignRepository
import com.hzyazilim.betalink.ui.wallet.WalletStatusCard
import com.hzyazilim.betalink.core.data.CampaignTask
import com.hzyazilim.betalink.core.data.CampaignTracking
import com.hzyazilim.betalink.core.data.TaskSubmission
import com.hzyazilim.betalink.core.data.FeedbackItem
import com.hzyazilim.betalink.core.notifications.TestReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CampaignBrowserScreen(myTests: Boolean) {
    val context = LocalContext.current
    val repository = remember { CampaignRepository(context) }
    val scope = rememberCoroutineScope()
    var campaigns by remember { mutableStateOf<List<Campaign>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var selectedTaskCampaign by remember { mutableStateOf<Campaign?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(myTests, refresh) {
        loading = true
        val result = withContext(Dispatchers.IO) {
            if (myTests) repository.myCampaigns()
            else {
                val open = repository.listOpenCampaigns()
                val joined = repository.myCampaigns()
                (joined.first + open.first).distinctBy { it.id } to (open.second ?: joined.second)
            }
        }
        campaigns = result.first
        message = result.second
        loading = false
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(18.dp))
        Text(if (myTests) "TESTLERİM" else "KEŞFET", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
        Text(if (myTests) "Katıldığın kampanyalar" else "Açık test kampanyaları", style = MaterialTheme.typography.headlineSmall)
        WalletStatusCard()
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            label = { Text("Test kampanyası ara") },
            placeholder = { Text("Uygulama, açıklama veya kategori") },
            singleLine = true
        )
        if (myTests) {
            Text("Test oluşturma ücreti 50 BP · Bakiyen 50 BP veya üzerindeyse oluşturabilirsin.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            Button(onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("＋ Test oluştur · 50 BP")
            }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp)) }
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.padding(24.dp))
        } else if (campaigns.isEmpty()) {
            if (message == null) {
                Text(
                    if (myTests) "Henüz katıldığın kampanya yok. İstersen geliştirici olarak ilk kampanyanı oluşturabilirsin."
                    else "Şu anda açık kampanya bulunmuyor. Daha sonra tekrar kontrol et.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 20.dp)
                )
            } else {
                TextButton(onClick = { refresh++ }) { Text("Kampanyalar yüklenemedi · Tekrar dene") }
            }
        } else {
            val filteredCampaigns = campaigns.filter {
                it.appName.contains(searchQuery, ignoreCase = true) ||
                    it.description.contains(searchQuery, ignoreCase = true) ||
                    it.category.contains(searchQuery, ignoreCase = true)
            }
            val preferredCategory = campaigns
                .filter { it.membershipStatus == "completed" }
                .groupingBy { it.category.lowercase() }
                .eachCount()
                .maxByOrNull { it.value }?.key
            val deviceAndroid = Build.VERSION.RELEASE.substringBefore(".").toIntOrNull() ?: Build.VERSION.SDK_INT
            val rankedCampaigns = filteredCampaigns.sortedByDescending { item ->
                if (item.membershipStatus != null) -1000
                else {
                    val categoryScore = if (preferredCategory != null && item.category.equals(preferredCategory, true)) 60 else 0
                    val osScore = item.minimumAndroid?.let { (25 - (deviceAndroid - it).coerceAtLeast(0) * 2).coerceIn(0, 25) } ?: 5
                    categoryScore + osScore
                }
            }
            if (filteredCampaigns.isEmpty()) {
                Text("Aramana uygun kampanya bulunamadı.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 20.dp))
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 14.dp)) {
                rankedCampaigns.forEach { campaign ->
                    CampaignCard(
                        campaign = campaign,
                        participantCount = campaign.participantCount,
                        recommended = !myTests && campaign.membershipStatus == null && (
                            (preferredCategory != null && campaign.category.equals(preferredCategory, true)) ||
                            campaign.minimumAndroid == deviceAndroid
                        ),
                        repository = repository,
                        myTests = campaign.membershipStatus != null,
                        refreshKey = refresh,
                        onApply = {
                            scope.launch {
                                val error = withContext(Dispatchers.IO) { repository.applyToCampaign(campaign.id) }
                                message = error ?: "Başvurun alındı. Kampanya sahibinin onayını bekle."
                                if (error == null) refresh++
                            }
                        },
                        onConfirmOptIn = {
                            scope.launch {
                                val error = withContext(Dispatchers.IO) { repository.confirmPlayOptIn(campaign.id) }
                                message = error ?: "Play testine katıldığını beyan ettin. Bu beyan Google Play Console tarafından doğrulanmış değildir."
                                if (error == null) refresh++
                            }
                        },
                        onOpenTasks = { selectedTaskCampaign = campaign },
                        onCheckIn = {
                            scope.launch {
                                val error = withContext(Dispatchers.IO) { repository.checkInToday(campaign.id) }
                                message = error ?: "Bugünkü test onayın kaydedildi."
                                if (error == null) refresh++
                            }
                        }
                    )
                }
            }
        }
    }

    selectedTaskCampaign?.let { campaign ->
        CampaignTaskDialog(campaign, repository, onDismiss = { selectedTaskCampaign = null }, onMessage = { message = it })
    }

    if (showCreate) {
        CreateCampaignDialog(
            onDismiss = { showCreate = false },
            onCreate = { name, url, description, category, target, minAndroid ->
                withContext(Dispatchers.IO) {
                    repository.createCampaign(name, url, description, category, target, minAndroid)
                }
            },
            onCreated = {
                message = "Kampanya oluşturuldu ve yayına alındı."
                refresh++
            }
        )
    }
}

@Composable
private fun CampaignCard(campaign: Campaign, repository: CampaignRepository, myTests: Boolean, refreshKey: Int, participantCount: Int = campaign.participantCount, recommended: Boolean = false, onApply: () -> Unit, onConfirmOptIn: () -> Unit, onCheckIn: () -> Unit, onOpenTasks: () -> Unit) {
    var tracking by remember(campaign.id) { mutableStateOf<CampaignTracking?>(null) }
    var checkinDates by remember(campaign.id) { mutableStateOf<Set<String>>(emptySet()) }
    var shareAccountEmail by remember(campaign.id) { mutableStateOf(false) }
    var showPublicDetails by remember(campaign.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(campaign.id, refreshKey, myTests) {
        if (myTests && campaign.membershipStatus != null) {
            shareAccountEmail = withContext(Dispatchers.IO) { repository.campaignAccountEmailConsent(campaign.id) }.first
        }
        if (myTests && campaign.membershipStatus in listOf("opted_in", "active", "completed")) {
            tracking = withContext(Dispatchers.IO) { repository.trackingSnapshot(campaign.id) }.first
            checkinDates = withContext(Dispatchers.IO) { repository.campaignCheckinDates(campaign.id) }.first
        }
    }
    val todayUtc = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date())
    val checkedToday = todayUtc in checkinDates
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(campaign.category.uppercase(), color = MaterialTheme.colorScheme.secondary, fontSize = 10.sp)
                if (recommended) {
                    Text("SANA UYGUN", color = MaterialTheme.colorScheme.primary, fontSize = 9.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                } else {
                    Text("${campaign.targetTesters} tester hedefi", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (recommended) Text(
                "Android sürümün ve önceki tamamladığın test kategorileriyle eşleşiyor.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp
            )
            TextButton(onClick = { showPublicDetails = true }, modifier = Modifier.padding(top = 2.dp)) {
                Text(campaign.appName, style = MaterialTheme.typography.titleLarge)
            }
            Text("Teste katılan: $participantCount kişi · Başvuru: ${campaign.applicationCount}", color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            if (campaign.description.isNotBlank()) {
                Text(campaign.description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Text(
                campaign.minimumAndroid?.let { "Minimum Android $it" } ?: "Android sürüm kısıtlaması yok",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
            if (!myTests) {
                Button(onClick = onApply, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Text("Test için başvur")
                }
            } else {
                Text("Başvuru durumu: " + when (campaign.membershipStatus) { "applied" -> "İnceleniyor"; "accepted" -> "Kabul edildi"; "waitlisted", "backup" -> "Yedek tester"; "opted_in" -> "Play testine katıldı"; "active" -> "Test devam ediyor"; "completed" -> "Test tamamlandı"; "dropped" -> "Test yarıda bırakıldı"; "rejected" -> "Reddedildi"; else -> "Bilinmiyor" }, color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                if (campaign.membershipStatus != null) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked = shareAccountEmail, onCheckedChange = { shareAccountEmail = it })
                        Text("Hesap Gmail adresimi kampanya geliştiricisiyle paylaş", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = {
                        val selected = shareAccountEmail
                        scope.launch {
                            val error = withContext(Dispatchers.IO) { repository.setCampaignAccountEmailConsent(campaign.id, selected) }
                            if (error != null) shareAccountEmail = !selected
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Gmail paylaşım iznini kaydet") }
                }
                if (campaign.membershipStatus == "accepted") {
                    Button(onClick = onConfirmOptIn, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text("Play testine katıldım")
                    }
                }
                if (campaign.membershipStatus in listOf("opted_in", "active", "completed")) {
                    tracking?.let { progress ->
                        val startDate = progress.startedAt?.substringBefore("T")
                        val endDate = startDate?.let { plusDaysForDisplay(it, progress.requiredDays) }
                        Text("Test durumu: ${progress.status}", color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                        Text("İlerleme: ${progress.elapsedDays.coerceAtMost(progress.requiredDays)}/${progress.requiredDays} gün · Tester: ${progress.activeTesters}/${progress.requiredTesters}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Teste başlangıç: ${startDate ?: "Henüz başlamadı"} · Bitiş: ${endDate ?: "Bekleniyor"}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val calendarDays = (1..progress.requiredDays.coerceAtLeast(1).coerceAtMost(14)).map { day ->
                            val dayDate = startDate?.let { plusDaysForDisplay(it, day - 1) }
                            val marker = when {
                                dayDate == null -> "—"
                                dayDate in checkinDates -> "✓"
                                dayDate < todayUtc -> "!"
                                else -> "·"
                            }
                            "$day $marker"
                        }
                        Text("Günlük katılım takvimi", fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary)
                        calendarDays.chunked(7).forEach { week ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                week.forEach { dayLabel ->
                                    Text(
                                        dayLabel,
                                        modifier = Modifier.weight(1f),
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        Text("✓ Bildirildi  ·  ! Eksik  ·  · Bekleniyor", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        campaign.joinedAt?.substringBefore("T")?.let { Text("Katılım tarihi: $it", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Text(
                            when (progress.status) {
                                "completed" -> "25 BP ödülü tamamlandı"
                                "running", "paused" -> "Bekleyen ödül: 25 BP"
                                else -> "Ödül, test koşulları tamamlandığında verilir"
                            },
                            color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp
                        )
                    }
                    Text("Günlük bildirim: ${checkinDates.size} gün", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = onOpenTasks, modifier = Modifier.fillMaxWidth()) { Text("Görevler ve geri bildirim") }
                    Button(onClick = onCheckIn, enabled = !checkedToday, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(if (checkedToday) "Bugünkü test bildirimi gönderildi" else "Bugün test yaptığımı bildir")
                    }
                }
            }
        }
    }
    if (showPublicDetails) {
        AlertDialog(
            onDismissRequest = { showPublicDetails = false },
            title = { Text(campaign.appName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Teste katılan: $participantCount kişi · Başvuru: ${campaign.applicationCount}", color = MaterialTheme.colorScheme.secondary)
                    Text(if (campaign.description.isNotBlank()) campaign.description else "Geliştirici henüz uygulama açıklaması eklememiş.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Hedef tester: ${campaign.targetTesters}")
                    Text("Kategori: ${campaign.category}")
                    Text(campaign.minimumAndroid?.let { "Minimum Android $it" } ?: "Android sürüm kısıtlaması yok")
                }
            },
            confirmButton = { TextButton(onClick = { showPublicDetails = false }) { Text("Kapat") } }
        )
    }
}

@Composable
private fun CampaignTaskDialog(
    campaign: Campaign,
    repository: CampaignRepository,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tasks by remember { mutableStateOf<List<CampaignTask>>(emptyList()) }
    var taskNotes by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var taskSubmittingId by remember { mutableStateOf<String?>(null) }
    var taskSubmissionErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var taskLoadError by remember { mutableStateOf<String?>(null) }
    var bugDescription by remember { mutableStateOf("") }
    var bugSeverity by remember { mutableStateOf("medium") }
    var bugSteps by remember { mutableStateOf("") }
    var bugAttachment by remember { mutableStateOf<Uri?>(null) }
    var bugSubmitting by remember { mutableStateOf(false) }
    var campaignMessages by remember { mutableStateOf<List<com.hzyazilim.betalink.core.data.CampaignMessage>>(emptyList()) }
    var newCampaignMessage by remember { mutableStateOf("") }
    var messageSending by remember { mutableStateOf(false) }
    val bugImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        bugAttachment = uri
    }
    var tracking by remember { mutableStateOf<CampaignTracking?>(null) }
    var loading by remember { mutableStateOf(true) }
    var feedback by remember { mutableStateOf("") }
    var feedbackSubmitting by remember { mutableStateOf(false) }
    var rating by remember { mutableStateOf(5) }
    LaunchedEffect(campaign.id) {
        val result = withContext(Dispatchers.IO) { repository.tasksForCampaign(campaign.id) }
        tasks = result.first
        taskNotes = result.first.filter { !it.completed }.associate { it.id to it.submissionNotes }
        taskLoadError = result.second
        result.second?.let(onMessage)
        val clock = withContext(Dispatchers.IO) { repository.trackingSnapshot(campaign.id) }
        tracking = clock.first
        clock.second?.let(onMessage)
        val room = withContext(Dispatchers.IO) { repository.listCampaignMessages(campaign.id) }
        campaignMessages = room.first
        room.second?.let(onMessage)
        loading = false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${campaign.appName} · Test görevleri") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tracking?.let { snapshot ->
                    Text("14 günlük takip: ${snapshot.elapsedDays}/${snapshot.requiredDays} gün · Aktif tester: ${snapshot.activeTesters}/${snapshot.requiredTesters}", color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp)
                    Text("Durum: ${snapshot.status}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("TEST TAKVİMİ VE HATIRLATICI", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                                Text("Test görevlerini unutmamak için telefonuna yerel bir hatırlatıcı kur. Seçtiğin saat cihazının yerel saatidir.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                Button(
                                    onClick = {
                                        val now = Calendar.getInstance()
                                        DatePickerDialog(
                                            context,
                                            { _, year, month, day ->
                                                val selected = Calendar.getInstance().apply {
                                                    set(Calendar.YEAR, year)
                                                    set(Calendar.MONTH, month)
                                                    set(Calendar.DAY_OF_MONTH, day)
                                                    set(Calendar.SECOND, 0)
                                                    set(Calendar.MILLISECOND, 0)
                                                }
                                                val timeNow = Calendar.getInstance()
                                                TimePickerDialog(
                                                    context,
                                                    { _, hour, minute ->
                                                        selected.set(Calendar.HOUR_OF_DAY, hour)
                                                        selected.set(Calendar.MINUTE, minute)
                                                        val error = TestReminderScheduler.schedule(
                                                            context, campaign.id, campaign.appName, selected.timeInMillis
                                                        )
                                                        onMessage(error ?: "Test hatırlatıcın telefonuna kaydedildi.")
                                                    },
                                                    timeNow.get(Calendar.HOUR_OF_DAY),
                                                    timeNow.get(Calendar.MINUTE),
                                                    true
                                                ).show()
                                            },
                                            now.get(Calendar.YEAR),
                                            now.get(Calendar.MONTH),
                                            now.get(Calendar.DAY_OF_MONTH)
                                        ).apply { datePicker.minDate = System.currentTimeMillis() }.show()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("＋ Test hatırlatıcısı kur") }
                            }
                        }
                    }
                    if (loading) item { CircularProgressIndicator() }
                    taskLoadError?.let { loadError ->
                        item {
                            Text(loadError, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                            TextButton(onClick = {
                                scope.launch {
                                    loading = true
                                    val retry = withContext(Dispatchers.IO) { repository.tasksForCampaign(campaign.id) }
                                    tasks = retry.first
                                    taskNotes = retry.first.filter { !it.completed }.associate { it.id to it.submissionNotes }
                                    taskLoadError = retry.second
                                    loading = false
                                }
                            }) { Text("Görevleri tekrar yükle") }
                        }
                    }
                    items(tasks, key = { it.id }) { task ->
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(task.title, style = MaterialTheme.typography.titleSmall)
                            Text(task.description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            when (task.submissionStatus) {
                                "approved" -> Text("Geliştirici tarafından onaylandı ✓", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
                                "submitted" -> Text("Gönderildi · Geliştirici incelemesi bekleniyor", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
                                "needs_changes" -> Text(
                                    "Geliştiricinin düzeltme isteği: ${task.reviewNotes.ifBlank { "Görev açıklamasını kontrol edip yeniden gönder." }}",
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 11.sp
                                )
                            }
                            taskSubmissionErrors[task.id]?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
                            if (!task.completed) {
                                OutlinedTextField(
                                    value = taskNotes[task.id].orEmpty(),
                                    onValueChange = { value -> taskNotes = taskNotes + (task.id to value.take(2000)); taskSubmissionErrors = taskSubmissionErrors - task.id },
                                    label = { Text(if (task.submissionStatus == "needs_changes") "Düzeltme sonrası test açıklaman" else "Test notun (isteğe bağlı)") },
                                    minLines = 2,
                                    enabled = taskSubmittingId != task.id,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        scope.launch {
                                            if (taskSubmittingId != null) return@launch
                                            taskSubmittingId = task.id
                                            try {
                                                val note = taskNotes[task.id].orEmpty().ifBlank { "Görev tamamlandı." }
                                                val error = withContext(Dispatchers.IO) { repository.submitTask(task.id, note) }
                                                if (error != null) {
                                                    taskSubmissionErrors = taskSubmissionErrors + (task.id to error)
                                                    onMessage(error)
                                                } else {
                                                    taskSubmissionErrors = taskSubmissionErrors - task.id
                                                    onMessage(if (task.submissionStatus == "needs_changes") "Düzeltme tekrar gönderildi." else "Görev geliştirici onayına gönderildi.")
                                                    val updated = withContext(Dispatchers.IO) { repository.tasksForCampaign(campaign.id) }
                                                    tasks = updated.first
                                                    taskLoadError = updated.second
                                                    taskNotes = updated.first.filter { !it.completed }.associate { it.id to it.submissionNotes }
                                                }
                                            } finally {
                                                taskSubmittingId = null
                                            }
                                        }
                                    },
                                    enabled = taskSubmittingId == null,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        when {
                                            taskSubmittingId == task.id -> "Gönderiliyor…"
                                            task.submissionStatus == "needs_changes" -> "Düzeltmeyi tekrar gönder"
                                            taskSubmissionErrors.containsKey(task.id) -> "Tekrar dene"
                                            else -> "Tamamlandı olarak gönder"
                                        }
                                    )
                                }
                            }
                        }
                    }
                    item {
                        Text("KAMPANYA MESAJLARI", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                        Text("Bu oda yalnızca kampanya geliştiricisi ve kabul edilmiş tester'lar içindir.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        campaignMessages.takeLast(8).forEach { chat ->
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                                Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(chat.senderName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                    Text(chat.body, style = MaterialTheme.typography.bodySmall)
                                    Text(chat.createdAt.replace("T", " ").take(16), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = newCampaignMessage,
                            onValueChange = { newCampaignMessage = it.take(1000) },
                            label = { Text("Kampanya odasına mesaj yaz") },
                            minLines = 2,
                            enabled = !messageSending,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    if (messageSending) return@launch
                                    messageSending = true
                                    try {
                                        val error = withContext(Dispatchers.IO) { repository.sendCampaignMessage(campaign.id, newCampaignMessage) }
                                        onMessage(error ?: "Mesaj gönderildi.")
                                        if (error == null) {
                                            newCampaignMessage = ""
                                            campaignMessages = withContext(Dispatchers.IO) { repository.listCampaignMessages(campaign.id) }.first
                                        }
                                    } finally {
                                        messageSending = false
                                    }
                                }
                            },
                            enabled = !messageSending && newCampaignMessage.trim().isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (messageSending) "Gönderiliyor…" else "Mesajı gönder") }
                    }
                    item {
                        Text("HATA BİLDİRİMİ", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                        Text("Uygulamada karşılaştığın hatayı geliştiriciye ilet. İstersen ekran görüntüsü de ekleyebilirsin.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        Text("Önem derecesi", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        listOf(
                            listOf("low" to "Düşük", "medium" to "Orta"),
                            listOf("high" to "Yüksek", "critical" to "Kritik")
                        ).forEach { severityRow ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                severityRow.forEach { (value, label) ->
                                    TextButton(
                                        onClick = { bugSeverity = value },
                                        enabled = !bugSubmitting,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (bugSeverity == value) "✓ $label" else label, maxLines = 1)
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = bugSteps,
                            onValueChange = { bugSteps = it.take(5000) },
                            label = { Text("Tekrar oluşturma adımları (isteğe bağlı)") },
                            minLines = 2,
                            enabled = !bugSubmitting,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = bugDescription,
                            onValueChange = { bugDescription = it.take(5000) },
                            label = { Text("Hata nasıl oluştu? Ne bekliyordun?") },
                            minLines = 3,
                            enabled = !bugSubmitting,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            onClick = { bugImagePicker.launch("image/*") },
                            enabled = !bugSubmitting
                        ) { Text(if (bugAttachment == null) "＋ Ekran görüntüsü ekle" else "Görsel seçildi · Değiştir") }
                        bugAttachment?.let {
                            Text("Ek: ${it.lastPathSegment ?: "seçilen görsel"}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                            TextButton(onClick = { bugAttachment = null }, enabled = !bugSubmitting) { Text("Görseli kaldır") }
                        }
                        Text("JPG, PNG veya WebP · En fazla 5 MB. Cihaz ve uygulama sürümü otomatik eklenir.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                        Button(
                            onClick = {
                                scope.launch {
                                    if (bugSubmitting) return@launch
                                    bugSubmitting = true
                                    try {
                                        val error = withContext(Dispatchers.IO) {
                                            repository.submitBugReport(campaign.id, bugDescription, bugAttachment, bugSeverity, bugSteps)
                                        }
                                        onMessage(error ?: "Hata bildirimin geliştiriciye iletildi.")
                                        if (error == null) {
                                            bugDescription = ""
                                            bugSteps = ""
                                            bugSeverity = "medium"
                                            bugAttachment = null
                                        }
                                    } finally {
                                        bugSubmitting = false
                                    }
                                }
                            },
                            enabled = !bugSubmitting && bugDescription.trim().length in 10..5000,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (bugSubmitting) "Gönderiliyor…" else "Hata bildir") }
                    }
                    item {
                        Text("Genel geri bildirimin", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(feedback, { feedback = it.take(5000) }, label = { Text("Deneyimini ve sorunları yaz") }, minLines = 3, enabled = !feedbackSubmitting)
                        Text("Puan: $rating / 5")
                        Row {
                            (1..5).forEach { score ->
                                TextButton(onClick = { rating = score }) { Text(if (score == rating) "[$score]" else "$score") }
                            }
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    if (feedbackSubmitting) return@launch
                                    feedbackSubmitting = true
                                    try {
                                        val error = withContext(Dispatchers.IO) { repository.sendFeedback(campaign.id, feedback, rating) }
                                        onMessage(error ?: "Geri bildirimin geliştiriciye iletildi.")
                                        if (error == null) feedback = ""
                                    } finally {
                                        feedbackSubmitting = false
                                    }
                                }
                            },
                            enabled = !feedbackSubmitting && feedback.trim().length in 5..5000,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (feedbackSubmitting) "Gönderiliyor…" else "Geri bildirimi gönder") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } }
    )
}

@Composable
private fun CreateCampaignDialog(
    onDismiss: () -> Unit,
    onCreate: suspend (String, String, String, String, Int, Int?) -> String?,
    onCreated: () -> Unit
) {
    val submitScope = rememberCoroutineScope()
    var submitting by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("other") }
    var target by remember { mutableStateOf("12") }
    var android by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(stiffness = 500f),
        label = "publish-button-scale"
    )

    AlertDialog(
        modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 560.dp).imePadding(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        onDismissRequest = { if (!submitting) onDismiss() },
        title = { Text("Yeni test kampanyası", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(name, { name = it }, label = { Text("Uygulama adı") }, singleLine = true)
                OutlinedTextField(url, { url = it }, label = { Text("Google Play kapalı test katılım bağlantısı") }, singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("Açıklama ve test beklentileri") }, minLines = 2)
                OutlinedTextField(category, { category = it }, label = { Text("Kategori (ör. productivity)") }, singleLine = true)
                OutlinedTextField(target, { target = it }, label = { Text("Tester hedefi (12 önerilir)") }, singleLine = true)
                OutlinedTextField(android, { android = it }, label = { Text("Minimum Android (isteğe bağlı)") }, singleLine = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(
                enabled = !submitting,
                interactionSource = interactionSource,
                modifier = Modifier.graphicsLayer(scaleX = buttonScale, scaleY = buttonScale),
                onClick = {
                    val count = target.toIntOrNull()
                    val min = android.takeIf { it.isNotBlank() }?.toIntOrNull()
                    when {
                        name.trim().length < 2 -> error = "Uygulama adını gir."
                        !url.trim().startsWith("https://") -> error = "Google Play bağlantısı https:// ile başlamalı."
                        count == null || count !in 12..1000 -> error = "Kapalı test hedefi en az 12, en fazla 1000 tester olmalı."
                        android.isNotBlank() && (min == null || min < 1) -> error = "Android sürümünü sayı olarak gir."
                        else -> submitScope.launch {
                            submitting = true
                            error = runCatching {
                                onCreate(name.trim(), url.trim(), description.trim(), category.ifBlank { "other" }, count, min)
                            }.getOrElse { it.message ?: "Kampanya yayınlanırken beklenmeyen bir hata oluştu." }
                            if (error == null) {
                                onCreated()
                                onDismiss()
                            }
                            submitting = false
                        }
                    }
                }
            ) {
                if (submitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Text(" Yayınlanıyor…")
                } else Text("Yayınla")
            }
        },
        dismissButton = {
            TextButton(enabled = !submitting, onClick = onDismiss) { Text("Vazgeç") }
        }
    )
}

@Composable
fun MyTestsHub() {
    var selected by remember { mutableStateOf("Kampanyalarım") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.FilterChip(
                selected = selected == "Kampanyalarım", onClick = { selected = "Kampanyalarım" },
                label = { Text("Kampanyalarım") }
            )
            androidx.compose.material3.FilterChip(
                selected = selected == "Grup testlerim", onClick = { selected = "Grup testlerim" },
                label = { Text("Grup testlerim") }
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (selected == "Kampanyalarım") TestlerimRedesignScreen() else MyGroupTestsScreen()
        }
    }
}

private data class MyGroupProgress(
    val group: com.hzyazilim.betalink.core.data.TesterGroup,
    val snapshot: com.hzyazilim.betalink.core.data.GroupSnapshot,
    val checkinDates: Set<String>,
    val completionConfirmed: Boolean
)

@Composable
fun MyGroupTestsScreen() {
    val context = LocalContext.current
    val repository = remember(context) { CampaignRepository(context) }
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<List<MyGroupProgress>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var confirmingGroupId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refresh) {
        loading = true
        val groupsResult = withContext(Dispatchers.IO) { repository.listGroups() }
        message = groupsResult.second
        val approved = groupsResult.first.filter { it.membershipStatus == "approved" && !it.isCreator }
        val rows = mutableListOf<MyGroupProgress>()
        for (group in approved) {
            val snapshotResult = withContext(Dispatchers.IO) { repository.groupSnapshot(group.id) }
            val snapshot = snapshotResult.first
            if (snapshot != null) {
                val checkins = withContext(Dispatchers.IO) { repository.groupCheckinDates(group.id) }
                val completionConfirmed = if (snapshot.status == "completed") {
                    withContext(Dispatchers.IO) { repository.groupCompletionConfirmed(group.id) }.first == true
                } else false
                rows += MyGroupProgress(group, snapshot, checkins.first, completionConfirmed)
            } else if (snapshotResult.second != null) {
                message = snapshotResult.second
            }
        }
        progress = rows
        loading = false
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(12.dp))
        Text("TESTÇİ OLARAK KATILDIĞIN GRUPLAR", color = MaterialTheme.colorScheme.secondary, fontSize = 10.sp)
        Text("Grup test takibin", style = MaterialTheme.typography.headlineSmall)
        WalletStatusCard()
        Text("Günlük bildirimin ve 14 günlük grup sürecin burada takip edilir. Günlük bildirim kendi beyanındır; otomatik görev teslimleri ayrıca kaydedilir.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
        if (loading) CircularProgressIndicator(Modifier.padding(24.dp))
        else if (progress.isEmpty()) Text("Henüz onaylanmış bir tester grubuna katılmadın.", modifier = Modifier.padding(top = 18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 12.dp)) {
            items(progress, key = { it.group.id }) { item ->
                val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                    .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date())
                val checkedToday = today in item.checkinDates
                val start = item.snapshot.startedAt?.substringBefore("T")
                val end = start?.let { plusDaysForDisplay(it, item.snapshot.requiredDays - 1) }
                Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(item.group.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            when (item.snapshot.status) {
                                "running" -> "Test devam ediyor"
                                "completed" -> "14 günlük test tamamlandı"
                                "paused" -> "Test duraklatıldı"
                                else -> "En az 12 tester bekleniyor"
                            },
                            color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp
                        )
                        Text("İlerleme: ${item.snapshot.elapsedDays.coerceAtMost(item.snapshot.requiredDays)}/${item.snapshot.requiredDays} gün · ${item.snapshot.approvedMembers}/${item.snapshot.requiredMembers} tester", fontSize = 11.sp)
                        Text("Başlangıç: ${start ?: "Henüz başlamadı"} · Bitiş: ${end ?: "Bekleniyor"}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Günlük bildirim: ${item.checkinDates.size} gün", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            when (item.snapshot.status) {
                                "completed" -> "25 BP grup ödülü tamamlandı"
                                "running", "paused" -> "Bekleyen ödül: 25 BP"
                                else -> "Ödül, en az 12 onaylı tester ve 14 günlük süreç tamamlandığında verilir"
                            },
                            color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp
                        )
                        if (item.snapshot.status == "completed") {
                            if (item.completionConfirmed) {
                                Text("Test sürecini bitirdim ✓ · Onayın kaydedildi.", color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp)
                            } else {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            if (confirmingGroupId != null) return@launch
                                            confirmingGroupId = item.group.id
                                            try {
                                                val result = withContext(Dispatchers.IO) { repository.confirmGroupTestCompleted(item.group.id) }
                                                message = result.second ?: if (result.first == true) "Bu grubun test bitirme onayı kaydedildi." else "Bitirme onayın zaten kayıtlı."
                                                if (result.second == null) {
                                                    progress = progress.map { current ->
                                                        if (current.group.id == item.group.id) current.copy(completionConfirmed = true) else current
                                                    }
                                                }
                                            } finally {
                                                confirmingGroupId = null
                                            }
                                        }
                                    },
                                    enabled = confirmingGroupId == null,
                                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp)
                                ) { Text(if (confirmingGroupId == item.group.id) "Kaydediliyor…" else "Test sürecini bitirdim") }
                            }
                        } else {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) { repository.checkInGroupToday(item.group.id) }
                                        message = result.second ?: if (result.first == true) "Bugünkü grup test bildirimin kaydedildi." else "Bugünkü bildirimin zaten kayıtlı."
                                        if (result.second == null) refresh++
                                    }
                                },
                                enabled = !checkedToday && item.snapshot.status == "running",
                                modifier = Modifier.fillMaxWidth().padding(top = 5.dp)
                            ) {
                                Text(
                                    when {
                                        checkedToday -> "Bugünkü bildirim gönderildi"
                                        item.snapshot.status == "paused" -> "Grup duraklatıldı · Bildirim gerekmiyor"
                                        else -> "Bugün test yaptığımı bildir"
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun plusDaysForDisplay(isoDate: String, days: Int): String {
    return try {
        val parser = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        parser.timeZone = java.util.TimeZone.getTimeZone("UTC")
        val date = parser.parse(isoDate) ?: return isoDate
        val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        calendar.time = date
        calendar.add(java.util.Calendar.DAY_OF_YEAR, days.coerceAtLeast(0))
        parser.format(calendar.time)
    } catch (_: Exception) { isoDate }
}

@Composable
private fun DeveloperReviewDialog(
    campaign: Campaign,
    repository: CampaignRepository,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var submissions by remember { mutableStateOf<List<TaskSubmission>>(emptyList()) }
    var feedbackItems by remember { mutableStateOf<List<FeedbackItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(campaign.id) {
        val tasks = withContext(Dispatchers.IO) { repository.taskSubmissions(campaign.id) }
        submissions = tasks.first
        tasks.second?.let(onMessage)
        val feedback = withContext(Dispatchers.IO) { repository.feedbackForCampaign(campaign.id) }
        feedbackItems = feedback.first
        feedback.second?.let(onMessage)
        loading = false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${campaign.appName} · İnceleme") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (loading) CircularProgressIndicator()
                Text("Görev teslimleri", style = MaterialTheme.typography.titleSmall)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (submissions.isEmpty()) item { Text("Henüz görev teslimi yok.") }
                    items(submissions, key = { it.id }) { submission ->
                        var correctionNote by remember(submission.id) { mutableStateOf(submission.reviewNotes) }
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(submission.taskTitle, style = MaterialTheme.typography.bodyMedium)
                            Text("Tester ${submission.testerId.take(8)}… · " + when (submission.status) { "submitted" -> "İncelemede"; "needs_changes" -> "Düzeltme bekliyor"; "approved" -> "Onaylandı"; else -> submission.status }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                            if (submission.notes.isNotBlank()) Text("Tester notu: ${submission.notes}", fontSize = 11.sp)
                            if (submission.reviewNotes.isNotBlank()) Text("Düzeltme açıklaması: ${submission.reviewNotes}", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                            if (submission.status == "submitted") {
                                OutlinedTextField(
                                    value = correctionNote,
                                    onValueChange = { correctionNote = it.take(2000) },
                                    label = { Text("Düzeltme gerekçesi (reddederken zorunlu)") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row {
                                    TextButton(onClick = {
                                        scope.launch {
                                            val error = withContext(Dispatchers.IO) { repository.reviewTaskSubmission(submission.id, true) }
                                            onMessage(error ?: "Görev onaylandı.")
                                            if (error == null) submissions = withContext(Dispatchers.IO) { repository.taskSubmissions(campaign.id) }.first
                                        }
                                    }) { Text("Onayla") }
                                    TextButton(onClick = {
                                        scope.launch {
                                            val error = withContext(Dispatchers.IO) { repository.reviewTaskSubmission(submission.id, false, correctionNote) }
                                            onMessage(error ?: "Düzeltme isteği tester'a iletildi.")
                                            if (error == null) submissions = withContext(Dispatchers.IO) { repository.taskSubmissions(campaign.id) }.first
                                        }
                                    }) { Text("Düzeltme iste") }
                                }
                            }
                        }
                    }
                    item { Text("Tester geri bildirimleri", style = MaterialTheme.typography.titleSmall) }
                    if (feedbackItems.isEmpty()) item { Text("Henüz geri bildirim yok.") }
                    items(feedbackItems, key = { it.id }) { item ->
                        var reply by remember(item.id) { mutableStateOf(item.reply.orEmpty()) }
                        Column {
                            Text("${item.rating ?: "—"}/5 · " + if (item.status == "resolved") "Çözüldü" else "Açık", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
                            Text(item.body, fontSize = 13.sp)
                            Row {
                                TextButton(onClick = {
                                    scope.launch {
                                        val error = withContext(Dispatchers.IO) {
                                            repository.reportUser(item.testerId, campaign.id, "suspicious_feedback", "Geri bildirim geliştirici tarafından incelenmek üzere bildirildi.")
                                        }
                                        onMessage(error ?: "Geri bildirim yönetici incelemesine gönderildi.")
                                    }
                                }) { Text("Şikâyet et") }
                                TextButton(onClick = {
                                    scope.launch {
                                        val error = withContext(Dispatchers.IO) { repository.blockUser(item.testerId) }
                                        onMessage(error ?: "Tester engellendi.")
                                    }
                                }) { Text("Engelle") }
                            }
                            OutlinedTextField(reply, { reply = it }, label = { Text("Geliştirici yanıtı") }, minLines = 2)
                            Button(
                                onClick = {
                                    scope.launch {
                                        val error = withContext(Dispatchers.IO) { repository.replyToFeedback(item.id, reply, true) }
                                        onMessage(error ?: "Yanıt kaydedildi ve geri bildirim çözüldü.")
                                        if (error == null) feedbackItems = withContext(Dispatchers.IO) { repository.feedbackForCampaign(campaign.id) }.first
                                    }
                                },
                                enabled = reply.trim().isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Yanıtla ve çözüldü işaretle") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } }
    )
}

@Composable
private fun DeveloperTesterReliabilityDialog(campaignId: String, testerId: String, repository: CampaignRepository, onDismiss: () -> Unit) {
    var data by remember { mutableStateOf<com.hzyazilim.betalink.core.data.TesterReliability?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(campaignId,testerId) {
        val result = withContext(Dispatchers.IO) { repository.testerReliabilityForCampaign(campaignId,testerId) }
        data = result.first
        error = result.second
        loading = false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tester güvenilirlik profili") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (loading) CircularProgressIndicator()
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                data?.let {
                    Text("Katıldığı test: ${it.testsJoined}")
                    Text("Tamamladığı test: ${it.testsCompleted}")
                    Text("Devamsızlık nedeniyle ayrıldığı: ${it.testsDropped}")
                    Text("Günlük bildirim: ${it.dailyCheckins} · Kaçırılan gün: ${it.missedDays}")
                    Text("Katılım güvenilirliği: ${it.attendancePercent}%")
                    Text("İtibar puanı: ${it.reputationPoints}")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } }
    )
}

@Composable
private fun DeveloperCampaignReportDialog(campaign: Campaign, repository: CampaignRepository, onDismiss: () -> Unit, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<com.hzyazilim.betalink.core.data.CampaignReport?>(null) }
    var feedback by remember { mutableStateOf<com.hzyazilim.betalink.core.data.FeedbackSummary?>(null) }
    var bugReports by remember { mutableStateOf<List<com.hzyazilim.betalink.core.data.BugReport>>(emptyList()) }
    var campaignMessages by remember { mutableStateOf<List<com.hzyazilim.betalink.core.data.CampaignMessage>>(emptyList()) }
    var newCampaignMessage by remember { mutableStateOf("") }
    var messageSending by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var pendingCsv by remember { mutableStateOf("") }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            runCatching {
                val output = context.contentResolver.openOutputStream(uri) ?: error("Dosya açılamadı.")
                output.bufferedWriter(Charsets.UTF_8).use { it.write(pendingCsv) }
            }.onSuccess { onMessage("Kampanya CSV raporu kaydedildi.") }
                .onFailure { onMessage("Rapor kaydedilemedi: ${it.message ?: "Bilinmeyen hata"}") }
        }
    }
    LaunchedEffect(campaign.id) {
        val r = withContext(Dispatchers.IO) { repository.campaignReport(campaign.id) }
        report = r.first
        r.second?.let(onMessage)
        val f = withContext(Dispatchers.IO) { repository.campaignFeedbackSummary(campaign.id) }
        feedback = f.first
        f.second?.let(onMessage)
        val bugs = withContext(Dispatchers.IO) { repository.bugReportsForCampaign(campaign.id) }
        bugReports = bugs.first
        bugs.second?.let(onMessage)
        val room = withContext(Dispatchers.IO) { repository.listCampaignMessages(campaign.id) }
        campaignMessages = room.first
        room.second?.let(onMessage)
        loading = false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${campaign.appName} · Test raporu") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                if (loading) CircularProgressIndicator()
                report?.let {
                    Text("Katılımcı özeti", style = MaterialTheme.typography.titleSmall)
                    Text("Aktif tester: ${it.activeTesters} / ${campaign.targetTesters}")
                    Text("Yedek tester: ${it.backupTesters} · Ayrılan: ${it.droppedTesters}")
                    Text("Günlük test bildirimleri: ${it.totalCheckins}")
                    Text("Geri bildirim: ${it.feedbackCount} · Ortalama puan: ${it.averageRating?.toString() ?: "Henüz yok"}")
                    Text("Hata: ${it.bugReports} · Öneri: ${it.suggestions}")
                }
                Button(
                    enabled = !loading && report != null,
                    onClick = {
                        report?.let { summary ->
                            pendingCsv = campaignReportCsv(campaign, summary, feedback, bugReports)
                            val safeName = campaign.appName.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
                            csvLauncher.launch("Betalink-$safeName-rapor.csv")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Raporu CSV olarak dışa aktar") }
                if (bugReports.isNotEmpty()) {
                    Text("HATA BİLDİRİMLERİ (${bugReports.size})", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                    bugReports.take(8).forEach { bug ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("[${bug.severity.uppercase()}] ${bug.description}", style = MaterialTheme.typography.bodyMedium)
                                if (bug.reproductionSteps.isNotBlank()) Text("Tekrar adımları: ${bug.reproductionSteps}", fontSize = 11.sp)
                                Text("${bug.deviceModel} · Android ${bug.androidVersion} · Betalink ${bug.appVersion}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                                Text("Durum: ${bug.status} · ${bug.createdAt.take(10)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                                bug.attachmentUrl?.let { imageUrl ->
                                    TextButton(onClick = {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(imageUrl))) }
                                            .onFailure { onMessage("Ekran görüntüsü açılamadı.") }
                                    }) { Text("Ekran görüntüsünü aç") }
                                }
                            }
                        }
                    }
                }
                feedback?.let {
                    Text("Geri bildirim özeti", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 5.dp))
                    Text("Deneyim: ${it.experiences} · Çözülen: ${it.resolved}")
                    Text("Hata bildirimi: ${it.bugs} · Öneri: ${it.suggestions}")
                    Text("Ortalama değerlendirme: ${it.averageRating?.toString() ?: "Henüz yok"}")
                }
                Text("KAMPANYA MESAJ ODASI", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                campaignMessages.takeLast(8).forEach { chat ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(chat.senderName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            Text(chat.body, style = MaterialTheme.typography.bodySmall)
                            Text(chat.createdAt.replace("T", " ").take(16), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp)
                        }
                    }
                }
                OutlinedTextField(
                    value = newCampaignMessage,
                    onValueChange = { newCampaignMessage = it.take(1000) },
                    label = { Text("Tester grubuna mesaj gönder") },
                    minLines = 2,
                    enabled = !messageSending,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        scope.launch {
                            if (messageSending) return@launch
                            messageSending = true
                            try {
                                val error = withContext(Dispatchers.IO) { repository.sendCampaignMessage(campaign.id, newCampaignMessage) }
                                onMessage(error ?: "Mesaj gönderildi.")
                                if (error == null) {
                                    newCampaignMessage = ""
                                    campaignMessages = withContext(Dispatchers.IO) { repository.listCampaignMessages(campaign.id) }.first
                                }
                            } finally {
                                messageSending = false
                            }
                        }
                    },
                    enabled = !messageSending && newCampaignMessage.trim().isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (messageSending) "Gönderiliyor…" else "Mesajı gönder") }
                if (!loading && report == null) Text("Rapor verisi henüz oluşmadı.")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } }
    )
}

@Composable
private fun DeveloperCampaignsScreen() {
    val context = LocalContext.current
    val repository = remember { CampaignRepository(context) }
    val scope = rememberCoroutineScope()
    var campaigns by remember { mutableStateOf<List<Campaign>>(emptyList()) }
    var analytics by remember { mutableStateOf<com.hzyazilim.betalink.core.data.DeveloperAnalytics?>(null) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var selectedCampaign by remember { mutableStateOf<Campaign?>(null) }
    var selectedReviewCampaign by remember { mutableStateOf<Campaign?>(null) }
    var selectedReportCampaign by remember { mutableStateOf<Campaign?>(null) }
    var reliabilityTesterId by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var applicants by remember { mutableStateOf<List<com.hzyazilim.betalink.core.data.CampaignMember>>(emptyList()) }

    LaunchedEffect(refresh) {
        loading = true
        val result = withContext(Dispatchers.IO) { repository.myDeveloperCampaigns() }
        campaigns = result.first
        val metrics = withContext(Dispatchers.IO) { repository.developerAnalytics() }
        analytics = metrics.first
        message = result.second ?: metrics.second
        loading = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text("GELİŞTİRİCİ PANELİ", color = MaterialTheme.colorScheme.secondary, fontSize = 10.sp)
            Text("Kampanyaların", style = MaterialTheme.typography.headlineSmall)
            WalletStatusCard()
            analytics?.let { stats ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("GELİŞTİRİCİ ANALİZLERİ", color = MaterialTheme.colorScheme.secondary, fontSize = 10.sp)
                        val recordedTests = stats.activeTesterSlots + stats.completedTests + stats.droppedTesterSlots
                        val completionRate = if (recordedTests == 0) 0 else (stats.completedTests * 100 / recordedTests).coerceIn(0, 100)
                        Text("Test tamamlama oranı: $completionRate%", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { completionRate / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Kampanya: ${stats.campaigns}")
                            Text("Açık: ${stats.openCampaigns}")
                            Text("Tamamlanan: ${stats.completedCampaigns}")
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Aktif tester katılımı: ${stats.activeTesterSlots}")
                            Text("Tamamlanan test: ${stats.completedTests}")
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Ayrılan: ${stats.droppedTesterSlots}")
                            Text("Geri bildirim: ${stats.feedbackCount}")
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Hata: ${stats.bugReports}")
                            Text("Ortalama puan: ${stats.averageRating?.toString() ?: "—"}")
                        }
                        Text("Sayılar yalnızca kendi kampanyalarının kayıtlarından hesaplanır.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                    }
                }
            }
            TextButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) {
                Text("Analizleri ve kampanyaları yenile")
            }
            Button(onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth()) {
                Text("＋ Test oluştur · 50 BP")
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
            if (loading) {
                CircularProgressIndicator(Modifier.padding(20.dp))
            } else if (campaigns.isEmpty()) {
                if (message == null) {
                    Text(
                        "Henüz kampanya oluşturmadın.",
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    TextButton(onClick = { refresh++ }) { Text("Kampanyalar yüklenemedi · Tekrar dene") }
                }
            }
        }
        items(campaigns, key = { it.id }) { campaign ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(15.dp)) {
                    Text(campaign.appName, style = MaterialTheme.typography.titleMedium)
                    Text("Durum: ${campaign.status} · Hedef: ${campaign.targetTesters} tester", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    Button(onClick = {
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { repository.applicants(campaign.id) }
                            applicants = result.first
                            message = result.second
                            selectedCampaign = campaign
                        }
                    }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Başvuruları yönet") }
                    TextButton(onClick = { selectedReviewCampaign = campaign }, modifier = Modifier.fillMaxWidth()) { Text("Görev ve geri bildirimleri yönet") }
                    TextButton(onClick = {
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { repository.processCampaignAttendance(campaign.id) }
                            message = result.second ?: result.first ?: "Devamsızlık kontrolü tamamlandı."
                            selectedReportCampaign = campaign
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Devamsızlık kontrolü ve test raporu") }
                }
            }
        }
    }

    if (showCreate) {
        CreateCampaignDialog(
            onDismiss = { showCreate = false },
            onCreate = { name, url, description, category, target, minAndroid ->
                withContext(Dispatchers.IO) {
                    repository.createCampaign(name, url, description, category, target, minAndroid)
                }
            },
            onCreated = {
                message = "Kampanya oluşturuldu."
                refresh++
            }
        )
    }

    selectedReviewCampaign?.let { campaign ->
        DeveloperReviewDialog(campaign, repository, onDismiss = { selectedReviewCampaign = null }, onMessage = { message = it })
    }
    selectedReportCampaign?.let { campaign ->
        DeveloperCampaignReportDialog(campaign, repository, onDismiss = { selectedReportCampaign = null }, onMessage = { message = it })
    }
    reliabilityTesterId?.let { testerId ->
        val campaignId = selectedCampaign?.id
        if (campaignId != null) DeveloperTesterReliabilityDialog(campaignId,testerId,repository,onDismiss = { reliabilityTesterId = null })
    }

    selectedCampaign?.let { campaign ->
        AlertDialog(
            onDismissRequest = { selectedCampaign = null },
            title = { Text("${campaign.appName} · Başvurular") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (applicants.isEmpty()) item { Text("Henüz başvuru yok.") }
                    items(applicants, key = { it.id }) { applicant ->
                        Column {
                            Text(applicant.displayName.ifBlank { "Betalink kullanıcısı" }, style = MaterialTheme.typography.titleSmall)
                            Text("Hesap Gmail\u0027i: " + applicant.accountEmail.ifBlank { "Kullanıcı paylaşmamış" }, color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
                            Text("İletişim e-postası: " + applicant.email.ifBlank { "Paylaşılmamış" }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                            Text("Durum: " + when(applicant.status) { "applied" -> "Başvurdu · İnceleniyor"; "accepted" -> "Kabul edildi"; "waitlisted", "backup" -> "Yedek tester"; "opted_in" -> "Play testine katıldı"; "active" -> "Test devam ediyor"; "completed" -> "Testi tamamladı"; "dropped" -> "Testi yarıda bıraktı"; "rejected" -> "Başvuru reddedildi"; else -> "Durum: ${applicant.status}" }, color = when(applicant.status) { "completed" -> MaterialTheme.colorScheme.secondary; "dropped", "rejected" -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.onSurfaceVariant }, fontSize = 11.sp)
                            TextButton(onClick = { reliabilityTesterId = applicant.testerId }) { Text("Güvenilirlik profilini görüntüle") }
                            if (applicant.status == "applied" || applicant.status == "waitlisted") {
                                Row {
                                    TextButton(onClick = {
                                        scope.launch {
                                            val error = withContext(Dispatchers.IO) { repository.reviewApplicant(applicant.id, "accepted") }
                                            message = error ?: "Başvuru kabul edildi."
                                            if (error == null) {
                                                applicants = withContext(Dispatchers.IO) { repository.applicants(campaign.id) }.first
                                                refresh++
                                            }
                                        }
                                    }) { Text("Kabul et") }
                                    TextButton(onClick = {
                                        scope.launch {
                                            val error = withContext(Dispatchers.IO) { repository.reviewApplicant(applicant.id, "waitlisted") }
                                            message = error ?: "Yedek listeye alındı."
                                            if (error == null) applicants = withContext(Dispatchers.IO) { repository.applicants(campaign.id) }.first
                                        }
                                    }) { Text("Yedek") }
                                    TextButton(onClick = {
                                        scope.launch {
                                            val error = withContext(Dispatchers.IO) { repository.reviewApplicant(applicant.id, "rejected") }
                                            message = error ?: "Başvuru reddedildi."
                                            if (error == null) applicants = withContext(Dispatchers.IO) { repository.applicants(campaign.id) }.first
                                        }
                                    }) { Text("Reddet") }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedCampaign = null }) { Text("Kapat") } }
        )
    }
}


private fun csvCell(value: String): String = "\"${value.replace("\"", "\"\"")}\""

private fun campaignReportCsv(
    campaign: Campaign,
    report: com.hzyazilim.betalink.core.data.CampaignReport,
    feedback: com.hzyazilim.betalink.core.data.FeedbackSummary?,
    bugs: List<com.hzyazilim.betalink.core.data.BugReport>
): String {
    val rows = mutableListOf<String>()
    rows += listOf("Kayıt türü", "Kampanya", "Aktif tester", "Kabul edilen", "Yedek tester", "Ayrılan tester", "Günlük bildirim", "Geri bildirim", "Ortalama puan", "Hata", "Öneri").joinToString(",") { csvCell(it) }
    rows += listOf("Özet", campaign.appName, report.activeTesters.toString(), report.acceptedTesters.toString(), report.backupTesters.toString(), report.droppedTesters.toString(), report.totalCheckins.toString(), report.feedbackCount.toString(), report.averageRating?.toString() ?: "", report.bugReports.toString(), report.suggestions.toString()).joinToString(",") { csvCell(it) }
    rows += listOf("Kayıt türü", "Kampanya", "Önem", "Durum", "Açıklama", "Tekrar adımları", "Cihaz", "Android", "Betalink sürümü", "Tarih").joinToString(",") { csvCell(it) }
    bugs.forEach { bug ->
        rows += listOf("Hata", campaign.appName, bug.severity, bug.status, bug.description, bug.reproductionSteps, bug.deviceModel, bug.androidVersion, bug.appVersion, bug.createdAt).joinToString(",") { csvCell(it) }
    }
    if (feedback != null) rows += listOf("Geri bildirim özeti", feedback.feedbackCount.toString(), feedback.averageRating?.toString() ?: "", feedback.bugs.toString(), feedback.experiences.toString(), feedback.suggestions.toString(), feedback.resolved.toString()).joinToString(",") { csvCell(it) }
    return "\uFEFF" + rows.joinToString("\r\n")
}
