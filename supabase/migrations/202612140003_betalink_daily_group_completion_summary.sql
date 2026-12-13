-- Surface completed group tests awaiting the signed-in tester's acknowledgement.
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
    'pending_group_completions', (
      select count(*) from public.group_members gm
      join public.tester_groups tg on tg.id = gm.group_id
      where gm.user_id = uid and gm.member_role = 'member'
        and gm.status = 'approved' and tg.tracking_status = 'completed'
        and not exists (
          select 1 from public.group_test_completion_confirmations cc
          where cc.group_id = gm.group_id and cc.user_id = uid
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
