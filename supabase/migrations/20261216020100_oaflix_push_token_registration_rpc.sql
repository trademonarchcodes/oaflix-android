create or replace function public.register_push_device_token(p_app_id text, p_fcm_token text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_user_id uuid := auth.uid();
begin
  if v_user_id is null then raise exception 'Authentication is required to register a push device.'; end if;
  if p_app_id not in ('viewer', 'studio') then raise exception 'Unsupported OAFLIX application.'; end if;
  if p_fcm_token is null or length(p_fcm_token) < 20 or length(p_fcm_token) > 4096 then
    raise exception 'Invalid Firebase registration token.';
  end if;
  insert into public.push_device_tokens(user_id, app_id, fcm_token, platform, updated_at)
  values (v_user_id, p_app_id, p_fcm_token, 'android', now())
  on conflict (app_id, fcm_token) do update
    set user_id = excluded.user_id, platform = 'android', updated_at = now();
end;
$$;
revoke all on function public.register_push_device_token(text, text) from public, anon;
grant execute on function public.register_push_device_token(text, text) to authenticated;
