create or replace function private.betalink_public_campaign_member_stats()
returns table(campaign_id uuid, participant_count integer, application_count integer)
language sql stable security definer set search_path=''
as $function$
 select c.id,
   count(cm.id) filter(where cm.status in ('accepted','opted_in','active','completed'))::integer,
   count(cm.id) filter(where cm.status in ('applied','waitlisted'))::integer
 from public.campaigns c
 left join public.campaign_members cm on cm.campaign_id=c.id
 where c.status='open'
 group by c.id;
$function$;
create or replace function public.betalink_public_campaign_member_stats()
returns table(campaign_id uuid, participant_count integer, application_count integer)
language sql stable security invoker set search_path=''
as $function$ select * from private.betalink_public_campaign_member_stats(); $function$;
revoke all on function private.betalink_public_campaign_member_stats() from public,anon;
grant execute on function private.betalink_public_campaign_member_stats() to authenticated;
revoke all on function public.betalink_public_campaign_member_stats() from public,anon;
grant execute on function public.betalink_public_campaign_member_stats() to authenticated;