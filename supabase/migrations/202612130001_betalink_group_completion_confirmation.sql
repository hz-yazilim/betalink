-- Each approved member can acknowledge completion of each finished group test.
-- This is separate from scheduled group completion/reward and cannot complete early.
create table if not exists public.group_test_completion_confirmations (
    id uuid primary key default gen_random_uuid(),
    group_id uuid not null references public.tester_groups(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    confirmed_at timestamptz not null default now(),
    constraint group_test_completion_confirmations_once unique (group_id, user_id)
);

alter table public.group_test_completion_confirmations enable row level security;
revoke all on public.group_test_completion_confirmations from anon, authenticated;
grant select on public.group_test_completion_confirmations to authenticated;

drop policy if exists group_test_completion_confirmations_read_self on public.group_test_completion_confirmations;
create policy group_test_completion_confirmations_read_self
on public.group_test_completion_confirmations
for select to authenticated
using (user_id = (select auth.uid()));

create or replace function private.betalink_group_confirm_test_completed(p_group_id uuid)
returns boolean
language plpgsql
security definer
set search_path = public, auth, pg_temp
as $fn$
declare
    uid uuid := auth.uid();
    inserted_count integer;
begin
    if uid is null then raise exception 'Oturum gerekli.'; end if;
    if not exists (
        select 1 from public.tester_groups tg
        where tg.id = p_group_id and tg.tracking_status = 'completed' and tg.completed_at is not null
    ) then raise exception 'Bu grubun 14 günlük test süreci henüz tamamlanmadı.'; end if;
    if not exists (
        select 1 from public.group_members gm
        where gm.group_id = p_group_id and gm.user_id = uid and gm.member_role = 'member' and gm.status = 'approved'
    ) then raise exception 'Bu grubun onaylı üyesi değilsin.'; end if;
    insert into public.group_test_completion_confirmations(group_id, user_id)
    values (p_group_id, uid)
    on conflict (group_id, user_id) do nothing;
    get diagnostics inserted_count = row_count;
    return inserted_count = 1;
end;
$fn$;

revoke all on function private.betalink_group_confirm_test_completed(uuid) from public, anon;
grant execute on function private.betalink_group_confirm_test_completed(uuid) to authenticated;

create or replace function public.betalink_group_confirm_test_completed(p_group_id uuid)
returns boolean
language sql
security invoker
set search_path = public, private, pg_temp
as $fn$
    select private.betalink_group_confirm_test_completed(p_group_id);
$fn$;
revoke all on function public.betalink_group_confirm_test_completed(uuid) from public, anon;
grant execute on function public.betalink_group_confirm_test_completed(uuid) to authenticated;

create or replace function private.betalink_group_completion_confirmed(p_group_id uuid)
returns boolean
language sql
stable
security definer
set search_path = public, auth, pg_temp
as $fn$
    select exists (
        select 1 from public.group_test_completion_confirmations c
        where c.group_id = p_group_id and c.user_id = auth.uid()
    );
$fn$;
revoke all on function private.betalink_group_completion_confirmed(uuid) from public, anon, authenticated;
create or replace function private.betalink_group_is_completion_confirmed(p_group_id uuid)
returns boolean
language sql
stable
security definer
set search_path = public, auth, pg_temp
as $fn$
    select exists (
        select 1 from public.group_test_completion_confirmations c
        where c.group_id = p_group_id and c.user_id = auth.uid()
    );
$fn$;
revoke all on function private.betalink_group_is_completion_confirmed(uuid) from public, anon;
grant execute on function private.betalink_group_is_completion_confirmed(uuid) to authenticated;

create or replace function public.betalink_group_is_completion_confirmed(p_group_id uuid)
returns boolean
language sql
security invoker
set search_path = public, private, pg_temp
as $fn$
    select private.betalink_group_is_completion_confirmed(p_group_id);
$fn$;
revoke all on function public.betalink_group_is_completion_confirmed(uuid) from public, anon;
grant execute on function public.betalink_group_is_completion_confirmed(uuid) to authenticated;