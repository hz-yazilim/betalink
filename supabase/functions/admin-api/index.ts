import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
};

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "GET" && req.method !== "POST") {
    return Response.json({ error: "Method not allowed" }, { status: 405, headers: cors });
  }

  const authorization = req.headers.get("Authorization");
  if (!authorization?.startsWith("Bearer ")) {
    return Response.json({ error: "Authentication required" }, { status: 401, headers: cors });
  }

  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) {
    return Response.json({ error: "Server configuration is incomplete" }, { status: 500, headers: cors });
  }

  const caller = createClient(url, anon, {
    auth: { persistSession: false, autoRefreshToken: false },
    global: { headers: { Authorization: authorization } },
  });
  const { data: userData, error: userError } = await caller.auth.getUser();
  if (userError || !userData.user) {
    return Response.json({ error: "Invalid session" }, { status: 401, headers: cors });
  }

  // Betalink's sole initial administrator is pinned server-side to this exact verified account.
  // The Android client cannot grant itself admin privileges or override this allowlist.
  if ((userData.user.email ?? "").trim().toLowerCase() !== "hz.yazilimm@gmail.com" || !userData.user.email_confirmed_at) {
    return Response.json({ error: "Verified owner account required" }, { status: 403, headers: cors });
  }

  if (req.method === "GET" && new URL(req.url).searchParams.get("check") === "1") {
    return Response.json({ isAdmin: true }, { headers: cors });
  }

  const admin = createClient(url, service, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  if (req.method === "GET") {
    const [users, campaigns, reports, groups, pending, support, userRows, groupRows, campaignRows, communitySettings] = await Promise.all([
      admin.from("profiles").select("user_id", { count: "exact", head: true }),
      admin.from("campaigns").select("id", { count: "exact", head: true }),
      admin.from("reports").select("id", { count: "exact", head: true }),
      admin.from("tester_groups").select("id", { count: "exact", head: true }),
      admin.from("reports").select("id,reporter_id,target_user_id,campaign_id,reason,details,status,created_at").eq("status", "pending").order("created_at", { ascending: false }).limit(50),
      admin.from("support_tickets").select("id,user_id,subject,message,status,ticket_type,created_at").in("status", ["open","in_progress"]).order("created_at", { ascending: false }).limit(50),
      admin.from("profiles").select("user_id,display_name").order("created_at", { ascending: false }).limit(1000),
      admin.from("tester_groups").select("id,name,description,created_by,tracking_status,created_at").order("created_at", { ascending: false }).limit(200),
      admin.from("campaigns").select("id,app_name,status,developer_id,profiles(display_name)").order("created_at", { ascending: false }).limit(500),
      admin.from("betalink_app_settings").select("setting_value").eq("setting_key", "whatsapp_group_url").maybeSingle(),
    ]);
    if (pending.error || support.error || userRows.error || groupRows.error || campaignRows.error || communitySettings.error) return Response.json({ error: "Could not load admin data" }, { status: 500, headers: cors });

    // Auth emails are private account data: fetch them only inside this owner-verified
    // service-role function. Never expose them through the public profiles table.
    const authUsers: Array<{ id: string; email?: string }> = [];
    for (let page = 1; page <= 100; page++) {
      const { data, error } = await admin.auth.admin.listUsers({ page, perPage: 1000 });
      if (error) return Response.json({ error: "Could not load account email addresses" }, { status: 500, headers: cors });
      authUsers.push(...data.users.map((u) => ({ id: u.id, email: u.email ?? "" })));
      if (data.users.length < 1000) break;
    }
    const emailByUserId = new Map(authUsers.map((u) => [u.id, u.email]));
    const allProfileRows = [...(userRows.data ?? [])];
    for (let offset = 1000; ; offset += 1000) {
      const { data, error } = await admin.from("profiles").select("user_id,display_name")
        .order("created_at", { ascending: false }).range(offset, offset + 999);
      if (error) return Response.json({ error: "Could not load the complete user list" }, { status: 500, headers: cors });
      allProfileRows.push(...(data ?? []));
      if ((data ?? []).length < 1000) break;
    }
    const usersList = allProfileRows.map((row) => ({
      user_id: row.user_id,
      display_name: row.display_name,
      email: emailByUserId.get(row.user_id) ?? "",
    }));
    const supportTickets = (support.data ?? []).map((row) => ({
      ...row,
      user_email: emailByUserId.get(row.user_id) ?? "",
    }));

    return Response.json({
      stats: {
        users: users.count ?? 0,
        campaigns: campaigns.count ?? 0,
        reports: reports.count ?? 0,
        groups: groups.count ?? 0,
      },
      pendingReports: pending.data ?? [],
      supportTickets,
      usersList,
      groupsList: groupRows.data ?? [],
      campaignsList: (campaignRows.data ?? []).map((row: any) => ({
        id: row.id, app_name: row.app_name, status: row.status,
        owner_name: row.profiles?.display_name ?? "",
      })),
      whatsappGroupUrl: communitySettings.data?.setting_value ?? "",
    }, { headers: cors });
  }

  let payload: Record<string, unknown>;
  try { payload = await req.json(); } catch { return Response.json({ error: "Invalid JSON body" }, { status: 400, headers: cors }); }

  const action = payload.action;

  if (action === "save_whatsapp_group_url") {
    const groupUrl = String(payload.url ?? "").trim();
    if (groupUrl.length > 500) return Response.json({ error: "WhatsApp bağlantısı çok uzun." }, { status: 400, headers: cors });
    if (groupUrl.length > 0) {
      let parsed: URL;
      try { parsed = new URL(groupUrl); } catch { return Response.json({ error: "Geçerli bir WhatsApp grup bağlantısı gir." }, { status: 400, headers: cors }); }
      if (parsed.protocol !== "https:" || parsed.hostname.toLowerCase() !== "chat.whatsapp.com" || !parsed.pathname.replaceAll("/", "")) {
        return Response.json({ error: "Yalnızca https://chat.whatsapp.com/ ile başlayan grup davet bağlantısı kullanılabilir." }, { status: 400, headers: cors });
      }
    }
    const { error } = await admin.from("betalink_app_settings").upsert({
      setting_key: "whatsapp_group_url",
      setting_value: groupUrl,
      updated_at: new Date().toISOString(),
    }, { onConflict: "setting_key" });
    if (error) return Response.json({ error: "WhatsApp grup bağlantısı kaydedilemedi." }, { status: 500, headers: cors });
    await admin.from("admin_audit_logs").insert({
      actor_id: userData.user.id, action: "save_whatsapp_group_url", target_type: "platform",
      target_id: "whatsapp_group_url", metadata: { enabled: groupUrl.length > 0 },
    });
    return Response.json({ success: true, enabled: groupUrl.length > 0 }, { headers: cors });
  }

  if (action === "delete_all_users") {
    // Keep the verified owner account; delete every other Auth account.
    const targets: Array<{ id: string; email: string }> = [];
    for (let page = 1; page <= 100; page++) {
      const { data, error } = await admin.auth.admin.listUsers({ page, perPage: 1000 });
      if (error) return Response.json({ error: "Kullanıcı listesi alınamadı; hiçbir hesap silinmedi." }, { status: 500, headers: cors });
      for (const target of data.users) {
        const email = (target.email ?? "").trim().toLowerCase();
        if (target.id !== userData.user.id && email !== "hz.yazilimm@gmail.com") {
          targets.push({ id: target.id, email });
        }
      }
      if (data.users.length < 1000) break;
    }
    const { error: auditError } = await admin.from("admin_audit_logs").insert({
      actor_id: userData.user.id, action: "delete_all_users", target_type: "platform",
      target_id: "all_non_admin_users", metadata: { requested_count: targets.length },
    });
    if (auditError) return Response.json({ error: "Toplu silme işlemi kayıt altına alınamadı; hiçbir hesap silinmedi." }, { status: 500, headers: cors });
    let deletedCount = 0;
    for (const target of targets) {
      const { error } = await admin.auth.admin.deleteUser(target.id);
      if (error) {
        return Response.json({
          error: "Toplu silme kısmen tamamlandı. Silinen hesap: " + deletedCount + ". Kalan hesaplar için işlemi tekrar çalıştır.",
          deleted_count: deletedCount,
        }, { status: 409, headers: cors });
      }
      deletedCount++;
    }
    return Response.json({ success: true, deleted_count: deletedCount, admin_preserved: true }, { headers: cors });
  }

  if (action === "delete_user") {
    const targetId = String(payload.user_id ?? "").trim();
    if (!targetId || targetId === userData.user.id) {
      return Response.json({ error: "Kendi yönetici hesabını silemezsin." }, { status: 400, headers: cors });
    }
    const { data: targetResult, error: targetLookupError } = await admin.auth.admin.getUserById(targetId);
    if (targetLookupError || !targetResult.user) return Response.json({ error: "Kullanıcı hesabı bulunamadı." }, { status: 404, headers: cors });
    const targetEmail = (targetResult.user.email ?? "").trim().toLowerCase();
    if (targetEmail === "hz.yazilimm@gmail.com") {
      return Response.json({ error: "Ana yönetici hesabı silinemez." }, { status: 403, headers: cors });
    }
    const { error: auditError } = await admin.from("admin_audit_logs").insert({
      actor_id: userData.user.id, action: "delete_user", target_type: "user",
      target_id: targetId, metadata: { account_deleted: true },
    });
    if (auditError) return Response.json({ error: "Silme işlemi kayıt altına alınamadı; kullanıcı silinmedi." }, { status: 500, headers: cors });
    // Auth deletion cascades to identities, sessions and app rows configured ON DELETE CASCADE.
    const { error: deleteError } = await admin.auth.admin.deleteUser(targetId);
    if (deleteError) return Response.json({ error: "Kullanıcı hesabı silinemedi: " + deleteError.message }, { status: 500, headers: cors });
    return Response.json({ success: true, deleted_user_id: targetId }, { headers: cors });
  }

  if (action === "adjust_bp") {
    const amount = Number(payload.amount);
    const reason = String(payload.reason ?? "").trim();
    const userIds = Array.isArray(payload.user_ids) ? [...new Set(payload.user_ids.map(String))] : [];
    if (!Number.isInteger(amount) || amount === 0 || Math.abs(amount) > 100000 ||
        reason.length < 3 || reason.length > 240 || userIds.length < 1 || userIds.length > 500) {
      return Response.json({ error: "Invalid BP adjustment" }, { status: 400, headers: cors });
    }
    const { data, error } = await admin.rpc("betalink_admin_adjust_bp", {
      p_user_ids: userIds,
      p_amount: amount,
      p_reason: reason,
      p_actor: userData.user.id,
    });
    if (error) return Response.json({ error: error.message || "BP adjustment failed" }, { status: 409, headers: cors });
    return Response.json({ success: true, affected: Number(data ?? userIds.length) }, { headers: cors });
  }

  if (action === "adjust_reputation") {
    const amount = Number(payload.amount);
    const reason = String(payload.reason ?? "").trim();
    const userIds = Array.isArray(payload.user_ids) ? [...new Set(payload.user_ids.map(String))] : [];
    if (!Number.isInteger(amount) || amount === 0 || Math.abs(amount) > 100000 ||
        reason.length < 3 || reason.length > 240 || userIds.length < 1 || userIds.length > 500) {
      return Response.json({ error: "Invalid reputation adjustment" }, { status: 400, headers: cors });
    }
    const { data, error } = await admin.rpc("betalink_admin_adjust_reputation", {
      p_user_ids: userIds,
      p_amount: amount,
      p_reason: reason,
      p_actor: userData.user.id,
    });
    if (error) return Response.json({ error: error.message || "Reputation adjustment failed" }, { status: 409, headers: cors });
    return Response.json({ success: true, affected: Number(data ?? userIds.length) }, { headers: cors });
  }

  if (action === "create_group") {
    const name = String(payload.name ?? "").trim();
    const description = String(payload.description ?? "").trim();
    if (name.length < 2 || name.length > 80 || description.length > 1000) return Response.json({ error: "Invalid group details" }, { status: 400, headers: cors });
    const { data: group, error } = await admin.from("tester_groups").insert({
      name, description, is_private: false, created_by: userData.user.id,
    }).select("id").single();
    if (error || !group) return Response.json({ error: "Group creation failed" }, { status: 500, headers: cors });
    await admin.from("group_members").upsert({ group_id: group.id, user_id: userData.user.id, member_role: "leader", status: "approved" }, { onConflict: "group_id,user_id" });
    await admin.from("admin_audit_logs").insert({ actor_id: userData.user.id, action: "create_group", target_type: "group", target_id: group.id, metadata: { name } });
    return Response.json({ success: true, group_id: group.id }, { headers: cors });
  }

  if (action === "delete_campaign") {
    const campaignId = String(payload.campaign_id ?? "").trim();
    if (!campaignId) return Response.json({ error: "Campaign id required" }, { status: 400, headers: cors });
    const { data: campaign, error: lookupError } = await admin.from("campaigns")
      .select("id,app_name").eq("id", campaignId).maybeSingle();
    if (lookupError || !campaign) return Response.json({ error: "Kampanya bulunamadı." }, { status: 404, headers: cors });
    const { error: auditError } = await admin.from("admin_audit_logs").insert({
      actor_id: userData.user.id, action: "delete_campaign", target_type: "campaign",
      target_id: campaignId, metadata: { app_name: campaign.app_name },
    });
    if (auditError) return Response.json({ error: "Silme işlemi kayıt altına alınamadı; kampanya silinmedi." }, { status: 500, headers: cors });
    const { error } = await admin.from("campaigns").delete().eq("id", campaignId);
    if (error) return Response.json({ error: "Kampanya silinemedi: " + error.message }, { status: 500, headers: cors });
    return Response.json({ success: true }, { headers: cors });
  }

  if (action === "delete_group") {
    const groupId = String(payload.group_id ?? "");
    if (!groupId) return Response.json({ error: "Group id required" }, { status: 400, headers: cors });
    const { data: group } = await admin.from("tester_groups").select("id,name").eq("id", groupId).maybeSingle();
    if (!group) return Response.json({ error: "Group not found" }, { status: 404, headers: cors });
    const { error } = await admin.from("tester_groups").delete().eq("id", groupId);
    if (error) return Response.json({ error: "Group deletion failed" }, { status: 500, headers: cors });
    await admin.from("admin_audit_logs").insert({ actor_id: userData.user.id, action: "delete_group", target_type: "group", target_id: groupId, metadata: { name: group.name } });
    return Response.json({ success: true }, { headers: cors });
  }

  if (action === "resolve_report") {
    const reportId = String(payload.report_id ?? "");
    const status = String(payload.status ?? "");
    if (!reportId || !["resolved", "rejected", "reviewing"].includes(status)) {
      return Response.json({ error: "Invalid report action" }, { status: 400, headers: cors });
    }
    const { error } = await admin.from("reports").update({ status }).eq("id", reportId);
    if (error) return Response.json({ error: "Report update failed" }, { status: 500, headers: cors });
    await admin.from("admin_audit_logs").insert({
      actor_id: userData.user.id, action: "resolve_report", target_type: "report",
      target_id: reportId, metadata: { status },
    });
    return Response.json({ success: true }, { headers: cors });
  }

  if (action === "block_user") {
    const targetId = String(payload.user_id ?? "");
    if (!targetId || targetId === userData.user.id) {
      return Response.json({ error: "Invalid target user" }, { status: 400, headers: cors });
    }
    const { error: banError } = await admin.auth.admin.updateUserById(targetId, { ban_duration: "876000h" });
    if (banError) return Response.json({ error: "Account suspension failed" }, { status: 500, headers: cors });
    const { error } = await admin.from("blocked_users").upsert({
      blocker_id: userData.user.id, blocked_id: targetId,
    }, { onConflict: "blocker_id,blocked_id" });
    if (error) return Response.json({ error: "User block record failed" }, { status: 500, headers: cors });
    await admin.from("admin_audit_logs").insert({
      actor_id: userData.user.id, action: "block_user", target_type: "user",
      target_id: targetId, metadata: {},
    });
    return Response.json({ success: true }, { headers: cors });
  }

  if (action === "delete_support_ticket") {
    const ticketId = String(payload.ticket_id ?? "").trim();
    if (!ticketId) return Response.json({ error: "Ticket id required" }, { status: 400, headers: cors });
    const { data: ticket, error: lookupError } = await admin.from("support_tickets")
      .select("id,subject,user_id").eq("id", ticketId).maybeSingle();
    if (lookupError || !ticket) return Response.json({ error: "Destek talebi bulunamadı." }, { status: 404, headers: cors });
    const { error: auditError } = await admin.from("admin_audit_logs").insert({
      actor_id: userData.user.id, action: "delete_support_ticket", target_type: "support_ticket",
      target_id: ticketId, metadata: { subject: ticket.subject, user_id: ticket.user_id },
    });
    if (auditError) return Response.json({ error: "Silme işlemi kayıt altına alınamadı; talep silinmedi." }, { status: 500, headers: cors });
    const { error } = await admin.from("support_tickets").delete().eq("id", ticketId);
    if (error) return Response.json({ error: "Destek talebi silinemedi." }, { status: 500, headers: cors });
    return Response.json({ success: true }, { headers: cors });
  }

  if (action === "resolve_support_ticket") {
    const ticketId = String(payload.ticket_id ?? "");
    const reply = String(payload.reply ?? "").trim();
    if (!ticketId || reply.length < 2 || reply.length > 5000) {
      return Response.json({ error: "Invalid support response" }, { status: 400, headers: cors });
    }
    const { error } = await admin.from("support_tickets")
      .update({ status: "resolved", admin_reply: reply, updated_at: new Date().toISOString() })
      .eq("id", ticketId);
    if (error) return Response.json({ error: "Support ticket update failed" }, { status: 500, headers: cors });
    await admin.from("admin_audit_logs").insert({
      actor_id: userData.user.id, action: "resolve_support_ticket", target_type: "support_ticket",
      target_id: ticketId, metadata: {},
    });
    return Response.json({ success: true }, { headers: cors });
  }

  if (action === "announce") {
    const title = String(payload.title ?? "").trim();
    const body = String(payload.body ?? "").trim();
    if (title.length < 2 || body.length < 2 || title.length > 120 || body.length > 2000) {
      return Response.json({ error: "Announcement title or body is invalid" }, { status: 400, headers: cors });
    }
    // Page through every profile: PostgREST's default response cap can otherwise
    // silently omit recipients once the platform grows beyond the first page.
    const recipients: Array<{ user_id: string }> = [];
    for (let offset = 0; ; offset += 1000) {
      const { data, error } = await admin.from("profiles").select("user_id")
        .order("created_at", { ascending: true }).range(offset, offset + 999);
      if (error) return Response.json({ error: "Could not load recipients" }, { status: 500, headers: cors });
      recipients.push(...(data ?? []));
      if ((data ?? []).length < 1000) break;
    }
    const rows = recipients.map((row) => ({
      recipient_id: row.user_id, notification_type: "announcement", title, body,
    }));
    // Keep insert payloads bounded while still delivering to the complete recipient set.
    for (let offset = 0; offset < rows.length; offset += 500) {
      const { error } = await admin.from("notifications").insert(rows.slice(offset, offset + 500));
      if (error) return Response.json({ error: "Announcement delivery failed" }, { status: 500, headers: cors });
    }
    await admin.from("admin_audit_logs").insert({
      actor_id: userData.user.id, action: "announce", target_type: "platform",
      target_id: null, metadata: { recipient_count: rows.length, title },
    });
    return Response.json({ success: true, recipient_count: rows.length }, { headers: cors });
  }

  return Response.json({ error: "Unsupported action" }, { status: 400, headers: cors });
});
