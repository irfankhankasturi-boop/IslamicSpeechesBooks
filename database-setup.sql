-- IslamicSpeechesBooks: initial database schema
-- Run this entire file in Supabase SQL Editor.
-- Public users can read published catalogue entries and PDF objects.
-- Only users listed in public.app_admins can manage content and upload PDFs.

create table if not exists public.app_admins (
  user_id uuid primary key references auth.users(id) on delete cascade,
  created_at timestamptz not null default now()
);

create table if not exists public.library_items (
  id uuid primary key default gen_random_uuid(),
  item_type text not null check (item_type in ('speech','book')),
  title text not null,
  islamic_month text,
  storage_path text not null unique,
  description text,
  is_published boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint speech_month_rule check (
    (item_type = 'speech') or (item_type = 'book' and islamic_month is null)
  )
);

create index if not exists library_items_type_idx on public.library_items(item_type);
create index if not exists library_items_month_idx on public.library_items(islamic_month);
create index if not exists library_items_published_idx on public.library_items(is_published);

create or replace function public.is_library_admin()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.app_admins a where a.user_id = auth.uid()
  );
$$;

revoke all on function public.is_library_admin() from public;
grant execute on function public.is_library_admin() to anon, authenticated;

-- SQL privileges are separate from RLS policies; grant table access explicitly.
grant usage on schema public to anon, authenticated;
grant select on public.library_items to anon, authenticated;
grant insert, update, delete on public.library_items to authenticated;
grant select on public.app_admins to authenticated;

alter table public.app_admins enable row level security;
alter table public.library_items enable row level security;

drop policy if exists "Admins can view admin list" on public.app_admins;
create policy "Admins can view admin list"
on public.app_admins for select to authenticated
using (public.is_library_admin());

drop policy if exists "Public can read published library items" on public.library_items;
create policy "Public can read published library items"
on public.library_items for select to anon, authenticated
using (is_published = true or public.is_library_admin());

drop policy if exists "Admins can insert library items" on public.library_items;
create policy "Admins can insert library items"
on public.library_items for insert to authenticated
with check (public.is_library_admin());

drop policy if exists "Admins can update library items" on public.library_items;
create policy "Admins can update library items"
on public.library_items for update to authenticated
using (public.is_library_admin())
with check (public.is_library_admin());

drop policy if exists "Admins can delete library items" on public.library_items;
create policy "Admins can delete library items"
on public.library_items for delete to authenticated
using (public.is_library_admin());

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('library-pdfs', 'library-pdfs', true, 209715200, array['application/pdf'])
on conflict (id) do update
set public = true, file_size_limit = 209715200, allowed_mime_types = array['application/pdf'];

drop policy if exists "Public can read library PDFs" on storage.objects;
create policy "Public can read library PDFs"
on storage.objects for select to anon, authenticated
using (bucket_id = 'library-pdfs');

drop policy if exists "Admins can upload library PDFs" on storage.objects;
create policy "Admins can upload library PDFs"
on storage.objects for insert to authenticated
with check (bucket_id = 'library-pdfs' and public.is_library_admin());

drop policy if exists "Admins can update library PDFs" on storage.objects;
create policy "Admins can update library PDFs"
on storage.objects for update to authenticated
using (bucket_id = 'library-pdfs' and public.is_library_admin())
with check (bucket_id = 'library-pdfs' and public.is_library_admin());

drop policy if exists "Admins can delete library PDFs" on storage.objects;
create policy "Admins can delete library PDFs"
on storage.objects for delete to authenticated
using (bucket_id = 'library-pdfs' and public.is_library_admin());

-- After creating your admin login, copy its user UUID from Authentication > Users
-- and run this once (replace the placeholder):
-- insert into public.app_admins (user_id) values ('YOUR-AUTH-USER-UUID');
