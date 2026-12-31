-- Skills.md database for Supabase (Postgres). Paste into the SQL editor and run.
-- Safe to run again on an existing project after an update.
-- Row level security is what protects the data: the app only holds the public key.

create extension if not exists pgcrypto;

-- ---- The owner: one row, set by hand after the owner first signs in
--   insert into public.owner (id) values ('<the owner user id from Authentication > Users>');
create table if not exists public.owner (id uuid primary key);

create or replace function public.is_owner() returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.owner where id = auth.uid());
$$;

-- ---- Blocked and verified users
create table if not exists public.blocked (
  user_id uuid primary key,
  name text not null default '' check (char_length(name) <= 100),
  created_at timestamptz not null default now()
);

create table if not exists public.verified (
  user_id uuid primary key,
  name text not null default '' check (char_length(name) <= 100)
);

create or replace function public.is_blocked(uid uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.blocked where user_id = uid);
$$;

-- ---- The three lists share one table: skills, prompts and mcp
create table if not exists public.posts (
  id uuid primary key default gen_random_uuid(),
  section text not null check (section in ('skills', 'prompts', 'mcp')),
  author_id uuid not null default auth.uid(),
  author_name text not null check (char_length(author_name) between 1 and 100),
  title text not null check (char_length(title) between 1 and 80),
  description text not null check (char_length(description) between 1 and 4000),
  like_count integer not null default 0 check (like_count >= 0),
  pinned boolean not null default false,
  featured boolean not null default false,
  hidden boolean not null default false,
  edited boolean not null default false,
  created_at timestamptz not null default now()
);
create index if not exists posts_section_created on public.posts (section, created_at desc);
create index if not exists posts_author on public.posts (author_id);

alter table public.posts add column if not exists comment_count integer not null default 0;

-- Tags: up to 5 short words per post. The stamp trigger below cleans them before they are stored.
alter table public.posts add column if not exists tags text[] not null default '{}';
alter table public.posts drop constraint if exists posts_tags_check;
alter table public.posts add constraint posts_tags_check check (cardinality(tags) <= 5);
create index if not exists posts_tags on public.posts using gin (tags);

create table if not exists public.likes (
  post_id uuid not null references public.posts (id) on delete cascade,
  user_id uuid not null default auth.uid(),
  created_at timestamptz not null default now(),
  primary key (post_id, user_id)
);

-- The counter moves only through this trigger, so nobody can fake likes.
create or replace function public.count_like() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if tg_op = 'INSERT' then
    update public.posts set like_count = like_count + 1 where id = new.post_id;
    return new;
  else
    update public.posts set like_count = greatest(like_count - 1, 0) where id = old.post_id;
    return old;
  end if;
end $$;
drop trigger if exists likes_count on public.likes;
create trigger likes_count after insert or delete on public.likes
  for each row execute function public.count_like();

create table if not exists public.comments (
  id uuid primary key default gen_random_uuid(),
  post_id uuid not null references public.posts (id) on delete cascade,
  author_id uuid not null default auth.uid(),
  author_name text not null check (char_length(author_name) between 1 and 100),
  text text not null check (char_length(text) between 1 and 1000),
  created_at timestamptz not null default now()
);
create index if not exists comments_post on public.comments (post_id, created_at);

-- Comment counter, so the lists need no extra request per post.
create or replace function public.count_comment() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if tg_op = 'INSERT' then
    update public.posts set comment_count = comment_count + 1 where id = new.post_id;
    return new;
  else
    update public.posts set comment_count = greatest(comment_count - 1, 0) where id = old.post_id;
    return old;
  end if;
end $$;
drop trigger if exists comments_count on public.comments;
create trigger comments_count after insert or delete on public.comments
  for each row execute function public.count_comment();
update public.posts p set comment_count = (select count(*) from public.comments c where c.post_id = p.id);

-- ---- Private to each user: profile and saved items
create table if not exists public.profiles (
  user_id uuid primary key default auth.uid(),
  name text not null default '' check (char_length(name) <= 50),
  bio text not null default '' check (char_length(bio) <= 200)
);

create table if not exists public.saved (
  user_id uuid not null default auth.uid(),
  section text not null check (section in ('skills', 'prompts', 'mcp')),
  item_id text not null,
  title text not null check (char_length(title) between 1 and 80),
  description text not null check (char_length(description) between 1 and 4000),
  author text not null default '' check (char_length(author) <= 100),
  created_at timestamptz not null default now(),
  primary key (user_id, section, item_id)
);

-- ---- Reports and the announcement banner
create table if not exists public.reports (
  id uuid primary key default gen_random_uuid(),
  section text not null check (section in ('skills', 'prompts', 'mcp')),
  post_id text not null check (char_length(post_id) <= 100),
  title text not null check (char_length(title) between 1 and 80),
  reporter_id uuid not null default auth.uid(),
  reason text not null check (char_length(reason) between 1 and 200),
  created_at timestamptz not null default now()
);

