-- Delete every user's read notifications six hours after it was read.
-- Unread notifications are retained until the user opens the notification center.
create index if not exists notifications_read_at_cleanup_idx
  on public.notifications (read_at)
  where read_at is not null;

do $$
declare
  existing_job_id bigint;
begin
  select jobid into existing_job_id
  from cron.job
  where jobname = 'betalink-delete-read-notifications-after-six-hours'
  limit 1;

  if existing_job_id is not null then
    perform cron.unschedule(existing_job_id);
  end if;

  perform cron.schedule(
    'betalink-delete-read-notifications-after-six-hours',
    '* * * * *',
    $job$
      delete from public.notifications
      where read_at is not null
        and read_at < now() - interval '6 hours';
    $job$
  );
end
$$;
