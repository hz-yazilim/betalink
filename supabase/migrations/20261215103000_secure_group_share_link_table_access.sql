create index if not exists group_share_links_created_by_idx on public.group_share_links(created_by);
drop policy if exists group_share_links_deny_direct_access on public.group_share_links;
create policy group_share_links_deny_direct_access
on public.group_share_links for all to anon, authenticated
using (false) with check (false);
