create or replace function private.betalink_campaign_tester_devices(p_campaign_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = public, auth, pg_temp
as $$
declare
  uid uuid := auth.uid();
  result jsonb;
begin
  if uid is null then raise exception 'Oturum gerekli.'; end if;
  if not exists (
    select 1 from public.campaigns c
    where c.id = p_campaign_id and c.developer_id = uid
  ) then
    raise exception 'Bu kampanyanın tester cihazlarını görüntüleme yetkin yok.';
  end if;

  select coalesce(
    jsonb_agg(
      jsonb_build_object(
        'tester_id', cm.tester_id,
        'device_model', coalesce(nullif(trim(tp.device_model), ''), '')
      )
    ),
    '[]'::jsonb
  )
  into result
  from public.campaign_members cm
  left join public.tester_profiles tp on tp.user_id = cm.tester_id
  where cm.campaign_id = p_campaign_id;

  return result;
end;
$$;

revoke all on function private.betalink_campaign_tester_devices(uuid) from public, anon;
grant execute on function private.betalink_campaign_tester_devices(uuid) to authenticated;

create or replace function public.betalink_campaign_tester_devices(p_campaign_id uuid)
returns jsonb
language sql
security invoker
set search_path = public, private, pg_temp
as $$
  select private.betalink_campaign_tester_devices(p_campaign_id);
$$;

revoke all on function public.betalink_campaign_tester_devices(uuid) from public, anon;
grant execute on function public.betalink_campaign_tester_devices(uuid) to authenticated;
