package com.hzyazilim.betalink.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.hzyazilim.betalink.core.admin.AdminApiRepository
import com.hzyazilim.betalink.core.admin.AdminDashboard
import com.hzyazilim.betalink.core.admin.AdminGroup
import com.hzyazilim.betalink.core.admin.AdminCampaign
import com.hzyazilim.betalink.core.admin.AdminReport
import com.hzyazilim.betalink.core.admin.AdminSupportTicket
import com.hzyazilim.betalink.core.admin.AdminUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AdminScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { AdminApiRepository(context) }
    val scope = rememberCoroutineScope()
    var dashboard by remember { mutableStateOf<AdminDashboard?>(null) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var pointActionBusy by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var showAnnouncement by remember { mutableStateOf(false) }
    var bpAmount by remember { mutableStateOf("25") }
    var pointType by remember { mutableStateOf("bp") }
    var userSearch by remember { mutableStateOf("") }
    var selectedDeleteUser by remember { mutableStateOf<AdminUser?>(null) }
    var selectedDeleteGroup by remember { mutableStateOf<AdminGroup?>(null) }
    var selectedDeleteCampaign by remember { mutableStateOf<AdminCampaign?>(null) }
    var selectedDeleteSupport by remember { mutableStateOf<AdminSupportTicket?>(null) }
    var showDeleteAllUsers by remember { mutableStateOf(false) }
    var deleteAllPhrase by remember { mutableStateOf("") }
    var bulkDeleting by remember { mutableStateOf(false) }
    var bpReason by remember { mutableStateOf("Yönetici puan düzenlemesi") }
    var newGroupName by remember { mutableStateOf("") }
    var newGroupDescription by remember { mutableStateOf("") }
    var whatsappGroupUrl by remember { mutableStateOf("") }
    var communitySaving by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        loading = true
        val result = withContext(Dispatchers.IO) { repository.dashboard() }
        dashboard = result.first
        whatsappGroupUrl = result.first?.whatsappGroupUrl.orEmpty()
        message = result.second
        loading = false
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 18.dp, bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("BETALINK", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
                Text("Yönetici paneli", style = MaterialTheme.typography.headlineSmall)
            }
            Row {
                TextButton(enabled = !loading, onClick = { refresh++ }) { Text("Yenile") }
                TextButton(onClick = onClose) { Text("Kapat") }
            }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
        if (loading) CircularProgressIndicator(Modifier.padding(20.dp))
        dashboard?.let { data ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard("Kullanıcı", data.users.toString(), Modifier.weight(1f))
                StatCard("Kampanya", data.campaigns.toString(), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                StatCard("Şikâyet", data.reports.toString(), Modifier.weight(1f))
                StatCard("Grup", data.groups.toString(), Modifier.weight(1f))
            }
            Button(onClick = { showAnnouncement = true }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text("Tüm kullanıcılara duyuru gönder")
            }

            Text("Ana sayfa · WhatsApp topluluk bağlantısı", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
            Text("Bağlantıyı değiştir veya alanı boş bırakarak ana sayfadan kaldır. Kaydettiğinde kullanıcıların ana sayfasına yansır.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            OutlinedTextField(
                value = whatsappGroupUrl,
                onValueChange = { whatsappGroupUrl = it.take(500) },
                label = { Text("WhatsApp grup davet bağlantısı") },
                placeholder = { Text("https://chat.whatsapp.com/...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    enabled = !communitySaving,
                    onClick = {
                        scope.launch {
                            communitySaving = true
                            val error = withContext(Dispatchers.IO) { repository.saveWhatsAppGroupUrl(whatsappGroupUrl) }
                            message = error ?: if (whatsappGroupUrl.isBlank()) "WhatsApp bağlantısı ana sayfadan kaldırıldı." else "WhatsApp bağlantısı güncellendi."
                            if (error == null) refresh++
                            communitySaving = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(if (communitySaving) "Kaydediliyor…" else "Bağlantıyı kaydet") }
                TextButton(
                    enabled = !communitySaving && whatsappGroupUrl.isNotBlank(),
                    onClick = {
                        whatsappGroupUrl = ""
                        scope.launch {
                            communitySaving = true
                            val error = withContext(Dispatchers.IO) { repository.saveWhatsAppGroupUrl("") }
                            message = error ?: "WhatsApp bağlantısı ana sayfadan kaldırıldı."
                            if (error == null) refresh++
                            communitySaving = false
                        }
                    }
                ) { Text("Kaldır") }
            }

            OutlinedTextField(
                value = userSearch,
                onValueChange = { userSearch = it.take(120) },
                label = { Text("Kullanıcı ara (ad veya Gmail)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp)
            )
            Text("Puan yönetimi", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { pointType = "bp" }) { Text(if (pointType == "bp") "✓ BetaPuan (BP)" else "BetaPuan (BP)") }
                TextButton(onClick = { pointType = "reputation" }) { Text(if (pointType == "reputation") "✓ İtibar puanı" else "İtibar puanı") }
            }
            OutlinedTextField(bpAmount, { bpAmount = it.filter { ch -> ch == '-' || ch.isDigit() }.take(7) }, label = { Text("Puan miktarı (+/-)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(bpReason, { bpReason = it.take(240) }, label = { Text("İşlem açıklaması") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val amount = bpAmount.toIntOrNull()
                if (amount == null || amount == 0 || bpReason.trim().length < 3) message = "Puan miktarı ve açıklamayı kontrol et."
                else scope.launch {
                    if (pointActionBusy) return@launch
                    pointActionBusy = true
                    try {
                        val error = withContext(Dispatchers.IO) { if (pointType == "bp") repository.adjustBp(data.usersList.map { it.id }, amount, bpReason) else repository.adjustReputation(data.usersList.map { it.id }, amount, bpReason) }
                        message = error ?: data.usersList.size.toString() + if (pointType == "bp") " kullanıcının BetaPuan bakiyesi güncellendi." else " kullanıcının itibar puanı güncellendi."
                        if (error == null) refresh++
                    } finally {
                        pointActionBusy = false
                    }
                }
            }, enabled = data.usersList.isNotEmpty() && !pointActionBusy, modifier = Modifier.fillMaxWidth()) { Text(if (pointActionBusy) "İşleniyor…" else "Tüm kullanıcılara uygula") }
            if (data.usersList.isEmpty()) Text("Henüz kayıtlı kullanıcı yok.")
            else data.usersList.filter { target ->
                val query = userSearch.trim().lowercase()
                query.isBlank() || target.displayName.lowercase().contains(query) || target.email.lowercase().contains(query)
            }.forEach { target ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(target.displayName.ifBlank { "Kullanıcı" }, style = MaterialTheme.typography.bodyMedium)
                        Text(target.email.ifBlank { "E-posta bilgisi alınamadı" }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                    TextButton(enabled = !pointActionBusy, onClick = {
                        val amount = bpAmount.toIntOrNull()
                        if (amount == null || amount == 0 || bpReason.trim().length < 3) message = "Puan miktarı ve açıklamayı kontrol et."
                        else scope.launch {
                            if (pointActionBusy) return@launch
                            pointActionBusy = true
                            try {
                                val error = withContext(Dispatchers.IO) { if (pointType == "bp") repository.adjustBp(listOf(target.id), amount, bpReason) else repository.adjustReputation(listOf(target.id), amount, bpReason) }
                                message = error ?: target.displayName + " için " + if (pointType == "bp") "BetaPuan güncellendi." else "itibar puanı güncellendi."
                                if (error == null) refresh++
                            } finally {
                                pointActionBusy = false
                            }
                        }
                    }) { Text(if (pointActionBusy) "İşleniyor…" else "Uygula") }
                    TextButton(onClick = { selectedDeleteUser = target }) { Text("Kullanıcıyı sil", color = MaterialTheme.colorScheme.error) }
                }
            }
            Text("Tüm kullanıcı hesapları", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
            Text("Yönetici hesabı korunur. Diğer tüm kullanıcı hesapları ve hesaplarına bağlı veriler kalıcı olarak silinir.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            Button(
                onClick = { deleteAllPhrase = ""; showDeleteAllUsers = true },
                enabled = data.usersList.any { it.email.lowercase() != "hz.yazilimm@gmail.com" } && !bulkDeleting,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (bulkDeleting) "Toplu silme sürüyor…" else "Tüm kullanıcıları kalıcı olarak sil") }

            Text("Grup yönetimi", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
            OutlinedTextField(newGroupName, { newGroupName = it.take(80) }, label = { Text("Yeni grup adı") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(newGroupDescription, { newGroupDescription = it.take(1000) }, label = { Text("Açıklama") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                scope.launch {
                    val error = withContext(Dispatchers.IO) { repository.createGroup(newGroupName, newGroupDescription) }
                    message = error ?: "Açık tester grubu oluşturuldu."
                    if (error == null) { newGroupName = ""; newGroupDescription = ""; refresh++ }
                }
            }, enabled = newGroupName.trim().length >= 2, modifier = Modifier.fillMaxWidth()) { Text("Ücretsiz açık grup oluştur") }
            data.groupsList.forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(group.name, style = MaterialTheme.typography.bodyMedium)
                        Text(group.status, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                    }
                    TextButton(onClick = { selectedDeleteGroup = group }) {
                        Text("Sil", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Text("Test kampanyaları", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
            if (data.campaignsList.isEmpty()) Text("Kayıtlı test kampanyası yok.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            data.campaignsList.forEach { item ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.bodyMedium)
                        Text("${item.status} · ${item.ownerName.ifBlank { "Geliştirici bilgisi yok" }}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                    }
                    TextButton(onClick = { selectedDeleteCampaign = item }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
                }
            }
            Text("Bekleyen şikâyetler", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
            if (data.pendingReports.isEmpty()) Text("Bekleyen şikâyet yok.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                data.pendingReports.forEach { report ->
                    ReportCard(
                        report = report,
                        onResolve = { status ->
                            scope.launch {
                                val error = withContext(Dispatchers.IO) { repository.resolveReport(report.id, status) }
                                message = error ?: "Şikâyet güncellendi."
                                if (error == null) refresh++
                            }
                        },
                        onBlock = {
                            report.targetUserId?.let { target ->
                                scope.launch {
                                    val error = withContext(Dispatchers.IO) { repository.blockUser(target) }
                                    message = error ?: "Kullanıcı platform düzeyinde engellendi."
                                }
                            }
                        }
                    )
                }
            }
            Text("Destek talepleri", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
            if (data.supportTickets.isEmpty()) Text("Açık destek talebi yok.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                data.supportTickets.forEach { ticket ->
                    SupportTicketCard(ticket, onReply = { reply ->
                        scope.launch {
                            val error = withContext(Dispatchers.IO) { repository.resolveSupportTicket(ticket.id, reply) }
                            message = error ?: "Destek talebi yanıtlandı."
                            if (error == null) refresh++
                        }
                    }, onDelete = { selectedDeleteSupport = ticket })
                }
            }
        }
        }
        }
    }

    selectedDeleteUser?.let { target ->
        AlertDialog(
            onDismissRequest = { selectedDeleteUser = null },
            title = { Text("Kullanıcı hesabı kalıcı olarak silinsin mi?") },
            text = { Text("${target.displayName.ifBlank { "Kullanıcı" }} (${target.email}) hesabı Supabase Auth üzerinden silinecek. Profil, oturumlar ve hesaba bağlı kayıtlar da silinebilir. Bu işlem geri alınamaz.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val error = withContext(Dispatchers.IO) { repository.deleteUser(target.id) }
                        message = error ?: "${target.email.ifBlank { target.displayName }} hesabı kalıcı olarak silindi."
                        selectedDeleteUser = null
                        if (error == null) refresh++
                    }
                }) { Text("Evet, kalıcı sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { selectedDeleteUser = null }) { Text("Vazgeç") } }
        )
    }

    selectedDeleteCampaign?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedDeleteCampaign = null },
            title = { Text("Test kampanyası kalıcı olarak silinsin mi?") },
            text = { Text("${item.name} kampanyası ve ilişkili tester, görev, teslim, bildirim ve rapor kayıtları veritabanındaki ilişki kurallarına göre silinebilir. Bu işlem geri alınamaz.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val error = withContext(Dispatchers.IO) { repository.deleteCampaign(item.id) }
                        message = error ?: "Test kampanyası ve ilişkili kayıtları silindi."
                        selectedDeleteCampaign = null
                        if (error == null) refresh++
                    }
                }) { Text("Evet, kampanyayı sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { selectedDeleteCampaign = null }) { Text("Vazgeç") } }
        )
    }

    if (showDeleteAllUsers) {
        AlertDialog(
            onDismissRequest = { if (!bulkDeleting) showDeleteAllUsers = false },
            title = { Text("TÜM KULLANICILAR SİLİNECEK") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Bu işlem yönetici hesabı dışındaki bütün hesapları ve onlara bağlı kişisel verileri kalıcı olarak siler. Geri alınamaz.")
                    Text("Onaylamak için aşağıya TAMAMEN SİL yaz.", color = MaterialTheme.colorScheme.error)
                    OutlinedTextField(deleteAllPhrase, { deleteAllPhrase = it.take(20) }, label = { Text("Onay metni") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = deleteAllPhrase == "TAMAMEN SİL" && !bulkDeleting, onClick = {
                    scope.launch {
                        bulkDeleting = true
                        val result = withContext(Dispatchers.IO) { repository.deleteAllUsers() }
                        message = result.second ?: "${result.first ?: 0} kullanıcı hesabı kalıcı olarak silindi. Yönetici hesabı korundu."
                        bulkDeleting = false
                        showDeleteAllUsers = false
                        if (result.second == null) refresh++
                    }
                }) { Text(if (bulkDeleting) "Siliniyor…" else "Tümünü kalıcı sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(enabled = !bulkDeleting, onClick = { showDeleteAllUsers = false }) { Text("Vazgeç") } }
        )
    }

    selectedDeleteSupport?.let { ticket ->
        AlertDialog(
            onDismissRequest = { selectedDeleteSupport = null },
            title = { Text("Destek talebi silinsin mi?") },
            text = { Text("${ticket.subject} başlıklı destek talebi kalıcı olarak silinecek. Bu işlem geri alınamaz.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val error = withContext(Dispatchers.IO) { repository.deleteSupportTicket(ticket.id) }
                        message = error ?: "Destek talebi silindi."
                        selectedDeleteSupport = null
                        if (error == null) refresh++
                    }
                }) { Text("Kalıcı sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { selectedDeleteSupport = null }) { Text("Vazgeç") } }
        )
    }

    selectedDeleteGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { selectedDeleteGroup = null },
            title = { Text("Grup kalıcı olarak silinsin mi?") },
            text = { Text("${group.name} grubu ve ilişkili üyelik/davet kayıtları silinebilir. Bu işlem geri alınamaz.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val error = withContext(Dispatchers.IO) { repository.deleteGroup(group.id) }
                        message = error ?: "Grup kalıcı olarak silindi."
                        selectedDeleteGroup = null
                        if (error == null) refresh++
                    }
                }) { Text("Evet, grubu sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { selectedDeleteGroup = null }) { Text("Vazgeç") } }
        )
    }

    if (showAnnouncement) {
        AnnouncementDialog(
            onDismiss = { showAnnouncement = false },
            onSend = { title, body ->
                scope.launch {
                    val result = withContext(Dispatchers.IO) { repository.announce(title, body) }
                    val error = result.second
                    message = error ?: "Duyuru bildirim kutusuna ${result.first ?: 0} kullanıcı için eklendi."
                    if (error == null) showAnnouncement = false
                }
            }
        )
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp)) {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            Text(value, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun ReportCard(report: AdminReport, onResolve: (String) -> Unit, onBlock: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(report.reason, style = MaterialTheme.typography.titleSmall)
            Text(report.details, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            Text("Durum: ${report.status}", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
            Row {
                TextButton(onClick = { onResolve("reviewing") }) { Text("İncele") }
                TextButton(onClick = { onResolve("resolved") }) { Text("Çözüldü") }
                TextButton(onClick = { onResolve("rejected") }) { Text("Reddet") }
            }
            if (report.targetUserId != null) {
                TextButton(onClick = onBlock) { Text("Bildirilen kullanıcıyı engelle") }
            }
        }
    }
}

@Composable
private fun SupportTicketCard(ticket: AdminSupportTicket, onReply: (String) -> Unit, onDelete: () -> Unit) {
    var reply by remember(ticket.id) { mutableStateOf("") }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(if (ticket.ticketType == "complaint") "ŞİKAYET · ${ticket.subject}" else "DESTEK · ${ticket.subject}", style = MaterialTheme.typography.titleSmall, color = if (ticket.ticketType == "complaint") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            Text("Kullanıcı: ${ticket.userEmail.ifBlank { "E-posta yok" }} · ${ticket.status}", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
            Text(ticket.message, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            OutlinedTextField(reply, { reply = it }, label = { Text("Destek yanıtı") }, minLines = 2)
            Button(onClick = { onReply(reply) }, enabled = reply.trim().length >= 2, modifier = Modifier.fillMaxWidth()) {
                Text("Yanıtla ve kapat")
            }
            TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                Text("Destek talebini sil", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun AnnouncementDialog(onDismiss: () -> Unit, onSend: (String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Platform duyurusu") },
        text = {
            Column {
                OutlinedTextField(title, { title = it }, label = { Text("Başlık") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(body, { body = it }, label = { Text("Mesaj") }, minLines = 3)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (title.trim().length >= 2 && body.trim().length >= 2) onSend(title, body) }) { Text("Gönder") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } }
    )
}
