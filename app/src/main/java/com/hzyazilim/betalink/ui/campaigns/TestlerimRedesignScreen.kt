package com.hzyazilim.betalink.ui.campaigns

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hzyazilim.betalink.core.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TestlerimRedesignScreen() {
    val context = LocalContext.current
    val repo = remember { CampaignRepository(context) }
    val scope = rememberCoroutineScope()
    var campaigns by remember { mutableStateOf<List<Campaign>>(emptyList()) }
    var analytics by remember { mutableStateOf<DeveloperAnalytics?>(null) }
    var applicants by remember { mutableStateOf<List<CampaignMember>>(emptyList()) }
    var tasks by remember { mutableStateOf<List<CampaignTask>>(emptyList()) }
    var submissions by remember { mutableStateOf<List<TaskSubmission>>(emptyList()) }
    var feedback by remember { mutableStateOf<List<FeedbackItem>>(emptyList()) }
    var report by remember { mutableStateOf<CampaignReport?>(null) }
    var attendanceSummary by remember { mutableStateOf<CampaignAttendanceSummary?>(null) }
    var campaign by remember { mutableStateOf<Campaign?>(null) }
    var section by remember { mutableStateOf<String?>(null) }
    var tester by remember { mutableStateOf<CampaignMember?>(null) }
    var reliability by remember { mutableStateOf<TesterReliability?>(null) }
    var loading by remember { mutableStateOf(true) }
    var detailLoading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var showCreate by remember { mutableStateOf(false) }
    var attendanceBusy by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        loading = true
        val list = withContext(Dispatchers.IO) { repo.myDeveloperCampaigns() }
        val stats = withContext(Dispatchers.IO) { repo.developerAnalytics() }
        campaigns = list.first
        analytics = stats.first
        message = list.second ?: stats.second
        loading = false
    }
    LaunchedEffect(campaign?.id) {
        val c = campaign ?: return@LaunchedEffect
        detailLoading = true
        val a = withContext(Dispatchers.IO) { repo.applicants(c.id) }
        val t = withContext(Dispatchers.IO) { repo.tasksForCampaign(c.id) }
        val s = withContext(Dispatchers.IO) { repo.taskSubmissions(c.id) }
        val f = withContext(Dispatchers.IO) { repo.feedbackForCampaign(c.id) }
        val r = withContext(Dispatchers.IO) { repo.campaignReport(c.id) }
        val attendance = withContext(Dispatchers.IO) { repo.campaignAttendanceSummary(c.id) }
        applicants = a.first; tasks = t.first; submissions = s.first; feedback = f.first; report = r.first
        attendanceSummary = attendance.first
        message = a.second ?: t.second ?: s.second ?: f.second ?: r.second ?: attendance.second
        detailLoading = false
    }
    LaunchedEffect(tester?.testerId, campaign?.id) {
        val person = tester ?: return@LaunchedEffect
        val c = campaign ?: return@LaunchedEffect
        reliability = withContext(Dispatchers.IO) { repo.testerReliabilityForCampaign(c.id, person.testerId) }.first
    }
    BackHandler(campaign != null) {
        if (tester != null) tester = null else if (section != null) section = null else campaign = null
    }

    if (campaign == null) {
        LazyColumn(
            Modifier.fillMaxSize().background(Color(0xFF0B0B14)).padding(horizontal = 18.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF23263A))) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("GELİŞTİRİCİ ANALİZLERİ", color = MaterialTheme.colorScheme.secondary, fontSize = 10.sp)
                        val a = analytics
                        if (a == null) Text(if (loading) "Analizler yükleniyor…" else "Henüz analiz verisi yok.")
                        else {
                            val total = a.activeTesterSlots + a.completedTests + a.droppedTesterSlots
                            val rate = if (total == 0) 0 else (a.completedTests * 100 / total).coerceIn(0, 100)
                            Text("Test tamamlama oranı: " + rate + "%", style = MaterialTheme.typography.titleMedium)
                            LinearProgressIndicator(progress = { rate / 100f }, modifier = Modifier.fillMaxWidth())
                            TestMetricGrid(listOf(
                                "Kampanya" to a.campaigns.toString(), "Açık" to a.openCampaigns.toString(),
                                "Tamamlanan" to a.completedCampaigns.toString(), "Aktif tester katılımı" to a.activeTesterSlots.toString(),
                                "Tamamlanan test" to a.completedTests.toString(), "Ayrılan" to a.droppedTesterSlots.toString(),
                                "Geri bildirim" to a.feedbackCount.toString(), "Hata" to a.bugReports.toString(),
                                "Ortalama puan" to (a.averageRating?.toString() ?: "—")
                            ))
                            Text("Sayılar yalnızca kendi kampanyalarının kayıtlarından hesaplanır.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                        }
                    }
                }
                TextButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) { Text("Analizleri ve kampanyaları yenile") }
                Button(onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
                    Text("+ Test oluştur · 50 BP")
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
            }
            if (loading) item { CircularProgressIndicator(Modifier.padding(18.dp)) }
            else if (campaigns.isEmpty()) item { TestEmptyCard("Henüz testin yok", "İlk testini oluşturduğunda burada görünecek.") }
            else items(campaigns, key = { it.id }) { item ->
                var active by remember(item.id) { mutableIntStateOf(0) }
                var pendingApplications by remember(item.id) { mutableIntStateOf(0) }
                LaunchedEffect(item.id, refresh) {
                    val members = withContext(Dispatchers.IO) { repo.applicants(item.id) }.first
                    active = members.count { it.status in listOf("accepted", "opted_in", "active", "completed") }
                    pendingApplications = members.count { it.status in listOf("applied", "waitlisted") }
                }
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D2E))) {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(testDisplayCampaignName(item.appName), style = MaterialTheme.typography.titleLarge)
                                Text("Durum: " + item.status + " · Hedef: " + item.targetTesters + " tester", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                                Text(active.toString() + "/" + item.targetTesters, color = MaterialTheme.colorScheme.secondary)
                                Text("$pendingApplications başvuru", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                            }
                        }
                        LinearProgressIndicator(progress = { (active.toFloat() / item.targetTesters.coerceAtLeast(1)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        Button(onClick = { campaign = item; section = null; tester = null }, modifier = Modifier.fillMaxWidth()) { Text("Detaylar  ⌄") }
                    }
                }
            }
        }
    } else {
        val c = campaign!!
        when {
            tester != null -> TesterDrilldown(repo, c, tester!!, reliability,
                submissions.filter { it.testerId == tester!!.testerId },
                feedback.filter { it.testerId == tester!!.testerId }, { tester = null })
            section != null -> CampaignSectionDrilldown(
                c, section!!, applicants, tasks, submissions, feedback, report, attendanceSummary, attendanceBusy,
                { section = null }, { tester = it },
                { member, status ->
                    scope.launch {
                        val error = withContext(Dispatchers.IO) { repo.reviewApplicant(member.id, status) }
                        message = error ?: "Başvuru güncellendi."
                        if (error == null) applicants = withContext(Dispatchers.IO) { repo.applicants(c.id) }.first
                    }
                },
                { item, reply, resolved ->
                    scope.launch {
                        val error = withContext(Dispatchers.IO) { repo.replyToFeedback(item.id, reply, resolved) }
                        message = error ?: "Geri bildirime yanıt gönderildi."
                        if (error == null) feedback = withContext(Dispatchers.IO) { repo.feedbackForCampaign(c.id) }.first
                    }
                },
                {
                    scope.launch {
                        attendanceBusy = true
                        val result = withContext(Dispatchers.IO) { repo.processCampaignAttendance(c.id) }
                        message = result.second ?: result.first
                        applicants = withContext(Dispatchers.IO) { repo.applicants(c.id) }.first
                        report = withContext(Dispatchers.IO) { repo.campaignReport(c.id) }.first
                        attendanceSummary = withContext(Dispatchers.IO) { repo.campaignAttendanceSummary(c.id) }.first
                        attendanceBusy = false
                    }
                }
            )
            else -> CampaignOverviewDrilldown(c, applicants, tasks, feedback, report, detailLoading,
                { campaign = null }, { section = it })
        }
    }

    if (showCreate) {
        CreateCampaignMiniDialog(
            onDismiss = { showCreate = false },
            onCreate = { name, url, desc, category, target, android ->
                withContext(Dispatchers.IO) { repo.createCampaign(name, url, desc, category, target, android) }
            },
            onDone = { message = "Test oluşturuldu."; refresh++ }
        )
    }
}

