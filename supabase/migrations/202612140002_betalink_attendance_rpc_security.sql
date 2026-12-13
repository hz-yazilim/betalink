-- Keep the authenticated attendance RPC invoker-safe at the public API boundary.
-- The private SECURITY DEFINER implementation retains its owner check and row locks.
alter function public.betalink_process_campaign_attendance(uuid) set schema private;

revoke all on function private.betalink_process_campaign_attendance(uuid) from public, anon;
grant execute on function private.betalink_process_campaign_attendance(uuid) to authenticated;

create or replace function public.betalink_process_campaign_attendance(p_campaign_id uuid)
returns jsonb
language sql
security invoker
set search_path = public, private, pg_temp
as $fn$
  select private.betalink_process_campaign_attendance(p_campaign_id);
$fn$;

revoke all on function public.betalink_process_campaign_attendance(uuid) from public, anon;
grant execute on function public.betalink_process_campaign_attendance(uuid) to authenticated;
