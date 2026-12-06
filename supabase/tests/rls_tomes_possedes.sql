-- Tomes possédés (`feuillet.owned_volume`) : isolation entre comptes, droits, contraintes,
-- cascades. Chaque vérification lève une exception en cas d'écart. Joué après `rls.sql`, avec ses
-- propres comptes.

insert into auth.users (id, email) values
    ('cccccccc-0000-0000-0000-000000000003', 'c@exemple.fr'),
    ('dddddddd-0000-0000-0000-000000000004', 'd@exemple.fr');

create function pg_temp.connecte_comme(uid uuid) returns void
language plpgsql as $$
begin
    perform set_config('request.jwt.claims', json_build_object('sub', uid)::text, true);
    set local role authenticated;
end;
$$;

-- Le refus doit venir de la bonne contrainte : un autre code SQLSTATE ferait passer un test à tort.
--   23502 not null · 23503 clé étrangère · 23505 clé dupliquée · 23514 CHECK · 42501 droit ou RLS
create function pg_temp.refuse(requete text, motif text, sqlstate_attendu text) returns void
language plpgsql as $$
begin
    begin
        execute requete;
    exception when others then
        if sqlstate <> sqlstate_attendu then
            raise exception 'Refus pour le mauvais motif (% au lieu de %) (%) : %',
                sqlstate, sqlstate_attendu, motif, requete;
        end if;
        return;
    end;
    raise exception 'Requête acceptée alors qu''elle devait être refusée (%) : %', motif, requete;
end;
$$;

-- C possède un roman et un manga, avec deux tomes possédés dont un aussi lu.
begin;
select pg_temp.connecte_comme('cccccccc-0000-0000-0000-000000000003');
insert into feuillet.book (id, kind, title, status)
    values ('c1111111-1111-1111-1111-111111111111', 'ROMAN', 'Roman de C', 'A_LIRE');
insert into feuillet.book (id, kind, title, status, volume_count)
    values ('c2222222-2222-2222-2222-222222222222', 'MANGA', 'Manga de C', 'EN_COURS', 40);
insert into feuillet.owned_volume (book_id, volume) values
    ('c2222222-2222-2222-2222-222222222222', 1),
    ('c2222222-2222-2222-2222-222222222222', 2);
insert into feuillet.read_volume (book_id, volume) values ('c2222222-2222-2222-2222-222222222222', 1);
do $$ begin
    assert (select count(*) from feuillet.owned_volume where user_id = 'cccccccc-0000-0000-0000-000000000003') = 2,
        'user_id de tome possédé par défaut';
    assert (select kind from feuillet.owned_volume limit 1) = 'MANGA', 'type du tome possédé par défaut';
    -- Tomes lus et tomes possédés sont indépendants.
    assert (select count(*) from feuillet.read_volume) = 1, 'tomes lus touchés par les tomes possédés';
end $$;
commit;

-- D ne voit rien, ne supprime rien, n'écrit rien au nom de C ni sur le manga de C.
begin;
select pg_temp.connecte_comme('dddddddd-0000-0000-0000-000000000004');
do $$ begin
    assert (select count(*) from feuillet.owned_volume) = 0, 'D voit un tome possédé de C';
end $$;
delete from feuillet.owned_volume;
select pg_temp.refuse(
    $q$insert into feuillet.owned_volume (book_id, volume, user_id) values ('c2222222-2222-2222-2222-222222222222', 9, 'cccccccc-0000-0000-0000-000000000003')$q$,
    'tome possédé au nom de C', '42501');
select pg_temp.refuse(
    $q$insert into feuillet.owned_volume (book_id, volume) values ('c2222222-2222-2222-2222-222222222222', 9)$q$,
    'tome possédé de D sur le manga de C', '23503');
select pg_temp.refuse('update feuillet.owned_volume set volume = 9', 'modification d''un tome possédé', '42501');
commit;

begin;
select pg_temp.connecte_comme('cccccccc-0000-0000-0000-000000000003');
do $$ begin
    assert (select count(*) from feuillet.owned_volume) = 2, 'les tomes possédés de C ont changé';
end $$;
-- Rejeu d'un ajout sans doublon (écriture idempotente), puis retrait d'un tome.
insert into feuillet.owned_volume (book_id, volume) values
    ('c2222222-2222-2222-2222-222222222222', 2), ('c2222222-2222-2222-2222-222222222222', 3)
    on conflict do nothing;
do $$ begin
    assert (select count(*) from feuillet.owned_volume) = 3, 'rejeu : doublon créé ou tome manquant';
end $$;
delete from feuillet.owned_volume where volume = 3;
do $$ begin
    assert (select count(*) from feuillet.owned_volume) = 2, 'retrait d''un tome possédé';
end $$;
commit;

-- Manga seulement, bornes, doublons.
begin;
select pg_temp.connecte_comme('cccccccc-0000-0000-0000-000000000003');
select pg_temp.refuse($q$insert into feuillet.owned_volume (book_id, volume) values ('c1111111-1111-1111-1111-111111111111', 1)$q$,
    'tome possédé pour un roman', '23503');
select pg_temp.refuse($q$insert into feuillet.owned_volume (book_id, volume, kind) values ('c1111111-1111-1111-1111-111111111111', 1, 'ROMAN')$q$,
    'tome possédé forcé en ROMAN', '23514');
select pg_temp.refuse($q$insert into feuillet.owned_volume (book_id, volume) values (gen_random_uuid(), 1)$q$,
    'tome possédé pour un livre inconnu', '23503');
