-- Admin-selected series may appear in the Viewer featured carousel before publication.
-- The Android client requests only promotional metadata for this query, never video or episode paths.
create policy "Admin-featured series are visible before publication"
on public.movies
for select
to authenticated
using (is_featured = true and content_type = 'series');
