alter table public.betalink_wallet_ledger drop constraint if exists betalink_wallet_ledger_entry_type_check;
alter table public.betalink_wallet_ledger add constraint betalink_wallet_ledger_entry_type_check check (entry_type = any (array['test_reward'::text,'campaign_create'::text,'group_create'::text,'group_join'::text,'admin_adjustment'::text,'group_test_reward'::text]));
create or replace function private.betalink_group_daily_check_in(p_group_id uuid,p_note text default 'Uygulama içi günlük grup testi bildirimi'::text)
returns boolean language plpgsql security definer set search_path to '' as $function$
declare inserted_count integer;
begin
 if auth.uid() is null then raise exception 'Oturum gerekli.'; end if;
 if p_note is not null and pg_catalog.char_length(p_note)>240 then raise exception 'Not en fazla 240 karakter olabilir.'; end if;
 if not exists(select 1 from public.tester_groups tg join public.group_members gm on gm.group_id=tg.id where tg.id=p_group_id and tg.tracking_status='running' and gm.user_id=auth.uid() and gm.status='approved' and gm.member_role='member') then
  raise exception 'Günlük test bildirimi yalnızca devam eden grupların onaylı tester üyeleri tarafından gönderilebilir.';
 end if;
 insert into public.group_daily_checkins(group_id,user_id,note) values(p_group_id,auth.uid(),coalesce(nullif(pg_catalog.btrim(p_note),''),'Günlük test bildirimi')) on conflict(group_id,user_id,checkin_date) do nothing;
 get diagnostics inserted_count=row_count; return inserted_count=1;
end;$function$;
create or replace function private.betalink_group_snapshot(p_group_id uuid)
returns jsonb language plpgsql security definer set search_path to 'public','auth','pg_temp' as $function$
declare uid uuid:=auth.uid(); g public.tester_groups%rowtype; n integer; result jsonb;
begin
 if uid is null then raise exception 'Oturum gerekli.'; end if;
 select * into g from public.tester_groups where id=p_group_id;
 if not found then raise exception 'Grup bulunamadı.'; end if;
 if not exists(select 1 from public.group_members where group_id=p_group_id and user_id=uid and status='approved') then raise exception 'Grup üyesi erişimi gerekli.'; end if;
 select count(*) into n from public.group_members where group_id=p_group_id and status='approved' and member_role='member';
 if g.tracking_status='running' and g.started_at is not null and g.started_at<=now()-make_interval(days=>g.required_days) and n>=g.required_members then
  update public.tester_groups set tracking_status='completed',completed_at=now() where id=p_group_id and tracking_status='running' returning * into g;
  if found then
   insert into public.betalink_wallets(user_id) select user_id from public.group_members where group_id=p_group_id and status='approved' and member_role='member' on conflict(user_id) do nothing;
   with rewarded as (
    insert into public.betalink_wallet_ledger(user_id,amount,entry_type,description,group_id)
    select user_id,25,'group_test_reward','15 testerlik grup testini 14 gün tamamladı',p_group_id
    from public.group_members where group_id=p_group_id and status='approved' and member_role='member'
    on conflict(user_id,group_id,entry_type) where entry_type='group_test_reward' do nothing returning user_id
   )
   update public.betalink_wallets w set balance=w.balance+25,lifetime_earned=w.lifetime_earned+25,completed_support_tests=w.completed_support_tests+1,updated_at=now() from rewarded r where w.user_id=r.user_id;
   insert into public.notifications(recipient_id,notification_type,title,body)
   select user_id,'group_test_completed','Grup testi tamamlandı','Grubunuzun 14 günlük test süreci tamamlandı. 25 BetaPuan hesabına eklendi.'
   from public.group_members where group_id=p_group_id and status='approved' and member_role='member';
  end if;
 end if;
 select jsonb_build_object(
  'id',g.id,'name',g.name,'tracking_status',g.tracking_status,'approved_members',n,'required_members',g.required_members,'required_days',g.required_days,'started_at',g.started_at,'completed_at',g.completed_at,
  'my_email_shared',coalesce((select share_test_email from public.group_members where group_id=p_group_id and user_id=uid),false),
  'my_play_test_email',coalesce((select play_test_email from public.group_members where group_id=p_group_id and user_id=uid),''),
  'elapsed_days',case when g.started_at is null then 0 else least(g.required_days,greatest(0,floor(extract(epoch from(coalesce(g.completed_at,now())-g.started_at))/86400)::integer)) end,
  'test_emails',case when g.tracking_status in('running','completed') then coalesce((select jsonb_agg(jsonb_build_object('display_name',p.display_name,'email',gm.play_test_email) order by gm.joined_at) from public.group_members gm left join public.profiles p on p.user_id=gm.user_id where gm.group_id=p_group_id and gm.status='approved' and gm.member_role='member' and gm.share_test_email=true and gm.play_test_email is not null),'[]'::jsonb) else '[]'::jsonb end
 ) into result;
 return result;
end;$function$;
comment on function private.betalink_group_daily_check_in(uuid,text) is 'Accepts one daily check-in only from an approved tester in a running group.';
comment on function private.betalink_group_snapshot(uuid) is 'Completes and rewards a group only after required duration and full tester capacity are both satisfied.';