-- Reproduit le strict minimum de Supabase pour jouer la migration sur un Postgres nu : rôles,
-- schéma `auth`, `auth.uid()` et publication Realtime. Inutile sur un vrai projet Supabase, où
-- tout cela existe déjà.
--
-- Aucun droit par défaut : un projet Supabase récent n'en accorde pas aux rôles de l'API, ni sur
-- les nouveaux schémas ni sur les nouvelles tables. Chaque schéma et chaque table doivent
-- recevoir leurs GRANT dans la migration, sinon les tests échouent comme l'application.
--
-- Les schémas `public` et `cartouche` reçoivent chacun un objet témoin (`temoin`, publié en
-- Realtime) : le banc compare leur catalogue, celui de `auth` et la publication avant et après la
-- migration pour prouver qu'elle n'y touche pas (ils appartiennent à Pellicule et à Cartouche).

create role anon nologin;
create role authenticated nologin;
create role supabase_auth_admin nologin;

create schema auth;
create table auth.users (id uuid primary key default gen_random_uuid(), email text);

create function auth.uid() returns uuid
language sql stable
as $$
    select nullif(current_setting('request.jwt.claims', true)::jsonb ->> 'sub', '')::uuid
$$;

grant usage on schema public, auth to anon, authenticated;
grant execute on function auth.uid() to anon, authenticated;
grant select on auth.users to authenticated;

create table public.temoin (id integer primary key);
grant select on public.temoin to authenticated;

create schema cartouche;
create table cartouche.temoin (id integer primary key);
grant usage on schema cartouche to authenticated;
grant select on cartouche.temoin to authenticated;

create publication supabase_realtime;
alter publication supabase_realtime add table public.temoin, cartouche.temoin;
