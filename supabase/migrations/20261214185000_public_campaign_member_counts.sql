create or replace function private.betalink_public_campaign_member_counts()
returns table(campaign_id uuid, member_count integer)
language sql stable security definer set search_path = ''
as $function$
  select c.id,
    count(cm.id)::integer
  from public.campaigns c
  left join public.campaign_members cm
    on cm.campaign_id = c.id
   and cm.status in ('applied','accepted','waitlisted','opted_in','active','completed')
  where c.status = 'open'
  group by c.id;
$function$;

create or replace function public.betalink_public_campaign_member_counts()
returns table(campaign_id uuid, member_count integer)
language sql stable security invoker set search_path = ''
as $function$
  select * from private.betalink_public_campaign_member_counts();
$function$;

revoke all on function private.betalink_public_campaign_member_counts() from public, anon, authenticated;
grant execute on function private.betalink_public_campaign_member_counts() to anon, authenticated;
revoke all on function public.betalink_public_campaign_member_counts() from public;
grant execute on function public.betalink_public_campaign_member_counts() to anon, authenticated;