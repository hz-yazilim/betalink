-- Keep campaign conversations and admin broadcast announcements for 24 hours.
-- Cleanup runs every minute; only announcement notifications are affected.
create index if not exists notifications_announcement_created_cleanup_idx
  on public.notifications (created_at)
  where notification_type = 'announcement';

do $$
declare
  existing_job_id bigint;
begin
  select jobid into existing_job_id
  from cron.job
  where jobname = 'betalink-delete-expired-campaign-messages'
  limit 1;

  if existing_job_id is not null then
    perform cron.unschedule(existing_job_id);
  end if;

  perform cron.schedule(
    'betalink-delete-expired-campaign-messages',
    '* * * * *',
    $job$
      delete from public.campaign_messages
      where created_at < now() - interval '24 hours';
    $job$
  );

  select jobid into existing_job_id
  from cron.job
  where jobname = 'betalink-delete-expired-announcement-notifications'
  limit 1;

  if existing_job_id is not null then
    perform cron.unschedule(existing_job_id);
  end if;

  perform cron.schedule(
    'betalink-delete-expired-announcement-notifications',
    '* * * * *',
    $job$
      delete from public.notifications
      where notification_type = 'announcement'
        and created_at < now() - interval '24 hours';
    $job$
  );
end
$$;
