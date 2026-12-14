# OAFLIX Catalogue Publishing — Stage 4

This document describes the catalogue contract consumed by the native OAFLIX Viewer. It is a publishing checklist, not an admin interface. The Viewer remains a separate viewer-only application.

## What the Viewer reads

The Android app requests approved, published rows from the Supabase `public.movies` table. The current client selects:

- `id`, `title`, `synopsis`
- `poster_url`, `poster_path`
- `video_url`, `video_path`
- `release_date`, `backdrop_url`
- `genres`, `director`, `producer`
- `runtime_minutes`, `content_rating`, `cast_names`
- `is_featured`, `trailer_path`
- Publication filters: `is_published = true` and `moderation_status = approved`

Keep these column names and data types compatible with the existing database. Do not rename or remove fields without updating and testing the Android client in the same change.

## Artwork and media storage

The app currently signs private media from the Supabase Storage bucket named `oaflix-media`.

- `poster_path`: poster object path in that bucket.
- `video_path`: full movie file object path.
- `trailer_path`: trailer file object path.
- `poster_url`: optional externally hosted poster URL when no storage path is supplied.
- `backdrop_url`: optional externally hosted backdrop URL.

Use storage object paths, not public bucket URLs, for private assets. Never place service-role or secret keys in the Android app. The app uses its publishable key and the signed-in viewer's access token.

## Publishing checklist

Before a title is made visible:

1. Confirm you own the film or have documented permission to distribute it.
2. Confirm the poster, backdrop, trailer, subtitles (if any), and audio/video files are cleared for use.
3. Upload the assets to the private `oaflix-media` bucket.
4. Populate the metadata fields above with accurate values.
5. Verify the movie has `is_published = true` and `moderation_status = approved`.
6. Check the release date; future-dated titles are intentionally not made playable before their release date.
7. Sign in with a normal viewer account and verify poster, detail metadata, trailer, playback, and download behavior.

## Viewer behavior

- Only approved and published rows are loaded.
- Search matches title, synopsis, director, and cast.
- Genre filters are generated from published catalogue metadata.
- The Discover screen can refresh the catalogue without signing out.
- A trailer is a separate preview action; it is not treated as the full movie.
- The My List, watch progress, history, and download features remain viewer-account features.

## Important scope boundary

Do not add catalogue upload, moderation, or Creator/Admin controls to the Viewer app. Those belong in the separate OAFLIX Creator/Admin application planned as a distinct product.