create table if not exists public.announcement (
  id integer primary key check (id = 1),
  text text not null default '' check (char_length(text) <= 200),
  updated_at timestamptz not null default now(),
  expires_at timestamptz
);
insert into public.announcement (id) values (1) on conflict do nothing;

-- ---- The server, not the app, decides the date and the author name. It also limits how fast one person can write.
create or replace function public.stamp_new_row() returns trigger
language plpgsql security definer set search_path = public, auth as $$
declare
  meta jsonb;
  chosen text;
  handle text;
begin
  -- Rows added by hand in the SQL editor have no signed-in user and are left alone.
  if auth.uid() is null then return new; end if;
  new.author_id := auth.uid();
  new.created_at := now();

  -- Tags: lowercase letters, digits and dashes, up to 20 characters each, no repeats, at most 5, in the order given.
  if tg_table_name = 'posts' then
    new.tags := coalesce((
      select array_agg(t order by first_at) from (
        select t, min(o) as first_at from (
          select left(regexp_replace(lower(x), '[^a-z0-9-]', '', 'g'), 20) as t, o
          from unnest(new.tags) with ordinality as u(x, o)
        ) cleaned
        where t <> ''
        group by t
        order by min(o)
        limit 5
      ) kept
    ), '{}');
  end if;

  -- One at a time per user, so parallel requests cannot slip past the limit.
  perform pg_advisory_xact_lock(hashtext(auth.uid()::text));
  if not public.is_owner() then
    if tg_table_name = 'posts' and (select count(*) from public.posts
        where author_id = auth.uid() and created_at > now() - interval '1 day') >= 10 then
      raise exception 'You can publish 10 posts a day. Try again later.';
    end if;
    if tg_table_name = 'comments' and (select count(*) from public.comments
        where author_id = auth.uid() and created_at > now() - interval '1 hour') >= 30 then
      raise exception 'Too many comments. Try again later.';
    end if;
  end if;

  select raw_user_meta_data into meta from auth.users where id = auth.uid();
  handle := coalesce(nullif(meta->>'user_name', ''), nullif(meta->>'preferred_username', ''), 'User');
  chosen := coalesce(
    (select nullif(trim(name), '') from public.profiles where user_id = auth.uid()),
    nullif(meta->>'full_name', ''), nullif(meta->>'name', ''), handle);
  -- Nobody else may use the owner's name.
  if not public.is_owner() and exists (
      select 1 from public.owner o join auth.users u on u.id = o.id
      left join public.profiles p on p.user_id = o.id
      where lower(trim(chosen)) in (lower(p.name), lower(u.raw_user_meta_data->>'full_name'),
        lower(u.raw_user_meta_data->>'name'), lower(u.raw_user_meta_data->>'user_name'))) then
    chosen := handle;
  end if;
  new.author_name := left(chosen, 100);
  return new;
end $$;
drop trigger if exists posts_stamp on public.posts;
create trigger posts_stamp before insert on public.posts
  for each row execute function public.stamp_new_row();
drop trigger if exists comments_stamp on public.comments;
create trigger comments_stamp before insert on public.comments
  for each row execute function public.stamp_new_row();

-- ---- Row level security
alter table public.owner enable row level security;
alter table public.blocked enable row level security;
alter table public.verified enable row level security;
alter table public.posts enable row level security;
alter table public.likes enable row level security;
alter table public.comments enable row level security;
alter table public.profiles enable row level security;
alter table public.saved enable row level security;
alter table public.reports enable row level security;
alter table public.announcement enable row level security;

drop policy if exists owner_read on public.owner;
create policy owner_read on public.owner for select using (true);

drop policy if exists verified_read on public.verified;
drop policy if exists verified_write on public.verified;
create policy verified_read on public.verified for select using (true);
create policy verified_write on public.verified for all using (public.is_owner()) with check (public.is_owner());

drop policy if exists blocked_read on public.blocked;
drop policy if exists blocked_write on public.blocked;
create policy blocked_read on public.blocked for select using (public.is_owner() or user_id = auth.uid());
create policy blocked_write on public.blocked for all
  using (public.is_owner())
  with check (public.is_owner() and not exists (select 1 from public.owner o where o.id = user_id));

drop policy if exists posts_read on public.posts;
drop policy if exists posts_insert on public.posts;
drop policy if exists posts_delete on public.posts;
create policy posts_read on public.posts for select
  using (not hidden or public.is_owner() or author_id = auth.uid());
create policy posts_insert on public.posts for insert to authenticated
  with check (
    author_id = auth.uid() and not public.is_blocked(auth.uid())
    and like_count = 0 and comment_count = 0 and not pinned and not featured and not hidden and not edited
  );
create policy posts_delete on public.posts for delete to authenticated
  using (author_id = auth.uid() or public.is_owner());
