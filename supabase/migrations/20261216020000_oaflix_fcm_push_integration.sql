create extension if not exists pg_net with schema extensions;
create extension if not exists pg_cron with schema pg_catalog;

create table if not exists public.push_device_tokens (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  app_id text not null check (app_id in ('viewer', 'studio')),
  fcm_token text not null,
  platform text not null default 'android' check (platform = 'android'),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint push_device_tokens_app_token_key unique (app_id, fcm_token)
);
create index if not exists push_device_tokens_user_app_idx on public.push_device_tokens(user_id, app_id);
alter table public.push_device_tokens enable row level security;
revoke all on public.push_device_tokens from anon;
grant select, insert, update, delete on public.push_device_tokens to authenticated;
grant all on public.push_device_tokens to service_role;
drop policy if exists "Users read their own push tokens" on public.push_device_tokens;
create policy "Users read their own push tokens" on public.push_device_tokens for select to authenticated using ((select auth.uid()) = user_id);
drop policy if exists "Users register their own push tokens" on public.push_device_tokens;
create policy "Users register their own push tokens" on public.push_device_tokens for insert to authenticated with check ((select auth.uid()) = user_id);
drop policy if exists "Users update their own push tokens" on public.push_device_tokens;
create policy "Users update their own push tokens" on public.push_device_tokens for update to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
drop policy if exists "Users remove their own push tokens" on public.push_device_tokens;
create policy "Users remove their own push tokens" on public.push_device_tokens for delete to authenticated using ((select auth.uid()) = user_id);

create table if not exists public.push_notification_preferences (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  app_id text not null check (app_id in ('viewer', 'studio')),
  category text not null,
  enabled boolean not null default true,
  updated_at timestamptz not null default now(),
  constraint push_notification_preferences_user_app_category_key unique(user_id, app_id, category)
);
alter table public.push_notification_preferences enable row level security;
revoke all on public.push_notification_preferences from anon;
grant select, insert, update, delete on public.push_notification_preferences to authenticated;
grant all on public.push_notification_preferences to service_role;
drop policy if exists "Users manage their own push preferences" on public.push_notification_preferences;
create policy "Users manage their own push preferences" on public.push_notification_preferences for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);

create table if not exists public.push_notification_outbox (
  id uuid primary key default gen_random_uuid(),
  app_id text not null check (app_id in ('viewer', 'studio')),
  source_notification_id uuid not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  notification_type text not null,
  title text not null,
  body text not null default '',
  movie_id uuid,
  entity_type text,
  entity_id text,
  target_tab text,
  scheduled_for timestamptz not null default now(),
  status text not null default 'pending' check (status in ('pending','queued','processing','sent','skipped','failed')),
  attempts integer not null default 0,
  last_error text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  dispatched_at timestamptz,
  constraint push_notification_outbox_source_key unique(app_id, source_notification_id)
);
create index if not exists push_notification_outbox_due_idx on public.push_notification_outbox(status, scheduled_for, created_at);
alter table public.push_notification_outbox enable row level security;
revoke all on public.push_notification_outbox from anon, authenticated;
grant all on public.push_notification_outbox to service_role;

create or replace function public.enqueue_viewer_fcm_notification()
returns trigger language plpgsql security definer set search_path = '' as $$
declare v_release_at timestamptz;
begin
  select m.release_date into v_release_at from public.movies m where m.id = new.movie_id;
  insert into public.push_notification_outbox
    (app_id, source_notification_id, user_id, notification_type, title, body, movie_id, entity_type, entity_id, scheduled_for)
  values
    ('viewer', new.id, new.user_id, new.notification_type, new.title, new.body, new.movie_id,
     coalesce(new.entity_type, 'movie'), coalesce(new.entity_id, new.movie_id::text),
     greatest(coalesce(v_release_at, now()), now()))
  on conflict (app_id, source_notification_id) do nothing;
  return new;
end;
$$;

create or replace function public.enqueue_studio_fcm_notification()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
  insert into public.push_notification_outbox
    (app_id, source_notification_id, user_id, notification_type, title, body, entity_type, entity_id, target_tab, scheduled_for)
  values
    ('studio', new.id, new.user_id, new.notification_type, new.title, new.body, new.entity_type, new.entity_id, new.target_tab, now())
  on conflict (app_id, source_notification_id) do nothing;
  return new;
end;
$$;

drop trigger if exists viewer_notifications_fcm_enqueue on public.viewer_notifications;
create trigger viewer_notifications_fcm_enqueue after insert on public.viewer_notifications for each row execute function public.enqueue_viewer_fcm_notification();
drop trigger if exists studio_notifications_fcm_enqueue on public.studio_notifications;
create trigger studio_notifications_fcm_enqueue after insert on public.studio_notifications for each row execute function public.enqueue_studio_fcm_notification();
revoke all on function public.enqueue_viewer_fcm_notification() from public, anon, authenticated;
revoke all on function public.enqueue_studio_fcm_notification() from public, anon, authenticated;

create or replace function public.dispatch_oaflix_push_queue()
returns integer language plpgsql security definer set search_path = '' as $$
declare
  v_url text;
  v_secret text;
  v_job record;
  v_count integer := 0;
begin
  select s.decrypted_secret into v_url from vault.decrypted_secrets s where s.name = 'oaflix_supabase_url' limit 1;
  select s.decrypted_secret into v_secret from vault.decrypted_secrets s where s.name = 'oaflix_push_webhook_secret' limit 1;
  if coalesce(v_url, '') = '' or coalesce(v_secret, '') = '' then return 0; end if;

  for v_job in
    update public.push_notification_outbox q
       set status = 'queued', attempts = q.attempts + 1, updated_at = now()
     where q.id in (
       select due.id from public.push_notification_outbox due
       where due.status = 'pending' and due.scheduled_for <= now()
       order by due.created_at limit 100 for update skip locked
     )
    returning q.id
  loop
    perform net.http_post(
      url := rtrim(v_url, '/') || '/functions/v1/oaflix-send-push',
      body := jsonb_build_object('queue_id', v_job.id),
      headers := jsonb_build_object('Content-Type', 'application/json', 'x-oaflix-push-secret', v_secret),
      timeout_milliseconds := 5000
    );
    v_count := v_count + 1;
  end loop;
  return v_count;
end;
$$;
revoke all on function public.dispatch_oaflix_push_queue() from public, anon, authenticated;
grant execute on function public.dispatch_oaflix_push_queue() to postgres, service_role;

do $$
begin
  if not exists (select 1 from cron.job where jobname = 'oaflix-push-dispatch') then
    perform cron.schedule('oaflix-push-dispatch', '* * * * *', 'select public.dispatch_oaflix_push_queue();');
  end if;
end;
$$;
