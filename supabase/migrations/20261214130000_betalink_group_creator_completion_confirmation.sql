-- Allow the group owner to acknowledge the completed test as well as approved testers.
-- This does not let the owner finish a running test early; the group must already be completed.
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
    if uid is null then
        raise exception 'Oturum gerekli.';
    end if;

    if not exists (
        select 1
        from public.tester_groups tg
        where tg.id = p_group_id
          and tg.tracking_status = 'completed'
          and tg.completed_at is not null
          and (
              tg.created_by = uid
              or exists (
                  select 1
                  from public.group_members gm
                  where gm.group_id = tg.id
                    and gm.user_id = uid
                    and gm.member_role = 'member'
                    and gm.status = 'approved'
              )
          )
    ) then
        raise exception 'Bu grubun tamamlanmış test sürecini onaylama yetkin yok veya test henüz tamamlanmadı.';
    end if;

    insert into public.group_test_completion_confirmations(group_id, user_id)
    values (p_group_id, uid)
    on conflict (group_id, user_id) do nothing;

    get diagnostics inserted_count = row_count;
    return inserted_count = 1;
end;
$fn$;

revoke all on function private.betalink_group_confirm_test_completed(uuid) from public, anon;
grant execute on function private.betalink_group_confirm_test_completed(uuid) to authenticated;
