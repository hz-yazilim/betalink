-- Group-owner progress dashboard and idempotent daily attendance processing.
-- This migration does not change BP amounts, group capacity, or the 14-day clock.

create or replace function private.betalink_group_management_snapshot(p_group_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = public, auth, pg_temp
as $fn$
declare
  uid uuid := auth.uid();
  g public.tester_groups%rowtype;
  result jsonb;
begin
  if uid is null then raise exception 'Oturum gerekli.'; end if;
  select * into g from public.tester_groups where id = p_group_id;
  if not found then raise exception 'Grup bulunamadı.'; end if;
  if g.created_by <> uid then raise exception 'Bu grubun yönetim paneline erişim yetkin yok.'; end if;

  select jsonb_build_object(
    'group_id', g.id,
    'tracking_status', g.tracking_status,
    'required_members', g.required_members,
    'required_days', g.required_days,
    'started_at', g.started_at,
    'completed_at', g.completed_at,
    'approved_members', (
      select count(*) from public.group_members gm
      where gm.group_id = p_group_id and gm.member_role = 'member' and gm.status = 'approved'
    ),
    'pending_members', (
      select count(*) from public.group_members gm
      where gm.group_id = p_group_id and gm.member_role = 'member' and gm.status = 'pending'
    ),
    'checked_in_today', (
      select count(*) from public.group_members gm
      where gm.group_id = p_group_id and gm.member_role = 'member' and gm.status = 'approved'
        and exists (
          select 1 from public.group_daily_checkins dc
          where dc.group_id = gm.group_id and dc.user_id = gm.user_id
            and dc.checkin_date = (now() at time zone 'utc')::date
        )
    ),
    'completion_confirmed_count', (
      select count(*) from public.group_members gm
      join public.group_test_completion_confirmations cc
        on cc.group_id = gm.group_id and cc.user_id = gm.user_id
      where gm.group_id = p_group_id and gm.member_role = 'member' and gm.status = 'approved'
    ),
    'members', coalesce((
      select jsonb_agg(jsonb_build_object(
        'user_id', gm.user_id,
        'display_name', coalesce(nullif(p.display_name, ''), 'Betalink kullanıcısı'),
        'status', gm.status,
        'missed_days', gm.missed_days,
        'joined_at', gm.joined_at,
        'checked_in_today', exists (
          select 1 from public.group_daily_checkins dc
          where dc.group_id = gm.group_id and dc.user_id = gm.user_id
            and dc.checkin_date = (now() at time zone 'utc')::date
        ),
        'last_checkin', (
          select max(dc.checkin_date) from public.group_daily_checkins dc
          where dc.group_id = gm.group_id and dc.user_id = gm.user_id
        ),
        'completion_confirmed', exists (
          select 1 from public.group_test_completion_confirmations cc
          where cc.group_id = gm.group_id and cc.user_id = gm.user_id
        )
      ) order by case gm.status when 'approved' then 0 when 'pending' then 1 else 2 end, gm.joined_at)
      from public.group_members gm
      left join public.profiles p on p.user_id = gm.user_id
      where gm.group_id = p_group_id and gm.member_role = 'member'
        and gm.status in ('approved', 'pending')
    ), '[]'::jsonb)
  ) into result;

  return result;
end;
$fn$;
revoke all on function private.betalink_group_management_snapshot(uuid) from public, anon;
grant execute on function private.betalink_group_management_snapshot(uuid) to authenticated;

create or replace function public.betalink_group_management_snapshot(p_group_id uuid)
returns jsonb
language sql
security invoker
set search_path = public, private, pg_temp
as $fn$
  select private.betalink_group_management_snapshot(p_group_id);
$fn$;
revoke all on function public.betalink_group_management_snapshot(uuid) from public, anon;
grant execute on function public.betalink_group_management_snapshot(uuid) to authenticated;

-- Store the last UTC day processed per membership so retries or overlapping
-- scheduler invocations cannot increment absences twice for the same day.
alter table public.campaign_members
  add column if not exists last_attendance_processed_date date;
alter table public.group_members
  add column if not exists last_attendance_processed_date date;

create or replace function public.betalink_process_campaign_attendance(p_campaign_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = public, auth, pg_temp
as $fn$
declare
  v_actor uuid := auth.uid();
  v_owner uuid;
  v_yesterday date := ((now() at time zone 'utc')::date - 1);
  v_missing integer := 0;
  v_dropped integer := 0;
  v_promoted integer := 0;
  m record;
  b record;
begin
  select developer_id into v_owner from public.campaigns where id = p_campaign_id;
  if v_owner is null then raise exception 'Kampanya bulunamadı.'; end if;
  if v_actor is not null and v_owner <> v_actor then raise exception 'Bu kampanyayı yönetme yetkin yok.'; end if;
  if v_actor is null and current_user not in ('postgres','service_role','supabase_admin') then raise exception 'Oturum gerekli.'; end if;

  for m in
    select cm.id, cm.tester_id, cm.missed_days,
      exists (
        select 1 from public.campaign_daily_checkins dc
        where dc.campaign_id = cm.campaign_id and dc.tester_id = cm.tester_id
          and dc.checkin_date = v_yesterday
      ) checked_yesterday
    from public.campaign_members cm
    where cm.campaign_id = p_campaign_id
      and cm.status in ('active','opted_in','accepted')
      and not cm.is_backup
      and cm.last_attendance_processed_date is distinct from v_yesterday
    order by cm.id
    for update of cm skip locked
  loop
    update public.campaign_members
      set last_attendance_processed_date = v_yesterday
      where id = m.id;

    if not m.checked_yesterday then
      update public.campaign_members
        set missed_days = missed_days + 1,
            last_absence_notice_at = now(),
            status = case when missed_days + 1 >= 2 then 'dropped' else status end
        where id = m.id;
      v_missing := v_missing + 1;

      insert into public.notifications(recipient_id, notification_type, title, body)
      values (
        m.tester_id, 'attendance', 'Günlük test bildirimi eksik',
        case when m.missed_days + 1 >= 2
          then 'İki gün üst üste test bildirimi gelmediği için aktif kontenjanın boşaltıldı.'
          else 'Dünkü test bildirimin henüz yok. Testini tamamlayıp günlük bildirimi gönder.'
        end
      );

      if m.missed_days + 1 >= 2 then
        v_dropped := v_dropped + 1;
        select * into b
        from public.campaign_members
        where campaign_id = p_campaign_id
          and is_backup
          and status in ('applied','waitlisted')
        order by joined_at asc
        limit 1
        for update skip locked;

        if found then
          update public.campaign_members
            set status = 'active', is_backup = false, activated_at = now(), missed_days = 0
            where id = b.id;
          insert into public.notifications(recipient_id, notification_type, title, body)
          values (b.tester_id, 'backup_promotion', 'Yedek tester olarak çağrıldın',
            'Boşalan kontenjan için aktif tester olarak seçildin.');
          v_promoted := v_promoted + 1;
        end if;
      end if;
    else
      update public.campaign_members set missed_days = 0 where id = m.id and missed_days <> 0;
    end if;
  end loop;

  return jsonb_build_object('checked', v_missing, 'dropped', v_dropped, 'promoted', v_promoted, 'processed_date', v_yesterday);
end;
$fn$;

create or replace function public.betalink_process_all_group_attendance()
returns integer
language plpgsql
security definer
set search_path = public, pg_temp
as $fn$
declare
  g record;
  m record;
  b record;
  n integer := 0;
  v_yesterday date := ((now() at time zone 'utc')::date - 1);
begin
  if current_user not in ('postgres','service_role','supabase_admin') then
    raise exception 'Sistem yetkisi gerekli.';
  end if;

  for g in
    select tg.id from public.tester_groups tg where tg.tracking_status = 'running' order by tg.id
  loop
    for m in
      select gm.id, gm.user_id, gm.missed_days,
        exists (
          select 1 from public.group_daily_checkins dc
          where dc.group_id = gm.group_id and dc.user_id = gm.user_id
            and dc.checkin_date = v_yesterday
        ) checked_yesterday
      from public.group_members gm
      where gm.group_id = g.id and gm.status = 'approved'
        and gm.member_role = 'member'
        and gm.last_attendance_processed_date is distinct from v_yesterday
      order by gm.id
      for update of gm skip locked
    loop
      update public.group_members
        set last_attendance_processed_date = v_yesterday
        where id = m.id;

      if not m.checked_yesterday then
        update public.group_members set missed_days = missed_days + 1 where id = m.id;
        insert into public.notifications(recipient_id, notification_type, title, body)
        values (m.user_id, 'group_attendance', 'Grup günlük test bildirimin eksik',
          'Dünkü grup test bildirimin bulunmuyor. Devam etmek için testini tamamlayıp günlük bildirimi gönder.');

        if m.missed_days + 1 >= 2 then
          update public.group_members
            set status = 'removed', share_test_email = false, play_test_email = null
            where id = m.id;
          insert into public.notifications(recipient_id, notification_type, title, body)
          values (m.user_id, 'group_membership', 'Grup kontenjanın boşaltıldı',
            'İki gün üst üste günlük test bildirimi gelmediği için aktif grup kontenjanın yedek sıraya devredildi.');

          select * into b
          from public.group_members
          where group_id = g.id and status = 'pending' and member_role = 'member'
          order by joined_at asc
          limit 1
          for update skip locked;

          if found then
            update public.group_members set status = 'approved', missed_days = 0 where id = b.id;
            insert into public.notifications(recipient_id, notification_type, title, body)
            values (b.user_id, 'group_backup_promotion', 'Grup yedek listesinden çağrıldın',
              'Boşalan grup kontenjanına alındın. Grup testine katılabilirsin.');
          end if;
        end if;
      else
        update public.group_members set missed_days = 0 where id = m.id and missed_days <> 0;
      end if;
      n := n + 1;
    end loop;
  end loop;
  return n;
end;
$fn$;

revoke all on function public.betalink_process_all_group_attendance() from public, anon, authenticated;
revoke all on function public.betalink_process_campaign_attendance(uuid) from public, anon;
grant execute on function public.betalink_process_campaign_attendance(uuid) to authenticated;

-- Ensure there is exactly one daily job and that it invokes both campaign and group processing.
do $cron$
begin
  if exists (select 1 from pg_extension where extname = 'pg_cron') then
    execute 'select cron.unschedule(jobid) from cron.job where jobname = ''betalink-daily-attendance''';
    execute 'select cron.schedule(''betalink-daily-attendance'', ''15 9 * * *'', ''select public.betalink_process_all_attendance();'')';
  else
    raise notice 'pg_cron is not installed; configure betalink-daily-attendance externally at 09:15 UTC.';
  end if;
exception
  when undefined_table or undefined_function then
    raise notice 'pg_cron scheduler objects are unavailable; configure daily attendance externally at 09:15 UTC.';
end;
$cron$;

-- One lightweight home-screen query; returns only the signed-in user's own daily workload.
create or replace function private.betalink_daily_dashboard()
returns jsonb
language plpgsql
stable
security definer
set search_path = public, auth, pg_temp
as $fn$
declare
  uid uuid := auth.uid();
  result jsonb;
begin
  if uid is null then raise exception 'Oturum gerekli.'; end if;

  select jsonb_build_object(
    'active_groups', (
      select count(*) from public.group_members gm
      join public.tester_groups tg on tg.id = gm.group_id
      where gm.user_id = uid and gm.member_role = 'member'
        and gm.status = 'approved' and tg.tracking_status = 'running'
    ),
    'groups_checked_today', (
      select count(*) from public.group_members gm
      join public.tester_groups tg on tg.id = gm.group_id
      where gm.user_id = uid and gm.member_role = 'member'
        and gm.status = 'approved' and tg.tracking_status = 'running'
        and exists (
          select 1 from public.group_daily_checkins dc
          where dc.group_id = gm.group_id and dc.user_id = uid
            and dc.checkin_date = (now() at time zone 'utc')::date
        )
    ),
    'active_campaigns', (
      select count(*) from public.campaign_members cm
      join public.campaign_tracking ct on ct.campaign_id = cm.campaign_id
      where cm.tester_id = uid and cm.status in ('accepted','opted_in','active')
        and ct.tracking_status = 'running'
    ),
    'campaigns_checked_today', (
      select count(*) from public.campaign_members cm
      join public.campaign_tracking ct on ct.campaign_id = cm.campaign_id
      where cm.tester_id = uid and cm.status in ('accepted','opted_in','active')
        and ct.tracking_status = 'running'
        and exists (
          select 1 from public.campaign_daily_checkins dc
          where dc.campaign_id = cm.campaign_id and dc.tester_id = uid
            and dc.checkin_date = (now() at time zone 'utc')::date
        )
    ),
    'pending_tasks', (
      select count(*) from public.campaign_tasks t
      join public.campaign_members cm on cm.campaign_id = t.campaign_id
      join public.campaign_tracking ct on ct.campaign_id = cm.campaign_id
      where cm.tester_id = uid and cm.status in ('accepted','opted_in','active')
        and ct.tracking_status = 'running' and t.is_required = true
        and not exists (
          select 1 from public.task_completions tc
          where tc.task_id = t.id and tc.tester_id = uid
            and tc.status in ('submitted','approved')
        )
    )
  ) into result;

  return result;
end;
$fn$;
revoke all on function private.betalink_daily_dashboard() from public, anon;
grant execute on function private.betalink_daily_dashboard() to authenticated;

create or replace function public.betalink_daily_dashboard()
returns jsonb
language sql
security invoker
set search_path = public, private, pg_temp
as $fn$
  select private.betalink_daily_dashboard();
$fn$;
revoke all on function public.betalink_daily_dashboard() from public, anon;
grant execute on function public.betalink_daily_dashboard() to authenticated;

-- Prevent overlapping global attendance runs. Per-member processed dates above
-- remain the final idempotency guard if a campaign is processed directly.
create or replace function public.betalink_process_all_attendance()
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $fn$
declare
  campaigns integer;
  groups integer;
begin
  if current_user not in ('postgres','service_role','supabase_admin') then
    raise exception 'Sistem yetkisi gerekli.';
  end if;
  if not pg_try_advisory_xact_lock(hashtext('betalink-daily-attendance')) then
    return jsonb_build_object('skipped', true, 'reason', 'Attendance processing is already running.');
  end if;
  campaigns := public.betalink_process_all_campaign_attendance();
  groups := public.betalink_process_all_group_attendance();
  return jsonb_build_object('campaigns_checked', campaigns, 'group_members_checked', groups, 'skipped', false);
end;
$fn$;
revoke all on function public.betalink_process_all_attendance() from public, anon, authenticated;

-- Include completed tester-group participation in the self-only reliability profile.
create or replace view public.betalink_tester_reliability
with (security_invoker = true, security_barrier = true)
as
select
  p.user_id,
  p.display_name,
  (
    (select count(*) from public.campaign_members cm
      where cm.tester_id = p.user_id
        and cm.status in ('completed','active','opted_in','accepted','dropped'))
    +
    (select count(*) from public.group_members gm
      where gm.user_id = p.user_id and gm.member_role = 'member'
        and gm.status in ('approved','removed'))
  )::integer as tests_joined,
  (
    (select count(*) from public.campaign_members cm
      where cm.tester_id = p.user_id and cm.status = 'completed')
    +
    (select count(*) from public.group_members gm
      join public.tester_groups tg on tg.id = gm.group_id
      where gm.user_id = p.user_id and gm.member_role = 'member'
        and gm.status = 'approved' and tg.tracking_status = 'completed')
  )::integer as tests_completed,
  (select count(*) from public.campaign_members cm
    where cm.tester_id = p.user_id and cm.status = 'dropped')::integer as tests_dropped,
  (
    (select count(*) from public.campaign_daily_checkins dc where dc.tester_id = p.user_id)
    +
    (select count(*) from public.group_daily_checkins gd where gd.user_id = p.user_id)
  )::integer as daily_checkins,
  (select coalesce(sum(re.points),0) from public.reputation_events re
    where re.user_id = p.user_id)::integer as reputation_points,
  (
    (select coalesce(sum(cm.missed_days),0) from public.campaign_members cm where cm.tester_id = p.user_id)
    +
    (select coalesce(sum(gm.missed_days),0) from public.group_members gm
      where gm.user_id = p.user_id and gm.member_role = 'member')
  )::integer as missed_days
from public.profiles p
where p.user_id = (select auth.uid());

revoke all privileges on public.betalink_tester_reliability from anon, authenticated;
grant select on public.betalink_tester_reliability to authenticated;

create or replace function private.betalink_tester_reliability_for_campaign(p_campaign_id uuid, p_tester_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = public, auth, pg_temp
as $fn$
declare
  actor uuid := auth.uid();
  owner_id uuid;
  result jsonb;
begin
  if actor is null then raise exception 'Oturum gerekli.'; end if;
  select developer_id into owner_id from public.campaigns where id = p_campaign_id;
  if owner_id is distinct from actor then raise exception 'Bu kampanyayı görüntüleme yetkin yok.'; end if;
  if not exists (
    select 1 from public.campaign_members
    where campaign_id = p_campaign_id and tester_id = p_tester_id
  ) then raise exception 'Tester bu kampanyaya başvurmamış.'; end if;

  select jsonb_build_object(
    'tests_joined', (
      (select count(*) from public.campaign_members cm
        where cm.tester_id = p_tester_id
          and cm.status in ('completed','active','opted_in','accepted','dropped'))
      +
      (select count(*) from public.group_members gm
        where gm.user_id = p_tester_id and gm.member_role = 'member'
          and gm.status in ('approved','removed'))
    ),
    'tests_completed', (
      (select count(*) from public.campaign_members cm
        where cm.tester_id = p_tester_id and cm.status = 'completed')
      +
      (select count(*) from public.group_members gm
        join public.tester_groups tg on tg.id = gm.group_id
        where gm.user_id = p_tester_id and gm.member_role = 'member'
          and gm.status = 'approved' and tg.tracking_status = 'completed')
    ),
    'tests_dropped', (
      select count(*) from public.campaign_members cm
      where cm.tester_id = p_tester_id and cm.status = 'dropped'
    ),
    'daily_checkins', (
      (select count(*) from public.campaign_daily_checkins where tester_id = p_tester_id)
      +
      (select count(*) from public.group_daily_checkins where user_id = p_tester_id)
    ),
    'missed_days', (
      (select coalesce(sum(cm.missed_days),0) from public.campaign_members cm where cm.tester_id = p_tester_id)
      +
      (select coalesce(sum(gm.missed_days),0) from public.group_members gm
        where gm.user_id = p_tester_id and gm.member_role = 'member')
    ),
    'reputation_points', (
      select coalesce(sum(re.points),0) from public.reputation_events re where re.user_id = p_tester_id
    )
  ) into result;
  return result;
end;
$fn$;
revoke all on function private.betalink_tester_reliability_for_campaign(uuid, uuid) from public, anon;
grant execute on function private.betalink_tester_reliability_for_campaign(uuid, uuid) to authenticated;

create or replace function public.betalink_tester_reliability_for_campaign(p_campaign_id uuid, p_tester_id uuid)
returns jsonb
language sql
security invoker
set search_path = public, private, pg_temp
as $fn$
  select private.betalink_tester_reliability_for_campaign(p_campaign_id, p_tester_id);
$fn$;
revoke all on function public.betalink_tester_reliability_for_campaign(uuid, uuid) from public, anon;
grant execute on function public.betalink_tester_reliability_for_campaign(uuid, uuid) to authenticated;

-- Keep public tester profiles consistent with the group-aware private reliability view.
create or replace function private.betalink_public_user_profile(p_user_id uuid)
returns table (
  user_id uuid,
  display_name text,
  bio text,
  avatar_url text,
  reputation_points integer,
  beta_points integer,
  tests_joined integer,
  tests_completed integer,
  tests_dropped integer,
  daily_checkins integer,
  missed_days integer,
  attendance_percent integer,
  same_group boolean
)
language sql
stable
security definer
set search_path = ''
as $function$
  select
    p.user_id,
    p.display_name,
    p.bio,
    p.avatar_url,
    coalesce((select sum(re.points)::integer from public.reputation_events re where re.user_id = p.user_id), 0),
    coalesce((select bw.balance from public.betalink_wallets bw where bw.user_id = p.user_id), 0),
    (
      select count(*)::integer from public.campaign_members cm
      where cm.tester_id = p.user_id and cm.status in ('accepted','opted_in','active','completed','dropped')
    ) + (
      select count(*)::integer from public.group_members gm
      where gm.user_id = p.user_id and gm.member_role = 'member' and gm.status in ('approved','removed')
    ),
    (
      select count(*)::integer from public.campaign_members cm
      where cm.tester_id = p.user_id and cm.status = 'completed'
    ) + (
      select count(*)::integer from public.group_members gm
      join public.tester_groups tg on tg.id = gm.group_id
      where gm.user_id = p.user_id and gm.member_role = 'member'
        and gm.status = 'approved' and tg.tracking_status = 'completed'
    ),
    (
      select count(*)::integer from public.campaign_members cm
      where cm.tester_id = p.user_id and cm.status = 'dropped'
    ) + (
      select count(*)::integer from public.group_members gm
      where gm.user_id = p.user_id and gm.member_role = 'member' and gm.status = 'removed'
    ),
    (
      select count(*)::integer from public.campaign_daily_checkins dc where dc.tester_id = p.user_id
    ) + (
      select count(*)::integer from public.group_daily_checkins gd where gd.user_id = p.user_id
    ),
    coalesce((select sum(cm.missed_days)::integer from public.campaign_members cm where cm.tester_id = p.user_id), 0)
      + coalesce((select sum(gm.missed_days)::integer from public.group_members gm
          where gm.user_id = p.user_id and gm.member_role = 'member'), 0),
    case
      when (
        (select count(*) from public.campaign_daily_checkins dc where dc.tester_id = p.user_id)
        + (select count(*) from public.group_daily_checkins gd where gd.user_id = p.user_id)
        + coalesce((select sum(cm.missed_days) from public.campaign_members cm where cm.tester_id = p.user_id), 0)
        + coalesce((select sum(gm.missed_days) from public.group_members gm
            where gm.user_id = p.user_id and gm.member_role = 'member'), 0)
      ) = 0 then 0
      else round(
        100.0 * (
          (select count(*) from public.campaign_daily_checkins dc where dc.tester_id = p.user_id)
          + (select count(*) from public.group_daily_checkins gd where gd.user_id = p.user_id)
        )::numeric / greatest(1, (
          (select count(*) from public.campaign_daily_checkins dc where dc.tester_id = p.user_id)
          + (select count(*) from public.group_daily_checkins gd where gd.user_id = p.user_id)
          + coalesce((select sum(cm.missed_days) from public.campaign_members cm where cm.tester_id = p.user_id), 0)
          + coalesce((select sum(gm.missed_days) from public.group_members gm
              where gm.user_id = p.user_id and gm.member_role = 'member'), 0)
        ))
      )::integer
    end,
    exists (
      select 1
      from public.group_members mine
      join public.group_members other_member on other_member.group_id = mine.group_id
      where mine.user_id = (select auth.uid())
        and other_member.user_id = p.user_id
        and mine.status = 'approved'
        and other_member.status = 'approved'
    )
  from public.profiles p
  where p.user_id = p_user_id
    and (select auth.uid()) is not null
    and p.user_id <> (select auth.uid())
    and not exists (
      select 1 from public.blocked_users b
      where (b.blocker_id = (select auth.uid()) and b.blocked_id = p.user_id)
         or (b.blocker_id = p.user_id and b.blocked_id = (select auth.uid()))
    );
$function$;

revoke all on function private.betalink_public_user_profile(uuid) from public, anon;
grant execute on function private.betalink_public_user_profile(uuid) to authenticated;

-- Keep tester submission notes separate from the developer's requested corrections.
alter table public.task_completions
  add column if not exists review_notes text not null default '';
grant update (review_notes) on public.task_completions to authenticated;