private fun testDisplayCampaignName(name: String): String = name

@Composable
private fun TestMetricGrid(values: List<Pair<String, String>>) {
    values.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (label, value) ->
                Card(Modifier.weight(1f), shape = RoundedCornerShape(13.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(9.dp)) {
                        Text(value, style = MaterialTheme.typography.titleMedium)
                        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun TestEmptyCard(title: String, detail: String) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }
    }
}

@Composable
private fun CampaignOverviewDrilldown(
    campaign: Campaign, applicants: List<CampaignMember>, tasks: List<CampaignTask>,
    feedback: List<FeedbackItem>, report: CampaignReport?, loading: Boolean,
    onBack: () -> Unit, onSection: (String) -> Unit
) {
    val active = applicants.count { it.status in listOf("accepted", "opted_in", "active", "completed") }
    val absent = applicants.count { it.status == "dropped" }
    val tiles = listOf(
        Triple("Başvuruları Yönet", applicants.count { it.status in listOf("applied", "waitlisted") }, "Bekleyen başvuruları yönet."),
        Triple("Görevler", tasks.size, "Test görevleri ve teslimler."),
        Triple("Geri Bildirimler", feedback.size, "Yorumları ve puanları incele."),
        Triple("Devamsızlık Kontrolü", absent, "Devamsız tester kayıtları."),
        Triple("Test Raporu", report?.totalCheckins ?: 0, "Kampanya performans özeti."),
        Triple("Kullanıcılar / Testerler", active, "Kabul edilen ve aktif testerlar.")
    )
    Column(Modifier.fillMaxSize().background(Color(0xFF0B0B14)).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = onBack) { Text("‹ Geri") }
        Text(testDisplayCampaignName(campaign.appName) + "  ›  Genel bakış", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
        Text(testDisplayCampaignName(campaign.appName), style = MaterialTheme.typography.headlineSmall)
        if (loading) CircularProgressIndicator()
        tiles.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                row.forEach { tile ->
                    Card(Modifier.weight(1f).clickable { onSection(tile.first) }, shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(when(tile.first) {
                                "Başvuruları Yönet" -> "◉"; "Görevler" -> "✓"; "Geri Bildirimler" -> "✦"
                                "Devamsızlık Kontrolü" -> "◷"; "Test Raporu" -> "▤"; else -> "♙"
                            }, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.titleLarge)
                            Text(tile.first, style = MaterialTheme.typography.titleSmall)
                            Text(tile.second.toString(), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                            Text(tile.third, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Aç  ›", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CampaignSectionDrilldown(
    campaign: Campaign, section: String, applicants: List<CampaignMember>, tasks: List<CampaignTask>,
    submissions: List<TaskSubmission>, feedback: List<FeedbackItem>, report: CampaignReport?, attendanceSummary: CampaignAttendanceSummary?,
    attendanceBusy: Boolean, onBack: () -> Unit, onOpenTester: (CampaignMember) -> Unit,
    onApplicantAction: (CampaignMember, String) -> Unit,
    onFeedbackReply: (FeedbackItem, String, Boolean) -> Unit, onAttendance: () -> Unit
) {
    val title = if (section == "Başvuruları Yönet") "Başvurular" else if (section == "Kullanıcılar / Testerler") "Testerler" else section
    val people = when(section) {
        "Başvuruları Yönet" -> applicants.filter { it.status in listOf("applied", "waitlisted") }
        "Devamsızlık Kontrolü" -> applicants.filter { it.status == "dropped" }
        else -> applicants.filter { it.status in listOf("accepted", "opted_in", "active", "completed") }
    }
    var replyTarget by remember { mutableStateOf<FeedbackItem?>(null) }
    var replyText by remember { mutableStateOf("") }
    var resolveReply by remember { mutableStateOf(true) }
    Column(Modifier.fillMaxSize().background(Color(0xFF0B0B14)).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        TextButton(onClick = onBack) { Text("‹ Geri") }
        Text(testDisplayCampaignName(campaign.appName) + "  ›  " + title, color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
        Text(title, style = MaterialTheme.typography.headlineSmall)
        when(section) {
            "Başvuruları Yönet", "Kullanıcılar / Testerler", "Devamsızlık Kontrolü" -> {
                if(section == "Devamsızlık Kontrolü") {
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D2E))) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("GÜNLÜK TEST BİLDİRİMİ", color = MaterialTheme.colorScheme.secondary, fontSize = 10.sp)
                            Text("Kontrol günü: " + (attendanceSummary?.processedDate ?: "—"), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("BASAN  ${attendanceSummary?.checkedInCount ?: 0}", color = Color(0xFF55D6A4), style = MaterialTheme.typography.titleSmall)
                                Text("BASMAYAN  ${attendanceSummary?.missingCount ?: 0}", color = Color(0xFFFF8B83), style = MaterialTheme.typography.titleSmall)
                            }
                            LinearProgressIndicator(progress = { if ((attendanceSummary?.eligibleCount ?: 0) == 0) 0f else attendanceSummary!!.checkedInCount.toFloat() / attendanceSummary.eligibleCount }, modifier = Modifier.fillMaxWidth())
                            Text("Aktif tester: ${attendanceSummary?.eligibleCount ?: 0}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Button(onClick = onAttendance, enabled = !attendanceBusy, modifier = Modifier.fillMaxWidth()) {
                        Text(if(attendanceBusy) "Kontrol ediliyor…" else "Devamsızlık kontrolünü çalıştır")
                    }
                }
                if(people.isEmpty()) TestEmptyCard("Kayıt bulunamadı", "Bu bölümde gösterilecek gerçek kayıt bulunmuyor.")
                people.forEach { person ->
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(17.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                                    Text(person.displayName.trim().take(1).ifBlank { "?" }.uppercase(), Modifier.padding(horizontal = 13.dp, vertical = 9.dp))
                                }
                                Column(Modifier.weight(1f).padding(start = 9.dp)) {
                                    Text(person.displayName.ifBlank { "—" }, style = MaterialTheme.typography.titleSmall)
                                    Text("Durum: " + person.status, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                }
                            }
                            if(person.joinedAt.isNotBlank()) Text("Katılım kaydı: " + person.joinedAt.substringBefore("T"), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Cihaz: " + person.deviceModel.ifBlank { "Bilgi paylaşılmamış" }, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if(person.accountEmail.isNotBlank()) Text(person.accountEmail, fontSize = 11.sp)
                            if(section == "Başvuruları Yönet") {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { onApplicantAction(person, "accepted") }, modifier = Modifier.weight(1f)) { Text("Onayla") }
                                    TextButton(onClick = { onApplicantAction(person, "rejected") }, modifier = Modifier.weight(1f)) { Text("Reddet") }
                                }
                            } else {
                                Button(onClick = { onOpenTester(person) }, modifier = Modifier.fillMaxWidth()) { Text("Kullanıcı profilini aç") }
                            }
                        }
                    }
                }
            }
            "Görevler" -> {
                if(tasks.isEmpty()) TestEmptyCard("Henüz görev yok", "Bu kampanyaya görev eklenmemiş.")
                tasks.forEach { task ->
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(task.title, style = MaterialTheme.typography.titleSmall)
                            Text(task.description.ifBlank { "Açıklama eklenmemiş." }, fontSize = 12.sp)
                            val taskRows = submissions.filter { it.taskTitle == task.title }
                            val activeCount = applicants.count { it.status in listOf("accepted", "opted_in", "active", "completed") }
                            val approved = taskRows.count { it.status == "approved" }
                            val pending = taskRows.count { it.status == "submitted" }
                            val changes = taskRows.count { it.status == "needs_changes" }
                            Text("${taskRows.map { it.testerId }.distinct().size}/$activeCount tester teslim yaptı", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Onaylı: $approved", color = Color(0xFF55D6A4), fontSize = 10.sp)
                                Text("İncelemede: $pending", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp)
                                Text("Düzeltme: $changes", color = Color(0xFFFFB86B), fontSize = 10.sp)
                            }
                            LinearProgressIndicator(progress = { if (activeCount == 0) 0f else (approved.toFloat() / activeCount).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
            "Geri Bildirimler" -> {
                if(feedback.isEmpty()) TestEmptyCard("Henüz geri bildirim yok", "Bu kampanya için henüz geri bildirim gönderilmemiş.")
                feedback.forEach { item ->
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text((item.rating?.toString() ?: "—") + "/5 · " + item.status, color = MaterialTheme.colorScheme.secondary)
                            Text(item.body)
                            if (!item.reply.isNullOrBlank()) {
                                Text("Geliştirici yanıtı", color = MaterialTheme.colorScheme.secondary, fontSize = 10.sp)
                                Text(item.reply, fontSize = 12.sp)
                            }
                            OutlinedButton(onClick = { replyTarget = item; replyText = item.reply.orEmpty(); resolveReply = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (item.reply.isNullOrBlank()) "＋ Yanıtla" else "Yanıtı düzenle")
                            }
                        }
                    }
                }
            }
            "Test Raporu" -> {
                if(report == null) TestEmptyCard("Rapor bulunamadı", "Raporlanabilir kayıt oluştuğunda burada görünecek.")
                else TestMetricGrid(listOf(
                    "Aktif tester" to report.activeTesters.toString(), "Kabul edilen" to report.acceptedTesters.toString(),
                    "Yedek" to report.backupTesters.toString(), "Ayrılan" to report.droppedTesters.toString(),
                    "Günlük bildirim" to report.totalCheckins.toString(), "Geri bildirim" to report.feedbackCount.toString(),
                    "Hata" to report.bugReports.toString(), "Öneri" to report.suggestions.toString(),
                    "Ortalama puan" to (report.averageRating?.toString() ?: "—")
                ))
            }
        }
    }
    replyTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { replyTarget = null },
            title = { Text("Geri bildirime yanıt ver") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.body, fontSize = 12.sp)
                    OutlinedTextField(replyText, { replyText = it.take(2000) }, label = { Text("Yanıtın") }, minLines = 3)
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked = resolveReply, onCheckedChange = { resolveReply = it })
                        Text("Yanıtlayınca çözüldü olarak işaretle", fontSize = 11.sp)
                    }
                }
            },
            confirmButton = { Button(enabled = replyText.trim().isNotEmpty(), onClick = { onFeedbackReply(item, replyText.trim(), resolveReply); replyTarget = null }) { Text("Yanıtı gönder") } },
            dismissButton = { TextButton(onClick = { replyTarget = null }) { Text("Vazgeç") } }
        )
    }
}

