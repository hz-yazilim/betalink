-- One-time 50 BP starter credit (enough for one test campaign) for newly
-- confirmed accounts, plus revocable share links for tester groups.
create or replace function public.handle_new_betalink_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  created_wallet_user_id uuid;
begin
  if new.email_confirmed_at is not null then
    insert into public.profiles(user_id,display_name,country_code)
    values(
      new.id,
      coalesce(nullif(new.raw_user_meta_data ->> 'display_name',''),split_part(new.email,'@',1)),
      'TR'
    )
    on conflict(user_id) do nothing;

    insert into public.betalink_wallets(user_id,balance,lifetime_earned)
    values(new.id,50,50)
    on conflict(user_id) do nothing
    returning user_id into created_wallet_user_id;

    if created_wallet_user_id is not null then
      insert into public.betalink_wallet_ledger(user_id,amount,entry_type,description)
      values(new.id,50,'admin_adjustment','Hoş geldin ödülü: İlk test oluşturma hakkı (50 BP)');
    end if;
  end if;
  return new;
end;
$function$;

create table if not exists public.group_share_links (
  id uuid primary key default gen_random_uuid(),
  group_id uuid not null references public.tester_groups(id) on delete cascade,
  created_by uuid not null references auth.users(id) on delete cascade,
  token text not null unique default replace(gen_random_uuid()::text,'-',''),
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);
create unique index if not exists group_share_links_one_active_per_group
  on public.group_share_links(group_id) where is_active;
create index if not exists group_share_links_token_active_idx
  on public.group_share_links(token) where is_active;
alter table public.group_share_links enable row level security;
revoke all on public.group_share_links from anon, authenticated;

