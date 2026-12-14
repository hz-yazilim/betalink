create index if not exists group_test_completion_confirmations_user_id_idx on public.group_test_completion_confirmations(user_id);
create or replace function private.betalink_group_management_snapshot(p_group_id uuid)
returns jsonb language plpgsql security definer set search_path to 'public','auth','pg_temp'
as $function$
declare uid uuid:=auth.uid(); g public.tester_groups%rowtype; result jsonb;
begin
 if uid is null then raise exception 'Oturum gerekli.'; end if;
 select * into g from public.tester_groups where id=p_group_id;
 if not found then raise exception 'Grup bulunamadı.'; end if;
 if g.created_by<>uid then raise exception 'Bu grubun yönetim paneline erişim yetkin yok.'; end if;
 select jsonb_build_object(
  'group_id',g.id,'tracking_status',g.tracking_status,'required_members',g.required_members,'required_days',g.required_days,'started_at',g.started_at,'completed_at',g.completed_at,
  'approved_members',(select count(*) from public.group_members gm where gm.group_id=p_group_id and gm.member_role='member' and gm.status='approved'),
  'pending_members',(select count(*) from public.group_members gm where gm.group_id=p_group_id and gm.member_role='member' and gm.status='pending'),
  'checked_in_today',(select count(*) from public.group_members gm where gm.group_id=p_group_id and gm.member_role='member' and gm.status='approved' and exists(select 1 from public.group_daily_checkins dc where dc.group_id=gm.group_id and dc.user_id=gm.user_id and dc.checkin_date=(now() at time zone 'utc')::date)),
  'completion_confirmed_count',(select count(*) from public.group_members gm join public.group_test_completion_confirmations cc on cc.group_id=gm.group_id and cc.user_id=gm.user_id where gm.group_id=p_group_id and gm.member_role='member' and gm.status='approved'),
  'members',coalesce((
   select jsonb_agg(jsonb_build_object(
    'user_id',gm.user_id,
    'display_name',coalesce(nullif(p.display_name,''),'Betalink kullanıcısı'),
    'status',gm.status,
    'missed_days',gm.missed_days,
    'joined_at',gm.joined_at,
    'checked_in_today',exists(select 1 from public.group_daily_checkins dc where dc.group_id=gm.group_id and dc.user_id=gm.user_id and dc.checkin_date=(now() at time zone 'utc')::date),
    'last_checkin',(select max(dc.checkin_date) from public.group_daily_checkins dc where dc.group_id=gm.group_id and dc.user_id=gm.user_id),
    'completion_confirmed',exists(select 1 from public.group_test_completion_confirmations cc where cc.group_id=gm.group_id and cc.user_id=gm.user_id)
   ) order by case gm.status when 'approved' then 0 when 'pending' then 1 else 2 end,gm.joined_at)
   from public.group_members gm left join public.profiles p on p.user_id=gm.user_id
   where gm.group_id=p_group_id and gm.member_role='member'
     and gm.status in ('approved','pending','removed')
  ),'[]'::jsonb)
 ) into result;
 return result;
end;$function$;
comment on function private.betalink_group_management_snapshot(uuid) is 'Returns creator-only group management data including approved, pending and removed tester history.';