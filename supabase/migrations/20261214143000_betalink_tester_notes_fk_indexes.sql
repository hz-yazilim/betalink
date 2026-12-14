create index if not exists campaign_tester_notes_tester_id_idx
  on public.campaign_tester_notes(tester_id);
create index if not exists campaign_tester_notes_created_by_idx
  on public.campaign_tester_notes(created_by);
