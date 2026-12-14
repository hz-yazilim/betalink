package com.hzyazilim.betalink.ui.groups

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.hzyazilim.betalink.core.data.CampaignRepository
import com.hzyazilim.betalink.ui.wallet.WalletStatusCard
import com.hzyazilim.betalink.core.data.TesterGroup
import com.hzyazilim.betalink.core.data.GroupMember
import com.hzyazilim.betalink.core.data.GroupSnapshot
import com.hzyazilim.betalink.core.data.GroupManagementSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GroupsScreen(onOpenCommunity: () -> Unit = {}) {
    val context = LocalContext.current
    val repository = remember(context) { CampaignRepository(context) }
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<TesterGroup>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var creatingGroup by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var selectedGroup by remember { mutableStateOf<TesterGroup?>(null) }
    var infoGroup by remember { mutableStateOf<TesterGroup?>(null) }
    var members by remember { mutableStateOf<List<GroupMember>>(emptyList()) }
    var testGroup by remember { mutableStateOf<TesterGroup?>(null) }
    var groupSnapshot by remember { mutableStateOf<GroupSnapshot?>(null) }
    var shareEmail by remember { mutableStateOf(false) }
    var shareAccountEmail by remember { mutableStateOf(false) }
    var playTestEmail by remember { mutableStateOf("") }
    var snapshotLoading by remember { mutableStateOf(false) }
    var groupCheckins by remember { mutableStateOf<Set<String>>(emptySet()) }
    var completionConfirmed by remember { mutableStateOf(false) }
    var completionConfirming by remember { mutableStateOf(false) }
    var managementSnapshot by remember { mutableStateOf<GroupManagementSnapshot?>(null) }
    var managementError by remember { mutableStateOf<String?>(null) }
    var groupSearch by remember { mutableStateOf("") }
    var sharingInviteLink by remember { mutableStateOf(false) }
    var shareLinkMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refresh) {
        loading = true
        val result = withContext(Dispatchers.IO) { repository.listGroups() }
        groups = result.first
        message = result.second
        loading = false
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(8.dp))
        WalletStatusCard()
        Text("Grup oluşturma: 30 BP · Açık gruba katılım: 5 BP. İşlemler için yalnızca yeterli BP bakiyesi gerekir.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        Button(onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("＋ Yeni grup oluştur · 30 BP")
        }
        OutlinedTextField(
            value = groupSearch,
            onValueChange = { groupSearch = it },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            label = { Text("Grup ara") },
            placeholder = { Text("Grup adı veya açıklama") },
            singleLine = true
        )
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)) }
        if (loading) CircularProgressIndicator(Modifier.padding(24.dp))
        else if (groups.isEmpty() && message == null) Text("Henüz grup yok. İlk tester grubunu sen oluşturabilirsin.", modifier = Modifier.padding(top = 18.dp))
        else if (groups.isEmpty()) TextButton(onClick = { refresh++ }) { Text("Gruplar yüklenemedi · Tekrar dene") }
        else Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 14.dp)) {
            groups.filter { it.name.contains(groupSearch, ignoreCase = true) || it.description.contains(groupSearch, ignoreCase = true) }.forEach { group ->
                Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(15.dp)) {
                        Text(group.name, style = MaterialTheme.typography.titleMedium)
                        Text(if (group.isPrivate) "Özel grup · yalnızca davetle" else "Herkese açık grup", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
                        TextButton(onClick = { infoGroup = group }) { Text("Grup bilgileri") }
                        if (group.description.isNotBlank()) Text(group.description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                        when (group.membershipStatus) {
                            "approved" -> {
                                Text("Grup üyesisin", color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 8.dp))
                            }
                            "pending" -> Text("Katılım isteğin bekliyor", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                            else -> if (group.isPrivate) {
                                Text(
                                    "Bu özel gruba yalnızca gelen daveti kabul ederek katılabilirsin.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            } else {
                                Button(onClick = {
                                    scope.launch {
                                        val error = withContext(Dispatchers.IO) { repository.joinGroup(group) }
                                        message = error ?: "Gruba katıldın."
                                        if (error == null) refresh++
                                    }
                                }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                    Text("Gruba katıl · 5 BP")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    infoGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { infoGroup = null },
            title = { Text("Grup bilgileri") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(group.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (group.isPrivate) "Özel grup · yalnızca davetle" else "Herkese açık grup",
                                color = MaterialTheme.colorScheme.secondary,
                                fontSize = 12.sp
                            )
                            Text(group.description.ifBlank { "Bu grup için henüz açıklama eklenmemiş." })
                            Text(
                                when (group.membershipStatus) {
                                    "approved" -> "Üyelik durumun: Onaylı"
                                    "pending" -> "Üyelik durumun: Onay bekliyor"
                                    else -> if (group.isCreator) "Grup rolün: Kurucu" else "Üyelik durumun: Henüz üye değilsin"
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Text("GRUP İŞLEMLERİ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    if (group.isCreator) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text("Üyeleri yönet", style = MaterialTheme.typography.titleSmall)
                                Text("Üyeleri görüntüle, katılım isteklerini onayla veya üyeleri gruptan çıkar.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(
                                    onClick = {
                                        infoGroup = null
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) { repository.groupMembers(group.id) }
                                            members = result.first
                                            message = result.second
                                            selectedGroup = group
                                        }
                                    }
                                ) { Text("Üyeleri yönet  →") }
                            }
                        }
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text("Arkadaşlarını bağlantıyla davet et", style = MaterialTheme.typography.titleSmall)
                                Text("WhatsApp veya başka bir uygulamayla paylaş. BetaLink yüklüyse grup açılır; yüklü değilse Play Store açılır.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Button(
                                    enabled = !sharingInviteLink,
                                    onClick = {
                                        scope.launch {
                                            sharingInviteLink = true
                                            shareLinkMessage = null
                                            val result = withContext(Dispatchers.IO) { repository.createGroupShareLink(group.id) }
                                            val token = result.first
                                            if (token != null) {
                                                val referrer = "betalink_group_invite=$token"
                                                val playUrl = "https://play.google.com/store/apps/details?id=com.hzyazilim.betalink&referrer=${Uri.encode(referrer)}"
                                                val deepLink = "intent://group-invite/$token#Intent;scheme=betalink;package=com.hzyazilim.betalink;S.browser_fallback_url=${Uri.encode(playUrl)};end"
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_TEXT, "${group.name} tester grubuna BetaLink üzerinden katıl:\n$deepLink")
                                                }
                                                context.startActivity(Intent.createChooser(shareIntent, "Grup bağlantısını paylaş"))
                                                shareLinkMessage = "Davet bağlantısı hazır. Bağlantıyı istediğin zaman iptal edebilirsin."
                                            } else {
                                                shareLinkMessage = result.second ?: "Davet bağlantısı oluşturulamadı."
                                            }
                                            sharingInviteLink = false
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(if (sharingInviteLink) "Bağlantı hazırlanıyor…" else "Grup bağlantısını paylaş") }
                                TextButton(
                                    enabled = !sharingInviteLink,
                                    onClick = {
                                        scope.launch {
                                            val error = withContext(Dispatchers.IO) { repository.revokeGroupShareLink(group.id) }
                                            shareLinkMessage = error ?: "Önceden paylaşılan grup bağlantısı iptal edildi."
                                        }
                                    }
                                ) { Text("Paylaşılan bağlantıyı iptal et", color = MaterialTheme.colorScheme.error) }
                                shareLinkMessage?.let { Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary) }
                                Text("Toplumdan davet et", style = MaterialTheme.typography.titleSmall)
                                Text("Betalink Toplum bölümünden bu gruba yeni testerlar davet et.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(
                                    onClick = {
                                        infoGroup = null
                                        onOpenCommunity()
                                    }
                                ) { Text("Kullanıcı davet et  →") }
                            }
                        }
                    }
                    if (group.membershipStatus == "approved") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text("14 günlük test süreci", style = MaterialTheme.typography.titleSmall)
                                Text("Test ilerlemesini, günlük katılım bildirimlerini ve paylaşım izni verilen tester Gmail adreslerini görüntüle.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(
                                    onClick = {
                                        infoGroup = null
                                        scope.launch {
                                            snapshotLoading = true
                                            val result = withContext(Dispatchers.IO) { repository.groupSnapshot(group.id) }
                                            groupSnapshot = result.first
                                            groupCheckins = withContext(Dispatchers.IO) { repository.groupCheckinDates(group.id) }.first
                                            completionConfirmed = if (result.first?.status == "completed") {
                                                withContext(Dispatchers.IO) { repository.groupCompletionConfirmed(group.id) }.first == true
                                            } else false
                                            if (group.isCreator) {
                                                val management = withContext(Dispatchers.IO) { repository.groupManagementSnapshot(group.id) }
                                                managementSnapshot = management.first
                                                managementError = management.second
                                            } else {
                                                managementSnapshot = null
                                                managementError = null
                                            }
                                            shareEmail = result.first?.myEmailShared ?: false
                                            playTestEmail = result.first?.myPlayTestEmail ?: ""
                                            shareAccountEmail = withContext(Dispatchers.IO) { repository.groupAccountEmailConsent(group.id) }.first
                                            message = result.second
                                            testGroup = if (result.first != null) group else null
                                            snapshotLoading = false
                                        }
                                    }
                                ) { Text("Test sürecini ve tester Gmail'lerini aç  →") }
                            }
                        }
                    }
                    Text(
                        "Paylaşılan bağlantı grup sahibinin kontrolündedir. İptal edildiğinde bağlantı üzerinden yeni üyelik yapılamaz.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = { TextButton(onClick = { infoGroup = null }) { Text("Kapat") } }
        )
    }

    selectedGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { selectedGroup = null },
            title = { Text("${group.name} · Üyeler") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("GRUP ÜYELERİ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                                Text("${members.count { it.status == "approved" }} onaylı · ${members.count { it.status == "pending" }} bekleyen", style = MaterialTheme.typography.titleSmall)
                                Text("Üyelerin günlük test katılımı, kendi hesaplarından yaptıkları bildirimlerle takip edilir.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                            }
                        }
                    }
                    if (members.isEmpty()) item {
                        Text("Henüz üye isteği yok.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp))
                    }
                    items(members, key = { it.id }) { member ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Text(member.displayName.ifBlank { "Betalink kullanıcısı" }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    Text(
                                        when (member.status) { "approved" -> "ONAYLI"; "pending" -> "BEKLİYOR"; "removed" -> "AYRILDI"; else -> "BİLİNMİYOR" },
                                        color = when (member.status) { "approved" -> MaterialTheme.colorScheme.primary; "pending" -> MaterialTheme.colorScheme.tertiary; else -> MaterialTheme.colorScheme.onSurfaceVariant },
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                Text("Hesap Gmail'i", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                                Text(member.accountEmail.ifBlank { "Kullanıcı paylaşmamış" }, fontSize = 12.sp)
                                Text("Play test e-postası", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                                Text(
                                    if (member.sharesPlayTestEmail && member.playTestEmail.isNotBlank()) member.playTestEmail
                                    else member.email.ifBlank { "Ayrıca paylaşılmış iletişim e-postası yok" },
                                    fontSize = 12.sp
                                )
                                if (member.status == "approved") {
                                    TextButton(onClick = {
                                        scope.launch {
                                            val error = withContext(Dispatchers.IO) { repository.removeGroupMember(group.id, member.id) }
                                            message = error ?: "Üye çıkarıldı; bekleyen ilk tester kontenjana alındı."
                                            if (error == null) {
                                                members = withContext(Dispatchers.IO) { repository.groupMembers(group.id) }.first
                                                refresh++
                                            }
                                        }
                                    }) { Text("Üyeyi gruptan çıkar", color = MaterialTheme.colorScheme.error) }
                                }
                                if (member.status == "pending") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = {
                                            scope.launch {
                                                val error = withContext(Dispatchers.IO) { repository.reviewGroupMember(member.id, true) }
                                                message = error ?: "Üyelik onaylandı."
                                                if (error == null) members = withContext(Dispatchers.IO) { repository.groupMembers(group.id) }.first
                                            }
                                        }) { Text("Onayla") }
                                        TextButton(onClick = {
                                            scope.launch {
                                                val error = withContext(Dispatchers.IO) { repository.reviewGroupMember(member.id, false) }
                                                message = error ?: "İstek reddedildi."
                                                if (error == null) members = withContext(Dispatchers.IO) { repository.groupMembers(group.id) }.first
                                            }
                                        }) { Text("Reddet", color = MaterialTheme.colorScheme.error) }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedGroup = null }) { Text("Kapat") } }
        )
    }

    if (testGroup != null) {
        val group = testGroup!!
        val snapshot = groupSnapshot
        AlertDialog(
            onDismissRequest = { testGroup = null },
            title = { Text(group.name + " · Test süreci") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (snapshotLoading || snapshot == null) {
                        CircularProgressIndicator()
                    } else {
                        val statusText = when (snapshot.status) {
                            "running" -> "Test süreci başladı"
                            "completed" -> "14 günlük süreç tamamlandı"
                            "paused" -> "Üye sayısı eksildi · Süre duraklatıldı"
                            else -> "En az 12 tester bekleniyor"
                        }
                        Text(statusText, color = MaterialTheme.colorScheme.secondary)
                        Text("${snapshot.approvedMembers}/${snapshot.requiredMembers} onaylı tester · ${(snapshot.approvedMembers * 100 / snapshot.requiredMembers.coerceAtLeast(1)).coerceIn(0,100)}% doluluk")
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { snapshot.approvedMembers.toFloat() / snapshot.requiredMembers.coerceAtLeast(1) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("${snapshot.elapsedDays}/${snapshot.requiredDays} gün tamamlandı")
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { snapshot.elapsedDays.toFloat() / snapshot.requiredDays.coerceAtLeast(1) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (group.isCreator) {
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text("GRUP YÖNETİM ÖZETİ", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelMedium)
                                    managementError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
                                    managementSnapshot?.let { summary ->
                                        Text(if (snapshot.status == "running") "Günlük katılım: ${summary.checkedInToday}/${summary.approvedMembers} tester" else "Günlük katılım: Sayaç duraklatıldığı için bugün takip edilmiyor.")
                                        Text("Yedek sırası: ${summary.pendingMembers} kişi")
                                        if (snapshot.status == "completed") {
                                            Text("Test bitirme onayı: ${summary.completionConfirmedCount}/${summary.approvedMembers} tester")
                                        }
                                        Text("TESTER DURUMLARI", color = MaterialTheme.colorScheme.secondary, fontSize = 10.sp)
                                        summary.members.forEach { member ->
                                            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                                Text(member.displayName, style = MaterialTheme.typography.labelLarge)
                                                val state = when {
                                                    member.status == "removed" -> "Gruptan ayrıldı / çıkarıldı"
                                                    member.status == "pending" -> "Yedek sırada"
                                                    snapshot.status == "completed" && member.completionConfirmed -> "Test bitirme onayı verdi"
                                                    snapshot.status == "completed" -> "Bitirme onayı bekleniyor"
                                                    member.checkedInToday -> "Bugünkü bildirimi tamamladı"
                                                    else -> "Bugünkü bildirimi bekleniyor"
                                                }
                                                Text(state, color = if (member.checkedInToday || member.completionConfirmed) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                                if (member.missedDays > 0) Text("Devamsızlık: ${member.missedDays} gün", color = MaterialTheme.colorScheme.error, fontSize = 10.sp)
                                                member.lastCheckin?.let { Text("Son bildirim: $it", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp) }
                                            }
                                        }
                                    } ?: Text("Grup yönetim özeti yüklenemedi.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                    TextButton(onClick = {
                                        scope.launch {
                                            val refreshed = withContext(Dispatchers.IO) { repository.groupManagementSnapshot(group.id) }
                                            managementSnapshot = refreshed.first
                                            managementError = refreshed.second
                                        }
                                    }) { Text("Yönetim özetini yenile") }
                                }
                            }
                        }
                        val todayUtc = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date())
                        val checkedToday = todayUtc in groupCheckins
                        if (snapshot.status == "running" && !group.isCreator) {
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (checkedToday) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer
                                )
                            ) {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Text(
                                        if (checkedToday) "GÜNLÜK TEST KATILIMIN KAYDEDİLDİ" else "BUGÜNKÜ TEST KATILIMI",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        if (checkedToday) "Bugünkü katılım bildirimin alındı. Yarın tekrar bildirim yapabilirsin."
                                        else "Google Play'de bugünkü testini yaptıktan sonra buraya dönüp katılımını bildir.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val result = withContext(Dispatchers.IO) { repository.checkInGroupToday(group.id) }
                                                message = result.second ?: if (result.first == true) "Bugünkü grup testi bildirimin kaydedildi." else "Bugünkü bildirimin zaten kayıtlı."
                                                if (result.second == null) {
                                                    groupCheckins = withContext(Dispatchers.IO) { repository.groupCheckinDates(group.id) }.first
                                                    val refreshed = withContext(Dispatchers.IO) { repository.groupSnapshot(group.id) }
                                                    groupSnapshot = refreshed.first
                                                }
                                            }
                                        },
                                        enabled = !checkedToday,
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text(if (checkedToday) "Bugün bildirildi ✓" else "Bugünkü testi tamamladım") }
                                }
                            }
                            if (groupCheckins.isNotEmpty()) {
                                Text("Son bildirimlerin: " + groupCheckins.sortedDescending().take(7).joinToString(" · "), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (snapshot.status == "completed") {
                            if (completionConfirmed) {
                                Text("Test sürecini bitirdim ✓ · Onayın kaydedildi.", color = MaterialTheme.colorScheme.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                            } else {
                                Text("14 günlük grup testi tamamlandı. Kendi test sürecini bitirdiğini onaylayabilirsin.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
                                Button(
                                    onClick = {
                                        scope.launch {
                                            if (completionConfirming) return@launch
                                            completionConfirming = true
                                            try {
                                                val result = withContext(Dispatchers.IO) { repository.confirmGroupTestCompleted(group.id) }
                                                message = result.second ?: if (result.first == true) "Test sürecini bitirdiğin kaydedildi." else "Bu grup için bitirme onayın zaten kayıtlı."
                                                if (result.second == null) completionConfirmed = true
                                            } finally {
                                                completionConfirming = false
                                            }
                                        }
                                    },
                                    enabled = !completionConfirming,
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                                ) { Text(if (completionConfirming) "Kaydediliyor…" else "Test sürecini bitirdim") }
                            }
                        }
                        if (snapshot.status == "waiting" || snapshot.status == "paused") {
                            Text("En az 12 tester onaylandığında 14 günlük sayaç başlayacak. Üye sayısı 12'nin altına düşerse sayaç durur ve 12 tester yeniden tamamlandığında 14 gün baştan başlar. 12 kişiden fazla katılım da kabul edilir.", fontSize = 11.sp)
                        } else {
                            Text("Testte kullanılacak e-posta adresleri (yalnızca paylaşım izni veren üyeler):", fontSize = 12.sp)
                            if (snapshot.emails.isEmpty()) Text("Henüz paylaşım izni veren üye yok.", fontSize = 11.sp)
                            snapshot.emails.forEach { item ->
                                Text((item.displayName.ifBlank { "Tester" }) + " · " + item.email, fontSize = 11.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        androidx.compose.material3.OutlinedTextField(
                            value = playTestEmail, onValueChange = { playTestEmail = it },
                            label = { Text("Google Play test e-posta adresin") },
                            placeholder = { Text("ornek@gmail.com") }, singleLine = true,
                            enabled = shareEmail, modifier = Modifier.fillMaxWidth()
                        )
                        Row {
                            Checkbox(checked = shareEmail, onCheckedChange = { shareEmail = it })
                            Column(Modifier.padding(top = 8.dp)) {
                                Text("Google Play test e-posta adresimi bu grubun onaylı üyeleriyle paylaş", fontSize = 12.sp)
                                Text("İstediğin zaman izni geri alabilirsin.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row {
                            Checkbox(checked = shareAccountEmail, onCheckedChange = { shareAccountEmail = it })
                            Column(Modifier.padding(top = 8.dp)) {
                                Text("Betalink hesap Gmail adresimi grup kurucusuyla paylaş", fontSize = 12.sp)
                                Text("Hesap Gmail'in yalnızca grup kurucusuna gösterilir; izni istediğin zaman geri alabilirsin.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        TextButton(onClick = {
                            scope.launch {
                                val emailError = withContext(Dispatchers.IO) { repository.setGroupEmailConsent(group.id, shareEmail, playTestEmail) }
                                val accountError = if (emailError == null) withContext(Dispatchers.IO) { repository.setGroupAccountEmailConsent(group.id, shareAccountEmail) } else null
                                val error = emailError ?: accountError
                                message = error ?: "E-posta paylaşım tercihlerin kaydedildi."
                                if (error == null) {
                                    val result = withContext(Dispatchers.IO) { repository.groupSnapshot(group.id) }
                                    groupSnapshot = result.first
                                    shareEmail = result.first?.myEmailShared ?: shareEmail
                                    playTestEmail = result.first?.myPlayTestEmail ?: playTestEmail
                                }
                            }
                        }) { Text("Paylaşım iznini kaydet") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { testGroup = null }) { Text("Kapat") } }
        )
    }

    if (showCreate) {
        CreateGroupDialog(
            isCreating = creatingGroup,
            onDismiss = { if (!creatingGroup) showCreate = false },
            onCreate = { name, description, privateGroup ->
                scope.launch {
                    if (creatingGroup) return@launch
                    creatingGroup = true
                    try {
                        val error = withContext(Dispatchers.IO) { repository.createGroup(name, description, privateGroup) }
                        message = error ?: "Grubun oluşturuldu."
                        if (error == null) {
                            showCreate = false
                            refresh++
                        }
                    } finally {
                        creatingGroup = false
                    }
                }
            }
        )
    }
}

@Composable
private fun CreateGroupDialog(
    isCreating: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var isPrivate by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!isCreating) onDismiss() },
        title = { Text("Yeni tester grubu") },
        text = {
            Column {
                OutlinedTextField(name, { name = it.take(80) }, label = { Text("Grup adı") }, singleLine = true)
                OutlinedTextField(description, { description = it.take(1000) }, label = { Text("Açıklama") }, minLines = 2)
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    Column(Modifier.padding(top = 6.dp)) {
                        Text("Özel grup", fontSize = 13.sp)
                        Text("Yalnızca davet gönderdiğin kişiler katılabilir.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !isCreating && name.trim().length >= 2, onClick = { onCreate(name, description, isPrivate) }) { Text(if (isCreating) "Oluşturuluyor…" else "Oluştur") }
        },
        dismissButton = { TextButton(enabled = !isCreating, onClick = onDismiss) { Text("Vazgeç") } }
    )
}
