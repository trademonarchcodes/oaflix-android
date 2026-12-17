-- Explicitly featured movies and series remain visible before publication/release.
drop policy if exists "Admin-featured series are visible before publication" on public.movies;
create policy "Admin-featured titles are visible before publication"
on public.movies for select to authenticated
using (is_featured = true and content_type in ('movie','series'));

drop policy if exists "OAFLIX viewers read featured series artwork" on storage.objects;
create policy "OAFLIX viewers read featured title artwork"
on storage.objects for select to authenticated
using (
  bucket_id = 'oaflix-media'
  and exists (
    select 1 from public.movies m
    where m.is_featured is true
      and m.content_type in ('movie','series')
      and (m.poster_path = objects.name or m.backdrop_path = objects.name)
  )
);
