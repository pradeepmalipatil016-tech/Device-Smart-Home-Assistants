-- Review in Supabase SQL Editor before applying. This migration is intentionally limited
-- to the unambiguous profile table; no destructive statements are included.
create table if not exists public.user_profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    display_name text,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

-- Create the profile from the authenticated signup transaction. This avoids
-- requiring a client to write a profile with elevated credentials.
create or replace function public.handle_new_user_profile()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    insert into public.user_profiles (id)
    values (new.id)
    on conflict (id) do nothing;
    return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
    after insert on auth.users
    for each row execute procedure public.handle_new_user_profile();

alter table public.user_profiles enable row level security;

drop policy if exists "users can read their own profile" on public.user_profiles;
create policy "users can read their own profile"
    on public.user_profiles for select to authenticated
    using (auth.uid() = id);

drop policy if exists "users can insert their own profile" on public.user_profiles;
create policy "users can insert their own profile"
    on public.user_profiles for insert to authenticated
    with check (auth.uid() = id);

drop policy if exists "users can update their own profile" on public.user_profiles;
create policy "users can update their own profile"
    on public.user_profiles for update to authenticated
    using (auth.uid() = id)
    with check (auth.uid() = id);

drop policy if exists "users can delete their own profile" on public.user_profiles;
create policy "users can delete their own profile"
    on public.user_profiles for delete to authenticated
    using (auth.uid() = id);
