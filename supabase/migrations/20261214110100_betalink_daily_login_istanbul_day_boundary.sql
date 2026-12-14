-- Align daily login reward reset with the primary Turkish user timezone.
create or replace function public.betalink_claim_daily_login_reward()
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $function$
declare
  v_user_id uuid := auth.uid();
  v_today date := (now() at time zone 'Europe/Istanbul')::date;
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
