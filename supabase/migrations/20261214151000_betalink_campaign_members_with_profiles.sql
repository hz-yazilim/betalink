-- Owner-scoped lookup of real campaign tester names.
-- The privileged implementation stays in the non-exposed private schema.
create or replace function private.betalink_campaign_members_with_profiles(p_campaign_id uuid)
returns table (
  id uuid,
  tester_id uuid,
  status text,
  joined_at timestamptz,
  display_name text
)
language plpgsql
stable
security definer
set search_path = ''
as $function$
begin
  if (select auth.uid()) is null then
    raise exception 'Oturum gerekli.';
  end if;

  if not exists (
    select 1
    from public.campaigns c
    where c.id = p_campaign_id
      and c.developer_id = (select auth.uid())
  ) then
    raise exception 'Bu kampanyanın tester kayıtlarını görüntüleme yetkin yok.';
  end if;

  return query
  select
    cm.id,
    cm.tester_id,
    cm.status,
    cm.joined_at,
    coalesce(nullif(trim(p.display_name), ''), '') as display_name
  from public.campaign_members cm
  left join public.profiles p on p.user_id = cm.tester_id
  where cm.campaign_id = p_campaign_id
  order by cm.joined_at asc;
end;
$function$;

revoke all on function private.betalink_campaign_members_with_profiles(uuid) from public, anon, authenticated;
grant execute on function private.betalink_campaign_members_with_profiles(uuid) to authenticated;

create or replace function public.betalink_campaign_members_with_profiles(p_campaign_id uuid)
returns table (
  id uuid,
  tester_id uuid,
  status text,
  joined_at timestamptz,
  display_name text
)
language sql
stable
security invoker
set search_path = ''
as $function$
  select * from private.betalink_campaign_members_with_profiles(p_campaign_id);
$function$;

revoke all on function public.betalink_campaign_members_with_profiles(uuid) from public, anon;
grant execute on function public.betalink_campaign_members_with_profiles(uuid) to authenticated;