-- No update policy: only the functions below change a post, and likes go through the trigger.

drop policy if exists likes_read on public.likes;
drop policy if exists likes_insert on public.likes;
drop policy if exists likes_delete on public.likes;
create policy likes_read on public.likes for select using (true);
create policy likes_insert on public.likes for insert to authenticated
  with check (
    user_id = auth.uid() and not public.is_blocked(auth.uid())
    and not exists (select 1 from public.posts p where p.id = post_id and p.author_id = auth.uid())
  );
create policy likes_delete on public.likes for delete to authenticated using (user_id = auth.uid());

drop policy if exists comments_read on public.comments;
drop policy if exists comments_insert on public.comments;
drop policy if exists comments_delete on public.comments;
create policy comments_read on public.comments for select using (true);
create policy comments_insert on public.comments for insert to authenticated
  with check (author_id = auth.uid() and not public.is_blocked(auth.uid()));
create policy comments_delete on public.comments for delete to authenticated
  using (author_id = auth.uid() or public.is_owner());

drop policy if exists profiles_own on public.profiles;
create policy profiles_own on public.profiles for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

drop policy if exists saved_own on public.saved;
create policy saved_own on public.saved for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

drop policy if exists reports_insert on public.reports;
drop policy if exists reports_owner on public.reports;
create policy reports_insert on public.reports for insert to authenticated
  with check (reporter_id = auth.uid() and not public.is_blocked(auth.uid()));
create policy reports_owner on public.reports for select using (public.is_owner());
drop policy if exists reports_owner_delete on public.reports;
create policy reports_owner_delete on public.reports for delete using (public.is_owner());

drop policy if exists announcement_read on public.announcement;
create policy announcement_read on public.announcement for select using (true);

-- ---- Functions the app calls
create or replace function public.set_post_flag(p_id uuid, p_field text, p_value boolean)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_owner() then raise exception 'Not allowed' using errcode = '42501'; end if;
  if p_field not in ('pinned', 'featured', 'hidden') then raise exception 'Unknown field'; end if;
  execute format('update public.posts set %I = $1 where id = $2', p_field) using p_value, p_id;
end $$;

create or replace function public.owner_edit_post(p_id uuid, p_title text, p_description text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_owner() then raise exception 'Not allowed' using errcode = '42501'; end if;
  update public.posts set title = p_title, description = p_description, edited = true where id = p_id;
end $$;

create or replace function public.set_announcement(p_text text, p_expires timestamptz)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_owner() then raise exception 'Not allowed' using errcode = '42501'; end if;
  update public.announcement set text = p_text, expires_at = p_expires, updated_at = now() where id = 1;
end $$;

-- The top 50 authors. Points: 10 per post and 2 per like.
create or replace function public.leaderboard()
returns table (uid uuid, name text, posts integer, likes bigint)
language sql stable security definer set search_path = public as $$
  select author_id,
         (array_agg(author_name order by created_at desc))[1],
         count(*)::integer,
         coalesce(sum(like_count), 0)::bigint
  from public.posts
  where not hidden
  group by author_id
  order by (count(*) * 10 + coalesce(sum(like_count), 0) * 2) desc
  limit 50;
$$;

-- Removes the caller's posts, saved items and profile, then the sign-in itself.
create or replace function public.delete_my_account()
returns void language plpgsql security definer set search_path = public, auth as $$
declare uid uuid := auth.uid();
begin
  if uid is null then raise exception 'Not signed in' using errcode = '42501'; end if;
  if exists (select 1 from public.owner where id = uid) then
    raise exception 'The owner account cannot be deleted from the app';
  end if;
  -- Otherwise a blocked person could delete the account and sign in again as a new one.
  if public.is_blocked(uid) then
    raise exception 'A blocked account cannot be deleted from the app. Contact the owner.';
  end if;
  delete from public.posts where author_id = uid;
  delete from public.saved where user_id = uid;
  delete from public.profiles where user_id = uid;
  delete from public.verified where user_id = uid;
  delete from auth.users where id = uid;
end $$;

-- ---- Who may call what
grant usage on schema public to anon, authenticated;
grant select on public.posts, public.likes, public.comments, public.verified,
                public.announcement, public.owner to anon, authenticated;
grant select, insert, update, delete on public.posts, public.likes, public.comments,
  public.profiles, public.saved, public.reports, public.blocked, public.verified to authenticated;
grant select on public.reports to authenticated;
grant execute on function public.is_owner() to anon, authenticated;
grant execute on function public.leaderboard() to anon, authenticated;
grant execute on function public.set_post_flag(uuid, text, boolean) to authenticated;
grant execute on function public.owner_edit_post(uuid, text, text) to authenticated;
grant execute on function public.set_announcement(text, timestamptz) to authenticated;
grant execute on function public.delete_my_account() to authenticated;
grant execute on function public.is_blocked(uuid) to anon, authenticated;
