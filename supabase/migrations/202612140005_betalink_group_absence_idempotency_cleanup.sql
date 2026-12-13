-- Reuse the existing last_absence_check_date field for group membership idempotency.
-- The two last_attendance_processed_date columns were introduced by the previous
-- hardening migration but campaign processing already uses last_absence_check_date.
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
    select tg.id
    from public.tester_groups tg
    where tg.tracking_status = 'running'
    order by tg.id
    for update skip locked
  loop
    for m in
      select gm.id, gm.user_id, gm.missed_days,
        exists (
          select 1 from public.group_daily_checkins dc
          where dc.group_id = gm.group_id and dc.user_id = gm.user_id
            and dc.checkin_date = v_yesterday
        ) as checked_yesterday
      from public.group_members gm
      where gm.group_id = g.id
        and gm.status = 'approved'
        and gm.member_role = 'member'
        and gm.last_absence_check_date is distinct from v_yesterday
      order by gm.id
      for update of gm skip locked
    loop
      if m.checked_yesterday then
        update public.group_members
        set missed_days = 0, last_absence_check_date = v_yesterday
        where id = m.id;
      else
        update public.group_members
        set missed_days = missed_days + 1,
            last_absence_check_date = v_yesterday
        where id = m.id;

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
            update public.group_members
            set status = 'approved', missed_days = 0, last_absence_check_date = v_yesterday
            where id = b.id;

            insert into public.notifications(recipient_id, notification_type, title, body)
            values (b.user_id, 'group_backup_promotion', 'Grup yedek listesinden çağrıldın',
              'Boşalan grup kontenjanına alındın. Grup testine katılabilirsin.');
          end if;
        end if;
      end if;
      n := n + 1;
    end loop;
  end loop;
  return n;
end;
$fn$;

revoke all on function public.betalink_process_all_group_attendance() from public, anon, authenticated;

alter table public.campaign_members drop column if exists last_attendance_processed_date;
alter table public.group_members drop column if exists last_attendance_processed_date;
