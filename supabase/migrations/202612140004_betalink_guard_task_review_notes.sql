-- A tester may resubmit their own task, but cannot forge or overwrite the developer's correction note.
create or replace function private.betalink_guard_task_review_notes()
returns trigger
language plpgsql
security invoker
set search_path = public, auth, pg_temp
as $fn$
begin
  if auth.uid() is not null and auth.uid() = old.tester_id then
    new.review_notes := '';
  end if;
  return new;
end;
$fn$;

revoke all on function private.betalink_guard_task_review_notes() from public, anon, authenticated;
drop trigger if exists guard_betalink_task_review_notes on public.task_completions;
create trigger guard_betalink_task_review_notes
before update on public.task_completions
for each row execute function private.betalink_guard_task_review_notes();