create or replace function private.betalink_create_group_share_link(p_group_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $function$
declare
  uid uuid := auth.uid();
  share_token text;
begin
  if uid is null then raise exception 'Oturum gerekli.'; end if;
  if not exists(select 1 from public.tester_groups g where g.id=p_group_id and g.created_by=uid) then
    raise exception 'Yalnızca kendi grubun için davet bağlantısı oluşturabilirsin.';
  end if;
  select token into share_token from public.group_share_links
    where group_id=p_group_id and created_by=uid and is_active
    limit 1;
  if share_token is not null then return share_token; end if;
  insert into public.group_share_links(group_id,created_by)
    values(p_group_id,uid) returning token into share_token;
  return share_token;
end;
$function$;

create or replace function private.betalink_revoke_group_share_link(p_group_id uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $function$
declare uid uuid := auth.uid(); changed integer;
begin
  if uid is null then raise exception 'Oturum gerekli.'; end if;
  update public.group_share_links set is_active=false
    where group_id=p_group_id and created_by=uid and is_active;
  get diagnostics changed = row_count;
  if changed=0 and not exists(select 1 from public.tester_groups g where g.id=p_group_id and g.created_by=uid) then
    raise exception 'Yalnızca kendi grubunun bağlantısını iptal edebilirsin.';
  end if;
  return changed>0;
end;
$function$;

create or replace function private.betalink_get_group_share_preview(p_token text)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $function$
declare result jsonb;
begin
  if p_token is null or p_token !~ '^[a-f0-9]{32}$' then raise exception 'Davet bağlantısı geçersiz.'; end if;
  select jsonb_build_object(
    'group_id',g.id,
    'name',g.name,
    'description',g.description,
    'is_private',g.is_private,
    'approved_members',(select count(*)::integer from public.group_members gm where gm.group_id=g.id and gm.status='approved'),
    'pending_members',(select count(*)::integer from public.group_members gm where gm.group_id=g.id and gm.status='pending')
  ) into result
  from public.group_share_links l
  join public.tester_groups g on g.id=l.group_id
  where l.token=p_token and l.is_active;
  if result is null then raise exception 'Bu davet bağlantısı iptal edilmiş veya geçerliliğini yitirmiş.'; end if;
  return result;
end;
$function$;

create or replace function private.betalink_join_group_by_share_token(p_token text)
returns text
language plpgsql
security definer
set search_path = ''
as $function$
declare
  uid uuid := auth.uid();
  group_uuid uuid;
  grp public.tester_groups%rowtype;
  wallet public.betalink_wallets%rowtype;
begin
  if uid is null then raise exception 'Oturum gerekli.'; end if;
  select l.group_id into group_uuid
    from public.group_share_links l
    where l.token=p_token and l.is_active;
  if group_uuid is null then raise exception 'Bu davet bağlantısı artık geçerli değil.'; end if;
  select * into grp from public.tester_groups where id=group_uuid for update;
  if not found then raise exception 'Grup artık mevcut değil.'; end if;
  if grp.created_by=uid then raise exception 'Kendi grubuna zaten sahipsin.'; end if;
  if exists(select 1 from public.group_members where group_id=group_uuid and user_id=uid and status in ('approved','pending')) then
    raise exception 'Bu gruba zaten katılmışsın.';
  end if;
  if exists(select 1 from public.blocked_users b where
    (b.blocker_id=uid and b.blocked_id=grp.created_by) or
    (b.blocker_id=grp.created_by and b.blocked_id=uid)) then
    raise exception 'Bu gruba şu anda katılamazsın.';
  end if;
  insert into public.betalink_wallets(user_id) values(uid) on conflict(user_id) do nothing;
  select * into wallet from public.betalink_wallets where user_id=uid for update;
  if wallet.balance<5 then
    raise exception 'Gruba katılmak için 5 BP gerekli. Mevcut bakiyen: %',wallet.balance;
  end if;
  insert into public.group_members(group_id,user_id,member_role,status)
    values(group_uuid,uid,'member','approved');
  update public.betalink_wallets set balance=balance-5,updated_at=now() where user_id=uid;
  insert into public.betalink_wallet_ledger(user_id,amount,entry_type,description,group_id)
    values(uid,-5,'group_join','Paylaşılan davet bağlantısıyla gruba katılım',group_uuid);
  return 'approved';
end;
$function$;

create or replace function public.betalink_create_group_share_link(p_group_id uuid)
returns text language sql security invoker set search_path=''
as $function$ select private.betalink_create_group_share_link(p_group_id); $function$;
create or replace function public.betalink_revoke_group_share_link(p_group_id uuid)
returns boolean language sql security invoker set search_path=''
as $function$ select private.betalink_revoke_group_share_link(p_group_id); $function$;
create or replace function public.betalink_get_group_share_preview(p_token text)
returns jsonb language sql stable security invoker set search_path=''
as $function$ select private.betalink_get_group_share_preview(p_token); $function$;
create or replace function public.betalink_join_group_by_share_token(p_token text)
returns text language sql security invoker set search_path=''
as $function$ select private.betalink_join_group_by_share_token(p_token); $function$;

grant usage on schema private to anon, authenticated;
revoke all on function private.betalink_create_group_share_link(uuid) from public,anon;
revoke all on function private.betalink_revoke_group_share_link(uuid) from public,anon;
revoke all on function private.betalink_get_group_share_preview(text) from public;
revoke all on function private.betalink_join_group_by_share_token(text) from public,anon;
grant execute on function private.betalink_create_group_share_link(uuid) to authenticated;
grant execute on function private.betalink_revoke_group_share_link(uuid) to authenticated;
grant execute on function private.betalink_get_group_share_preview(text) to anon,authenticated;
grant execute on function private.betalink_join_group_by_share_token(text) to authenticated;

revoke all on function public.betalink_create_group_share_link(uuid) from public,anon;
revoke all on function public.betalink_revoke_group_share_link(uuid) from public,anon;
revoke all on function public.betalink_get_group_share_preview(text) from public;
revoke all on function public.betalink_join_group_by_share_token(text) from public,anon;
grant execute on function public.betalink_create_group_share_link(uuid) to authenticated;
grant execute on function public.betalink_revoke_group_share_link(uuid) to authenticated;
grant execute on function public.betalink_get_group_share_preview(text) to anon,authenticated;
grant execute on function public.betalink_join_group_by_share_token(text) to authenticated;