select pg_temp.refuse($q$insert into feuillet.owned_volume (book_id, volume) values ('c2222222-2222-2222-2222-222222222222', 1)$q$,
    'tome déjà possédé, sans on conflict', '23505');
select pg_temp.refuse($q$insert into feuillet.owned_volume (book_id, volume) values ('c2222222-2222-2222-2222-222222222222', -1)$q$,
    'tome négatif', '23514');
select pg_temp.refuse($q$insert into feuillet.owned_volume (book_id, volume) values ('c2222222-2222-2222-2222-222222222222', 10000)$q$,
    'tome trop grand', '23514');
select pg_temp.refuse($q$insert into feuillet.owned_volume (book_id, volume) values ('c2222222-2222-2222-2222-222222222222', null)$q$,
    'tome nul', '23502');
insert into feuillet.owned_volume (book_id, volume) values ('c2222222-2222-2222-2222-222222222222', 0), ('c2222222-2222-2222-2222-222222222222', 9999);
-- Un livre qui a des tomes possédés ne peut plus changer de type (manga sans tome lu : seule la
-- clé étrangère de `owned_volume` peut refuser).
insert into feuillet.book (id, kind, title, status) values ('c3333333-3333-3333-3333-333333333333', 'MANGA', 'Manga sans tome lu', 'A_LIRE');
insert into feuillet.owned_volume (book_id, volume) values ('c3333333-3333-3333-3333-333333333333', 1);
select pg_temp.refuse($q$update feuillet.book set kind = 'ROMAN' where id = 'c3333333-3333-3333-3333-333333333333'$q$,
    'changement de type d''un manga qui a des tomes possédés', '23503');
commit;

-- `anon` n'a aucun accès, même schéma ouvert ; un compte ne peut pas vider la table.
begin;
set local role anon;
select pg_temp.refuse('select * from feuillet.owned_volume', 'lecture anonyme des tomes possédés', '42501');
commit;
begin;
grant usage on schema feuillet to anon;
set local role anon;
select pg_temp.refuse('select * from feuillet.owned_volume', 'lecture anonyme des tomes possédés, schéma ouvert', '42501');
rollback;
begin;
select pg_temp.connecte_comme('cccccccc-0000-0000-0000-000000000003');
select pg_temp.refuse('truncate feuillet.owned_volume', 'truncate des tomes possédés par un compte', '42501');
commit;

-- Droits exacts, RLS, politiques, Realtime.
do $$ begin
    assert (select string_agg(privilege_type, ',' order by privilege_type)
            from information_schema.table_privileges
            where table_schema = 'feuillet' and table_name = 'owned_volume' and grantee = 'authenticated')
        = 'DELETE,INSERT,SELECT', 'droits de authenticated sur owned_volume non minimaux';
    assert not exists (select 1 from information_schema.table_privileges
                       where table_schema = 'feuillet' and table_name = 'owned_volume' and grantee in ('anon', 'PUBLIC')),
        'anon ou PUBLIC a un droit sur owned_volume';
    assert (select relrowsecurity from pg_class where oid = 'feuillet.owned_volume'::regclass), 'RLS inactive sur owned_volume';
    assert (select count(*) from pg_policies where schemaname = 'feuillet' and tablename = 'owned_volume') = 3, 'politiques de owned_volume';
    assert not exists (select 1 from pg_policies where schemaname = 'feuillet' and tablename = 'owned_volume' and roles <> '{authenticated}'),
        'une politique de owned_volume vise un autre rôle que authenticated';
    assert exists (select 1 from pg_indexes where schemaname = 'feuillet' and tablename = 'owned_volume' and indexname = 'owned_volume_user_id_idx'),
        'index sur user_id absent de owned_volume';
    assert exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'feuillet' and tablename = 'owned_volume'),
        'owned_volume absente de la publication Realtime';
end $$;

-- Cascades : supprimer un livre supprime ses tomes possédés ; supprimer un compte supprime les siens.
begin;
select pg_temp.connecte_comme('dddddddd-0000-0000-0000-000000000004');
insert into feuillet.book (id, kind, title, status) values ('d1111111-1111-1111-1111-111111111111', 'MANGA', 'Manga de D', 'A_LIRE');
insert into feuillet.owned_volume (book_id, volume) values ('d1111111-1111-1111-1111-111111111111', 1);
delete from feuillet.book where id = 'd1111111-1111-1111-1111-111111111111';
do $$ begin
    assert (select count(*) from feuillet.owned_volume) = 0, 'cascade : tomes possédés du manga supprimé restants';
end $$;
insert into feuillet.book (id, kind, title, status) values ('d2222222-2222-2222-2222-222222222222', 'MANGA', 'Autre manga de D', 'A_LIRE');
insert into feuillet.owned_volume (book_id, volume) values ('d2222222-2222-2222-2222-222222222222', 1);
commit;
delete from auth.users where id = 'dddddddd-0000-0000-0000-000000000004';
do $$ begin
    assert (select count(*) from feuillet.owned_volume where user_id = 'dddddddd-0000-0000-0000-000000000004') = 0, 'tomes possédés du compte supprimé restants';
    assert (select count(*) from feuillet.owned_volume where user_id = 'cccccccc-0000-0000-0000-000000000003') = 5, 'tomes possédés de C touchés';
end $$;

select 'OK : tous les tests des tomes possédés passent' as resultat;
