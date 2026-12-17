-- Admin-selected series may appear in the Viewer featured carousel before publication.
-- The Android client requests only promotional metadata for this query, never video or episode paths.
create policy "Admin-featured series are visible before publication"
on public.movies
for select
to authenticated
using (is_featured = true and content_type = 'series');

-- Allow signed-in viewers to load only the poster/backdrop objects of explicitly featured series.
create policy "OAFLIX viewers read featured series artwork"
on storage.objects
for select
to authenticated
using (
  bucket_id = 'oaflix-media'
  and exists (
    select 1
    from public.movies m
    where m.is_featured is true
      and m.content_type = 'series'
      and (m.poster_path = objects.name or m.backdrop_path = objects.name)
  )
);
