-- Allow separate release and featured alerts for the same title.
alter table public.viewer_notifications drop constraint if exists viewer_notifications_user_movie_key;
alter table public.viewer_notifications add constraint viewer_notifications_user_movie_type_key unique (user_id, movie_id, notification_type);
create or replace function public.notify_viewers_of_published_movie()
returns trigger language plpgsql security definer set search_path = '' as $$
declare v_type text; v_title text; v_body text;
begin
  if new.is_published is distinct from true or new.moderation_status is distinct from 'approved' then return new; end if;
  if tg_op = 'INSERT' or old.is_published is distinct from true or old.moderation_status is distinct from 'approved' then
    v_type := case when new.is_featured is true then 'featured' else 'new_release' end;
    v_title := case when v_type = 'featured' then 'Featured on OAFLIX: ' || new.title else 'New on OAFLIX: ' || new.title end;
    v_body := case when v_type = 'featured' then 'A featured title is ready to watch.' else 'A new title is now available to watch.' end;
    insert into public.viewer_notifications (user_id, movie_id, title, body, notification_type)
    select p.user_id, new.id, v_title, v_body, v_type from public.profiles p where p.user_id is not null
    on conflict (user_id, movie_id, notification_type) do nothing;
  elsif new.is_featured is true and old.is_featured is distinct from true then
    insert into public.viewer_notifications (user_id, movie_id, title, body, notification_type)
    select p.user_id, new.id, 'Featured on OAFLIX: ' || new.title, 'A featured title is ready to watch.', 'featured'
    from public.profiles p where p.user_id is not null
    on conflict (user_id, movie_id, notification_type) do nothing;
  end if;
  return new;
end;
$$;
drop trigger if exists viewer_new_release_notification on public.movies;
create trigger viewer_new_release_notification after insert or update of is_published, moderation_status, is_featured on public.movies
for each row execute function public.notify_viewers_of_published_movie();
revoke all on function public.notify_viewers_of_published_movie() from public, anon, authenticated;
