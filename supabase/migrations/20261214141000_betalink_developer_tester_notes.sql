create table if not exists public.campaign_tester_notes (
  id uuid primary key default gen_random_uuid(),
  campaign_id uuid not null references public.campaigns(id) on delete cascade,
  tester_id uuid not null references auth.users(id) on delete cascade,
  created_by uuid not null default auth.uid() references auth.users(id) on delete cascade,
  note text not null check (char_length(trim(note)) between 1 and 1000),
  created_at timestamptz not null default now()
);

create index if not exists campaign_tester_notes_owner_lookup_idx
  on public.campaign_tester_notes(campaign_id, tester_id, created_at desc);

alter table public.campaign_tester_notes enable row level security;

drop policy if exists campaign_tester_notes_developer_read on public.campaign_tester_notes;
create policy campaign_tester_notes_developer_read
  on public.campaign_tester_notes for select to authenticated
  using (
    created_by = (select auth.uid())
    and exists (
      select 1 from public.campaigns c
      where c.id = campaign_id and c.developer_id = (select auth.uid())
    )
  );

drop policy if exists campaign_tester_notes_developer_insert on public.campaign_tester_notes;
create policy campaign_tester_notes_developer_insert
  on public.campaign_tester_notes for insert to authenticated
  with check (
    created_by = (select auth.uid())
    and exists (
      select 1 from public.campaigns c
      where c.id = campaign_id and c.developer_id = (select auth.uid())
    )
  );

revoke all on public.campaign_tester_notes from anon, public;
grant select, insert on public.campaign_tester_notes to authenticated;
