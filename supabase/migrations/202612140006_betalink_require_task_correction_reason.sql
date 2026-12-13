-- Enforce actionable correction feedback in the database, not only in the Android UI.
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

  if new.status = 'needs_changes'
     and char_length(btrim(coalesce(new.review_notes, ''))) < 5 then
    raise exception 'Düzeltme isteği için en az 5 karakterlik açıklama gerekli.';
  end if;

  return new;
end;
$fn$;
