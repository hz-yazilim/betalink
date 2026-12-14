do $$
declare
  definition text;
begin
  select pg_get_functiondef('private.betalink_process_due_group_rewards()'::regprocedure)
    into definition;
  definition := replace(
    definition,
    '15 testerlik grup testi 14 günlük süreci tamamladı',
    'En az 12 testerli grup testi 14 günlük süreci tamamladı'
  );
  execute definition;
end;
$$;
