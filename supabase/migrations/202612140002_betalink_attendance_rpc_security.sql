-- The private implementation already has campaign-level advisory locking,
-- last_absence_check_date idempotency, row locks, and owner authorization.
-- Expose only an invoker-safe public wrapper.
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