@Composable
private fun TesterDrilldown(
    repo: CampaignRepository, campaign: Campaign, tester: CampaignMember, reliability: TesterReliability?,
    submissions: List<TaskSubmission>, feedback: List<FeedbackItem>, onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var notes by remember(tester.testerId) { mutableStateOf<List<String>>(emptyList()) }
    var noteText by remember { mutableStateOf("") }
    var showNoteDialog by remember { mutableStateOf(false) }
    var noteBusy by remember { mutableStateOf(false) }
    var noteError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(campaign.id, tester.testerId) {
        notes = withContext(Dispatchers.IO) { repo.campaignTesterNotes(campaign.id, tester.testerId) }.first
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = onBack) { Text("‹ Geri") }
        Text(testDisplayCampaignName(campaign.appName) + "  ›  Tester  ›  Profil", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
        Text(tester.displayName.ifBlank { "Tester profili" }, style = MaterialTheme.typography.headlineSmall)
        TestInfoCard("PROFİL", listOf(tester.displayName.ifBlank { "—" }, "Durum: " + tester.status,
            "Katılım kaydı: " + tester.joinedAt.substringBefore("T").ifBlank { "Tarih yok" },
            "Cihaz: " + tester.deviceModel.ifBlank { "Bilgi paylaşılmamış" },
            tester.accountEmail.ifBlank { "Hesap e-postası paylaşılmamış" }))
        TestInfoCard("GÖREV DURUMU", listOf(
            "Görev teslimi: " + submissions.size,
            "Onaylanan: " + submissions.count { it.status == "approved" },
            "İncelemede: " + submissions.count { it.status == "submitted" },
            "Düzeltme bekleyen: " + submissions.count { it.status == "needs_changes" }
        ))
        TestInfoCard("GERİ BİLDİRİMLER", if(feedback.isEmpty()) listOf("Henüz geri bildirim yok.") else feedback.map {
            (it.rating?.toString() ?: "—") + "/5 · " + it.body
        })
        TestInfoCard("GÜVENİLİRLİK", reliability?.let { listOf(
            "Tamamlanan test: " + it.testsCompleted, "Katıldığı test: " + it.testsJoined,
            "Ayrıldığı test: " + it.testsDropped, "Günlük bildirim: " + it.dailyCheckins,
            "Devamsız gün: " + it.missedDays, "Katılım oranı: " + it.attendancePercent + "%",
            "İtibar puanı: " + it.reputationPoints
        ) } ?: listOf("Güvenilirlik verisi bulunamadı."))
        TestInfoCard("GELİŞTİRİCİ NOTLARI", if (notes.isEmpty()) listOf("Bu tester için henüz not eklenmemiş.") else notes)
        Button(onClick = { showNoteDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("＋ Not ekle") }
    }
    if (showNoteDialog) {
        AlertDialog(
            onDismissRequest = { if (!noteBusy) showNoteDialog = false },
            title = { Text("Tester notu ekle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it.take(1000) },
                        label = { Text("Yalnızca kampanya sahibinin görebileceği not") },
                        minLines = 3
                    )
                    noteError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
                }
            },
            confirmButton = {
                Button(enabled = !noteBusy && noteText.trim().isNotEmpty(), onClick = {
                    scope.launch {
                        noteBusy = true
                        noteError = withContext(Dispatchers.IO) { repo.addCampaignTesterNote(campaign.id, tester.testerId, noteText) }
                        if (noteError == null) {
                            notes = withContext(Dispatchers.IO) { repo.campaignTesterNotes(campaign.id, tester.testerId) }.first
                            noteText = ""
                            showNoteDialog = false
                        }
                        noteBusy = false
                    }
                }) { Text(if (noteBusy) "Kaydediliyor…" else "Kaydet") }
            },
            dismissButton = { TextButton(enabled = !noteBusy, onClick = { showNoteDialog = false }) { Text("Vazgeç") } }
        )
    }
}

