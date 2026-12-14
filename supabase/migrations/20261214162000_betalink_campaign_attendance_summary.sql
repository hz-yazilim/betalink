create or replace function private.betalink_campaign_attendance_summary(p_campaign_id uuid)
returns table(processed_date date, eligible_count integer, checked_in_count integer, missing_count integer)
language plpgsql stable security definer set search_path = ''
as $function$
declare v_actor uuid := auth.uid(); v_owner uuid; v_date date := ((pg_catalog.now() at time zone 'utc')::date - 1);
begin
  select c.developer_id into v_owner from public.campaigns c where c.id = p_campaign_id;
  if v_owner is null then raise exception 'Kampanya bulunamadı.'; end if;
  if v_actor is null or v_owner <> v_actor then raise exception 'Bu kampanyanın devamsızlık verilerini görüntüleme yetkin yok.'; end if;
  return query
  select v_date, count(*)::integer,
    count(*) filter (where exists (select 1 from public.campaign_daily_checkins dc where dc.campaign_id = cm.campaign_id and dc.tester_id = cm.tester_id and dc.checkin_date = v_date))::integer,
    count(*) filter (where not exists (select 1 from public.campaign_daily_checkins dc where dc.campaign_id = cm.campaign_id and dc.tester_id = cm.tester_id and dc.checkin_date = v_date))::integer
  from public.campaign_members cm
  where cm.campaign_id = p_campaign_id and cm.status in ('active','opted_in','accepted') and not cm.is_backup;
end;
$function$;
create or replace function public.betalink_campaign_attendance_summary(p_campaign_id uuid)
returns table(processed_date date, eligible_count integer, checked_in_count integer, missing_count integer)
language sql stable set search_path = ''
as $function$ select * from private.betalink_campaign_attendance_summary(p_campaign_id); $function$;
revoke all on function private.betalink_campaign_attendance_summary(uuid) from public, anon, authenticated;
grant execute on function private.betalink_campaign_attendance_summary(uuid) to authenticated;
revoke all on function public.betalink_campaign_attendance_summary(uuid) from public, anon;
grant execute on function public.betalink_campaign_attendance_summary(uuid) to authenticated;