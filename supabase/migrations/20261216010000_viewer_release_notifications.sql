create table if not exists public.viewer_notifications (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  movie_id uuid not null references public.movies(id) on delete cascade,
  title text not null,
  body text not null default '',
  notification_type text not null default 'new_release',
  created_at timestamptz not null default now(),
  read_at timestamptz,
  constraint viewer_notifications_user_movie_key unique (user_id, movie_id)
);
create index if not exists viewer_notifications_user_created_idx on public.viewer_notifications (user_id, created_at desc);
alter table public.viewer_notifications enable row level security;
grant select, update on public.viewer_notifications to authenticated;
drop policy if exists "Viewers read their own release notifications" on public.viewer_notifications;
create policy "Viewers read their own release notifications" on public.viewer_notifications for select to authenticated using ((select auth.uid()) = user_id);
drop policy if exists "Viewers mark their own release notifications read" on public.viewer_notifications;
create policy "Viewers mark their own release notifications read" on public.viewer_notifications for update to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create or replace function public.notify_viewers_of_published_movie()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
  if new.is_published is true and new.moderation_status = 'approved'
     and (tg_op = 'INSERT' or old.is_published is distinct from true or old.moderation_status is distinct from 'approved') then
    insert into public.viewer_notifications (user_id, movie_id, title, body, notification_type)
    select p.user_id, new.id, 'New on OAFLIX: ' || new.title, 'A new title is now available to watch.', 'new_release'
    from public.profiles p where p.user_id is not null
    on conflict (user_id, movie_id) do nothing;
  end if;
  return new;
end;
$$;
drop trigger if exists viewer_new_release_notification on public.movies;
create trigger viewer_new_release_notification after insert or update of is_published, moderation_status on public.movies for each row execute function public.notify_viewers_of_published_movie();
revoke all on function public.notify_viewers_of_published_movie() from public, anon, authenticated;