@Composable
private fun TestInfoCard(title: String, lines: List<String>) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = MaterialTheme.colorScheme.secondary, fontSize = 10.sp)
            lines.forEach { Text(it, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun CreateCampaignMiniDialog(
    onDismiss: () -> Unit,
    onCreate: suspend (String, String, String, String, Int, Int?) -> String?,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("other") }
    var target by remember { mutableStateOf("12") }
    var android by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if(!busy) onDismiss() },
        title = { Text("Test oluştur") },
        text = {
            Column(Modifier.heightIn(max = 390.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Uygulama adı") }, singleLine = true)
                OutlinedTextField(url, { url = it }, label = { Text("Google Play test bağlantısı") }, singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("Açıklama") }, minLines = 2)
                OutlinedTextField(category, { category = it }, label = { Text("Kategori") }, singleLine = true)
                OutlinedTextField(target, { target = it }, label = { Text("Tester hedefi (en az 12)") }, singleLine = true)
                OutlinedTextField(android, { android = it }, label = { Text("Minimum Android (isteğe bağlı)") }, singleLine = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                val count = target.toIntOrNull()
                val min = android.takeIf { it.isNotBlank() }?.toIntOrNull()
                when {
                    name.trim().length < 2 -> error = "Uygulama adını gir."
                    !url.trim().startsWith("https://") -> error = "Google Play bağlantısı https:// ile başlamalı."
                    count == null || count < 12 -> error = "Tester hedefi en az 12 olmalı."
                    android.isNotBlank() && (min == null || min < 1) -> error = "Android sürümünü sayı olarak gir."
                    else -> scope.launch {
                        busy = true
                        error = runCatching { onCreate(name.trim(), url.trim(), description.trim(), category, count, min) }
                            .getOrElse { it.message ?: "Kampanya oluşturulamadı." }
                        if(error == null) { onDone(); onDismiss() }
                        busy = false
                    }
                }
            }) { Text(if(busy) "Oluşturuluyor…" else "Yayınla") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Vazgeç") } }
    )
}
