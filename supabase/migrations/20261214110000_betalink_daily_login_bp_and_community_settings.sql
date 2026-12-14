-- Daily login BP is granted once per UTC calendar day by a server-side idempotent RPC.
-- The public WhatsApp link is readable by signed-in app users; only the owner admin edge function can change it.
alter table public.betalink_wallet_ledger
  drop constraint if exists betalink_wallet_ledger_entry_type_check;
alter table public.betalink_wallet_ledger
  add constraint betalink_wallet_ledger_entry_type_check
  check (entry_type = any (array[
    'test_reward','campaign_create','group_create','group_join',
    'admin_adjustment','group_test_reward','daily_login_reward'
  ]));

create table if not exists public.betalink_daily_login_claims (
  user_id uuid not null references auth.users(id) on delete cascade,
  reward_date date not null,
  amount integer not null default 5 check (amount = 5),
  created_at timestamptz not null default now(),
  primary key (user_id, reward_date)
);
alter table public.betalink_daily_login_claims enable row level security;
revoke all on public.betalink_daily_login_claims from anon, authenticated;
grant all on public.betalink_daily_login_claims to service_role;

create table if not exists public.betalink_app_settings (
  setting_key text primary key,
  setting_value text not null default '',
  updated_at timestamptz not null default now(),
  constraint betalink_app_settings_key_check check (setting_key in ('whatsapp_group_url'))
);
alter table public.betalink_app_settings enable row level security;
revoke all on public.betalink_app_settings from anon, authenticated;
grant select on public.betalink_app_settings to authenticated;
grant all on public.betalink_app_settings to service_role;
drop policy if exists betalink_app_settings_authenticated_read on public.betalink_app_settings;
create policy betalink_app_settings_authenticated_read on public.betalink_app_settings
  for select to authenticated using (true);

insert into public.betalink_app_settings(setting_key, setting_value)
values ('whatsapp_group_url', 'https://chat.whatsapp.com/JbTTMRfJFSN3UuNRG9CwRk')
on conflict (setting_key) do nothing;

create or replace function public.betalink_claim_daily_login_reward()
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $function$
declare
  v_user_id uuid := auth.uid();
  v_today date := (now() at time zone 'utc')::date;
  v_inserted uuid;
  v_balance integer;
  v_amount integer := 5;
begin
  if v_user_id is null then
    raise exception 'Authentication required' using errcode = '28000';
  end if;

  insert into public.betalink_daily_login_claims(user_id, reward_date, amount)
  values (v_user_id, v_today, v_amount)
  on conflict (user_id, reward_date) do nothing
  returning user_id into v_inserted;

  if v_inserted is not null then
    insert into public.betalink_wallets(user_id, balance, lifetime_earned)
    values (v_user_id, v_amount, v_amount)
    on conflict (user_id) do update
      set balance = public.betalink_wallets.balance + excluded.balance,
          lifetime_earned = public.betalink_wallets.lifetime_earned + excluded.lifetime_earned,
          updated_at = now();

    insert into public.betalink_wallet_ledger(user_id, amount, entry_type, description)
    values (v_user_id, v_amount, 'daily_login_reward', 'Günlük uygulama giriş ödülü');
  end if;

  select balance into v_balance
  from public.betalink_wallets where user_id = v_user_id;

  return jsonb_build_object(
    'claimed', v_inserted is not null,
    'amount', case when v_inserted is not null then v_amount else 0 end,
    'balance', coalesce(v_balance, 0),
    'reward_date', v_today
  );
end;
$function$;

revoke all on function public.betalink_claim_daily_login_reward() from public, anon;
grant execute on function public.betalink_claim_daily_login_reward() to authenticated;
