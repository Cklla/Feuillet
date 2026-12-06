-- Isolation entre comptes, droits, contraintes, cascades et Realtime du schéma `feuillet`.
-- Chaque vérification lève une exception en cas d'écart.

insert into auth.users (id, email) values
    ('aaaaaaaa-0000-0000-0000-000000000001', 'a@exemple.fr'),
    ('bbbbbbbb-0000-0000-0000-000000000002', 'b@exemple.fr');

create function pg_temp.connecte_comme(uid uuid) returns void
language plpgsql as $$
begin
    perform set_config('request.jwt.claims', json_build_object('sub', uid)::text, true);
    set local role authenticated;
end;
$$;

-- La requête doit être refusée **pour la bonne raison** : un refus d'un autre code SQLSTATE
-- (droit manquant au lieu d'une contrainte, par exemple) ferait passer un test à tort.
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

-- Insère un livre minimal du type `genre` en fixant une colonne (valeur SQL littérale), ou une
-- saga minimale : acceptée (`accepte_*`) ou refusée par la contrainte CHECK (`refuse_*`).
create function pg_temp.requete_livre(genre text, colonne text, valeur text) returns text
language sql as $$
    select format(
        'insert into feuillet.book (id, kind, title, status%s) values (gen_random_uuid(), %L, %s, %s%s)',
        case when colonne in ('title', 'status') then '' else ', ' || quote_ident(colonne) end,
        genre,
        case when colonne = 'title' then valeur else '''x''' end,
        case when colonne = 'status' then valeur else '''A_LIRE''' end,
        case when colonne in ('title', 'status') then '' else ', ' || valeur end)
$$;

create function pg_temp.accepte_livre(genre text, colonne text, valeur text) returns void
language plpgsql as $$
begin
    execute pg_temp.requete_livre(genre, colonne, valeur);
end;
$$;

create function pg_temp.refuse_livre(genre text, colonne text, valeur text) returns void
language plpgsql as $$
begin
    perform pg_temp.refuse(pg_temp.requete_livre(genre, colonne, valeur),
        genre || ' : ' || colonne || ' = ' || valeur, '23514');
end;
$$;

create function pg_temp.requete_saga(colonne text, valeur text) returns text
language sql as $$
    select format(
        'insert into feuillet.saga (id, title%s) values (gen_random_uuid(), %s%s)',
        case when colonne = 'title' then '' else ', ' || quote_ident(colonne) end,
        case when colonne = 'title' then valeur else '''x''' end,
        case when colonne = 'title' then '' else ', ' || valeur end)
$$;

create function pg_temp.accepte_saga(colonne text, valeur text) returns void
language plpgsql as $$
begin
    execute pg_temp.requete_saga(colonne, valeur);
end;
$$;

create function pg_temp.refuse_saga(colonne text, valeur text) returns void
language plpgsql as $$
begin
    perform pg_temp.refuse(pg_temp.requete_saga(colonne, valeur), 'saga : ' || colonne || ' = ' || valeur, '23514');
end;
$$;

-- A crée une saga, deux romans dont un dans la saga, et un manga avec deux tomes lus ;
-- `user_id` vient de auth.uid(), les colonnes à valeur par défaut prennent leur valeur.
begin;
select pg_temp.connecte_comme('aaaaaaaa-0000-0000-0000-000000000001');
insert into feuillet.saga (id, title) values ('51111111-1111-1111-1111-111111111111', 'Saga de A');
insert into feuillet.book (id, kind, title, status, saga_id, saga_position)
    values ('b1111111-1111-1111-1111-111111111111', 'ROMAN', 'Tome 1 de A', 'A_LIRE',
            '51111111-1111-1111-1111-111111111111', 1);
insert into feuillet.book (id, kind, title, status)
    values ('b2222222-2222-2222-2222-222222222222', 'ROMAN', 'Roman seul de A', 'A_LIRE');
insert into feuillet.book (id, kind, title, status, volume_count)
    values ('b3333333-3333-3333-3333-333333333333', 'MANGA', 'Manga de A', 'EN_COURS', 12);
insert into feuillet.read_volume (book_id, volume) values
    ('b3333333-3333-3333-3333-333333333333', 1),
    ('b3333333-3333-3333-3333-333333333333', 2);
do $$ begin
    assert (select user_id from feuillet.saga) = 'aaaaaaaa-0000-0000-0000-000000000001', 'user_id de saga par défaut';
    assert (select count(*) from feuillet.book where user_id = 'aaaaaaaa-0000-0000-0000-000000000001') = 3, 'user_id de livre par défaut';
    assert (select count(*) from feuillet.read_volume where user_id = 'aaaaaaaa-0000-0000-0000-000000000001') = 2, 'user_id de tome lu par défaut';
    assert (select kind from feuillet.read_volume limit 1) = 'MANGA', 'type du tome lu par défaut';
    assert (select authors from feuillet.book where id = 'b2222222-2222-2222-2222-222222222222') = '{}', 'auteurs par défaut';
    assert (select not owns_paper and not owns_digital from feuillet.book where id = 'b2222222-2222-2222-2222-222222222222'), 'formats possédés par défaut';
    assert (select created_at is not null and updated_at is not null from feuillet.book limit 1), 'dates par défaut';
end $$;
commit;

-- B ne voit rien, ne modifie rien, ne supprime rien, n'écrit rien au nom de A.
begin;
select pg_temp.connecte_comme('bbbbbbbb-0000-0000-0000-000000000002');
do $$ begin
    assert (select count(*) from feuillet.saga) = 0, 'B voit une saga de A';
    assert (select count(*) from feuillet.book) = 0, 'B voit un livre de A';
    assert (select count(*) from feuillet.read_volume) = 0, 'B voit un tome lu de A';
end $$;
update feuillet.saga set title = 'piraté';
update feuillet.book set title = 'piraté';
delete from feuillet.read_volume;
delete from feuillet.book;
delete from feuillet.saga;
select pg_temp.refuse(
    $q$insert into feuillet.saga (id, user_id, title) values (gen_random_uuid(), 'aaaaaaaa-0000-0000-0000-000000000001', 'x')$q$,
    'saga au nom de A', '42501');
select pg_temp.refuse(
    $q$insert into feuillet.book (id, user_id, kind, title, status) values (gen_random_uuid(), 'aaaaaaaa-0000-0000-0000-000000000001', 'ROMAN', 'x', 'LU')$q$,
    'livre au nom de A', '42501');
select pg_temp.refuse(
    $q$insert into feuillet.read_volume (book_id, volume, user_id) values ('b3333333-3333-3333-3333-333333333333', 9, 'aaaaaaaa-0000-0000-0000-000000000001')$q$,
    'tome lu au nom de A', '42501');
select pg_temp.refuse(
    $q$insert into feuillet.book (id, kind, title, status) values ('b2222222-2222-2222-2222-222222222222', 'ROMAN', 'écrase', 'LU')
       on conflict (id) do update set title = excluded.title$q$,
    'upsert sur l''identifiant d''un livre de A', '42501');
select pg_temp.refuse(
    $q$insert into feuillet.book (id, kind, title, status) values ('b2222222-2222-2222-2222-222222222222', 'ROMAN', 'doublon', 'LU')$q$,
    'même identifiant qu''un livre de A, sans upsert', '23505');
select pg_temp.refuse(
    $q$insert into feuillet.saga (id, title) values ('51111111-1111-1111-1111-111111111111', 'doublon')$q$,
    'même identifiant qu''une saga de A', '23505');
-- Références vers les lignes d'un autre compte : refusées par les clés composites.
select pg_temp.refuse(
    $q$insert into feuillet.book (id, kind, title, status, saga_id, saga_position)
       values (gen_random_uuid(), 'ROMAN', 'x', 'LU', '51111111-1111-1111-1111-111111111111', 2)$q$,
    'roman de B dans la saga de A', '23503');
select pg_temp.refuse(
    $q$insert into feuillet.read_volume (book_id, volume) values ('b3333333-3333-3333-3333-333333333333', 9)$q$,
    'tome lu de B sur le manga de A', '23503');
commit;

-- Rien n'a bougé pour A.
begin;
select pg_temp.connecte_comme('aaaaaaaa-0000-0000-0000-000000000001');
do $$ begin
    assert (select title from feuillet.saga) = 'Saga de A', 'la saga de A a été modifiée';
    assert (select count(*) from feuillet.book) = 3, 'les livres de A ont changé';
    assert (select count(*) from feuillet.book where title like 'piraté') = 0, 'un livre de A a été modifié';
    assert (select count(*) from feuillet.read_volume) = 2, 'les tomes lus de A ont changé';
end $$;
-- A ne peut pas céder une ligne à B.
select pg_temp.refuse($q$update feuillet.saga set user_id = 'bbbbbbbb-0000-0000-0000-000000000002'$q$, 'saga cédée à B', '42501');
select pg_temp.refuse($q$update feuillet.book set user_id = 'bbbbbbbb-0000-0000-0000-000000000002'$q$, 'livre cédé à B', '42501');
-- Un tome lu ne se modifie pas : pas de droit de modification.
select pg_temp.refuse($q$update feuillet.read_volume set volume = 9$q$, 'modification d''un tome lu', '42501');
-- A peut modifier ses livres, rejouer l'ajout d'un tome lu sans doublon (écriture idempotente),
-- et retirer un tome.
update feuillet.book set status = 'LU', rating = 5, finished_at = 1700000000000
    where id = 'b2222222-2222-2222-2222-222222222222';
insert into feuillet.read_volume (book_id, volume) values ('b3333333-3333-3333-3333-333333333333', 2), ('b3333333-3333-3333-3333-333333333333', 3)
    on conflict do nothing;
do $$ begin
    assert (select count(*) from feuillet.read_volume) = 3, 'rejeu : doublon créé ou tome manquant';
end $$;
delete from feuillet.read_volume where volume = 3;
-- Supprimer une ligne absente n'est pas une erreur (rejeu d'une suppression).
delete from feuillet.book where id = gen_random_uuid();
commit;

-- `updated_at` suit les modifications (dans une transaction à part : `now()` y est figé).
begin;
select pg_temp.connecte_comme('aaaaaaaa-0000-0000-0000-000000000001');
do $$ begin
    assert (select updated_at > created_at from feuillet.book where id = 'b2222222-2222-2222-2222-222222222222'),
        'updated_at n''a pas suivi la modification du livre';
    assert (select updated_at = created_at from feuillet.book where id = 'b3333333-3333-3333-3333-333333333333'),
        'updated_at a bougé sans modification';
end $$;
commit;

-- Contraintes CHECK de `book`.
begin;
select pg_temp.connecte_comme('aaaaaaaa-0000-0000-0000-000000000001');

-- Obligatoires : identifiant, type, titre, statut, formats possédés, auteurs.
select pg_temp.refuse($q$insert into feuillet.book (kind, title, status) values ('ROMAN', 'x', 'LU')$q$, 'identifiant absent', '23502');
select pg_temp.refuse($q$insert into feuillet.book (id, title, status) values (gen_random_uuid(), 'x', 'LU')$q$, 'type absent', '23502');
select pg_temp.refuse($q$insert into feuillet.book (id, kind, status) values (gen_random_uuid(), 'ROMAN', 'LU')$q$, 'titre absent', '23502');
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title) values (gen_random_uuid(), 'ROMAN', 'x')$q$, 'statut absent', '23502');
select pg_temp.refuse(pg_temp.requete_livre('ROMAN', 'owns_paper', 'null'), 'format papier nul', '23502');
select pg_temp.refuse(pg_temp.requete_livre('ROMAN', 'owns_digital', 'null'), 'format numérique nul', '23502');
select pg_temp.refuse(pg_temp.requete_livre('ROMAN', 'authors', 'null'), 'auteurs nuls', '23502');

-- Type et statut : valeurs figées, la casse compte.
select pg_temp.accepte_livre('ROMAN', 'status', $$'A_LIRE'$$);
select pg_temp.accepte_livre('ROMAN', 'status', $$'EN_COURS'$$);
select pg_temp.accepte_livre('ROMAN', 'status', $$'LU'$$);
select pg_temp.accepte_livre('ROMAN', 'status', $$'ABANDONNE'$$);
select pg_temp.refuse_livre('ROMAN', 'status', $$'VU'$$);
select pg_temp.refuse_livre('ROMAN', 'status', $$'lu'$$);
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title, status) values (gen_random_uuid(), 'LIGHT_NOVEL', 'x', 'LU')$q$, 'type inconnu', '23514');
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title, status) values (gen_random_uuid(), 'roman', 'x', 'LU')$q$, 'type en minuscules', '23514');

-- Titre : 1 à 300 caractères.
select pg_temp.accepte_livre('ROMAN', 'title', $$repeat('é', 300)$$);
select pg_temp.refuse_livre('ROMAN', 'title', $$repeat('é', 301)$$);
select pg_temp.refuse_livre('ROMAN', 'title', $$''$$);
select pg_temp.refuse_livre('ROMAN', 'original_title', $$repeat('x', 301)$$);
select pg_temp.accepte_livre('ROMAN', 'original_title', $$repeat('x', 300)$$);
select pg_temp.refuse_livre('ROMAN', 'publisher', $$repeat('x', 201)$$);
select pg_temp.accepte_livre('ROMAN', 'publisher', $$repeat('x', 200)$$);

-- Auteurs : 50 au plus, 2000 caractères cumulés.
select pg_temp.accepte_livre('ROMAN', 'authors', $$array(select 'a' from generate_series(1, 50))$$);
select pg_temp.refuse_livre('ROMAN', 'authors', $$array(select 'a' from generate_series(1, 51))$$);
select pg_temp.refuse_livre('ROMAN', 'authors', $$array[repeat('x', 2001)]$$);
select pg_temp.refuse_livre('ROMAN', 'authors', $$array['a', null]$$);
select pg_temp.refuse_livre('ROMAN', 'authors', $$array['a', '']$$);
select pg_temp.accepte_livre('ROMAN', 'authors', $$array['a', 'b']$$);

-- ISBN : 13 chiffres.
select pg_temp.accepte_livre('ROMAN', 'isbn13', $$'9782070541270'$$);
select pg_temp.refuse_livre('ROMAN', 'isbn13', $$'978207054127'$$);
select pg_temp.refuse_livre('ROMAN', 'isbn13', $$'97820705412700'$$);
select pg_temp.refuse_livre('ROMAN', 'isbn13', $$'978-2-07054127'$$);
select pg_temp.refuse_livre('ROMAN', 'isbn13', $$'978207054127X'$$);

-- Couverture : `https://` seulement, 2000 caractères au plus.
select pg_temp.accepte_livre('ROMAN', 'cover_url', $$'https://exemple.fr/c.jpg'$$);
select pg_temp.refuse_livre('ROMAN', 'cover_url', $$'http://exemple.fr/c.jpg'$$);
select pg_temp.refuse_livre('ROMAN', 'cover_url', $$'javascript:alert(1)'$$);
select pg_temp.refuse_livre('ROMAN', 'cover_url', $$'data:image/png;base64,AAAA'$$);
select pg_temp.refuse_livre('ROMAN', 'cover_url', $$'https://exemple.fr/' || repeat('x', 2000)$$);

-- Note : 1 à 5 ou rien. Notes libres : 5000 caractères au plus.
select pg_temp.accepte_livre('ROMAN', 'rating', '1');
select pg_temp.accepte_livre('ROMAN', 'rating', '5');
select pg_temp.accepte_livre('ROMAN', 'rating', 'null');
select pg_temp.refuse_livre('ROMAN', 'rating', '0');
select pg_temp.refuse_livre('ROMAN', 'rating', '6');
select pg_temp.accepte_livre('ROMAN', 'notes', $$repeat('x', 5000)$$);
select pg_temp.refuse_livre('ROMAN', 'notes', $$repeat('x', 5001)$$);

-- Dates en millisecondes epoch.
select pg_temp.accepte_livre('ROMAN', 'finished_at', '0');
select pg_temp.accepte_livre('ROMAN', 'finished_at', '32503680000000');
select pg_temp.refuse_livre('ROMAN', 'finished_at', '-1');
select pg_temp.refuse_livre('ROMAN', 'finished_at', '32503680000001');
select pg_temp.refuse_livre('ROMAN', 'synopsis_fetched_at', '-1');

-- Identifiants externes.
select pg_temp.accepte_livre('MANGA', 'mangabaka_id', '9999999999');
select pg_temp.refuse_livre('MANGA', 'mangabaka_id', '10000000000');
select pg_temp.refuse_livre('MANGA', 'mangabaka_id', '-1');
select pg_temp.accepte_livre('ROMAN', 'google_books_id', $$repeat('x', 100)$$);
select pg_temp.refuse_livre('ROMAN', 'google_books_id', $$repeat('x', 101)$$);
select pg_temp.refuse_livre('ROMAN', 'google_books_id', $$''$$);
select pg_temp.accepte_livre('ROMAN', 'bnf_ark', $$repeat('x', 200)$$);
select pg_temp.refuse_livre('ROMAN', 'bnf_ark', $$repeat('x', 201)$$);

-- Nombre de tomes : 1 à 9999, manga seulement.
select pg_temp.accepte_livre('MANGA', 'volume_count', '1');
select pg_temp.accepte_livre('MANGA', 'volume_count', '9999');
select pg_temp.refuse_livre('MANGA', 'volume_count', '0');
select pg_temp.refuse_livre('MANGA', 'volume_count', '10000');
select pg_temp.refuse_livre('ROMAN', 'volume_count', '3');

-- Rang dans la saga : 0 à 9999, et pas de rang ni de saga pour un manga. Un roman dont la saga a
-- été supprimée garde son rang : seul `saga_id` est remis à null.
select pg_temp.refuse_livre('MANGA', 'saga_position', '1');
select pg_temp.refuse_livre('ROMAN', 'saga_position', '-1');
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title, status, saga_id)
    values (gen_random_uuid(), 'MANGA', 'x', 'LU', '51111111-1111-1111-1111-111111111111')$q$,
    'manga dans une saga', '23514');
insert into feuillet.book (id, kind, title, status, saga_id, saga_position)
    values (gen_random_uuid(), 'ROMAN', 'x', 'LU', '51111111-1111-1111-1111-111111111111', 0),
           (gen_random_uuid(), 'ROMAN', 'x', 'LU', '51111111-1111-1111-1111-111111111111', 9999);
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title, status, saga_id, saga_position)
    values (gen_random_uuid(), 'ROMAN', 'x', 'LU', '51111111-1111-1111-1111-111111111111', 10000)$q$,
    'rang trop grand', '23514');
-- Une saga qui n'existe pas.
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title, status, saga_id)
    values (gen_random_uuid(), 'ROMAN', 'x', 'LU', gen_random_uuid())$q$, 'saga inconnue', '23503');

-- Synopsis : le texte et son origine vont ensemble ; `AUCUN` et l'absence d'origine sans texte.
select pg_temp.accepte_livre('ROMAN', 'synopsis_source', 'null');
select pg_temp.accepte_livre('ROMAN', 'synopsis_source', $$'AUCUN'$$);
insert into feuillet.book (id, kind, title, status, synopsis, synopsis_source, synopsis_fetched_at) values
    (gen_random_uuid(), 'ROMAN', 'x', 'LU', 'Résumé de l''éditeur', 'EDITEUR', 1700000000000),
    (gen_random_uuid(), 'MANGA', 'x', 'LU', repeat('x', 10000), 'TRADUIT', 1700000000000);
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title, status, synopsis, synopsis_source)
    values (gen_random_uuid(), 'ROMAN', 'x', 'LU', 'texte', null)$q$, 'texte sans origine', '23514');
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title, status, synopsis, synopsis_source)
    values (gen_random_uuid(), 'ROMAN', 'x', 'LU', 'texte', 'AUCUN')$q$, 'texte avec origine AUCUN', '23514');
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title, status, synopsis_source)
    values (gen_random_uuid(), 'ROMAN', 'x', 'LU', 'EDITEUR')$q$, 'origine sans texte', '23514');
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title, status, synopsis, synopsis_source)
    values (gen_random_uuid(), 'ROMAN', 'x', 'LU', 'texte', 'GOOGLE_BOOKS')$q$, 'origine Google Books', '23514');
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title, status, synopsis, synopsis_source)
    values (gen_random_uuid(), 'ROMAN', 'x', 'LU', repeat('x', 10001), 'TRADUIT')$q$, 'texte trop long', '23514');
select pg_temp.refuse($q$insert into feuillet.book (id, kind, title, status, synopsis, synopsis_source)
    values (gen_random_uuid(), 'ROMAN', 'x', 'LU', '', 'EDITEUR')$q$, 'texte vide', '23514');
commit;

-- Contraintes CHECK de `saga`.
begin;
select pg_temp.connecte_comme('aaaaaaaa-0000-0000-0000-000000000001');
select pg_temp.refuse($q$insert into feuillet.saga (title) values ('x')$q$, 'identifiant absent', '23502');
select pg_temp.refuse($q$insert into feuillet.saga (id) values (gen_random_uuid())$q$, 'titre absent', '23502');
select pg_temp.accepte_saga('title', $$repeat('x', 300)$$);
select pg_temp.refuse_saga('title', $$repeat('x', 301)$$);
select pg_temp.refuse_saga('title', $$''$$);
select pg_temp.accepte_saga('cover_url', $$'https://exemple.fr/c.jpg'$$);
select pg_temp.refuse_saga('cover_url', $$'http://exemple.fr/c.jpg'$$);
select pg_temp.accepte_saga('bnf_ark', $$repeat('x', 200)$$);
select pg_temp.refuse_saga('bnf_ark', $$repeat('x', 201)$$);
select pg_temp.refuse_saga('synopsis_fetched_at', '-1');
select pg_temp.accepte_saga('synopsis_source', $$'AUCUN'$$);
select pg_temp.refuse_saga('synopsis_source', $$'EDITEUR'$$);
select pg_temp.refuse_saga('synopsis_source', $$'GOOGLE_BOOKS'$$);
select pg_temp.refuse($q$insert into feuillet.saga (id, title, synopsis) values (gen_random_uuid(), 'x', 'texte')$q$, 'texte sans origine', '23514');
insert into feuillet.saga (id, title, synopsis, synopsis_source, synopsis_fetched_at)
    values (gen_random_uuid(), 'x', 'Résumé du tome 1', 'EDITEUR', 1700000000000);
commit;

-- Tomes lus : manga seulement, bornes, doublons.
begin;
select pg_temp.connecte_comme('aaaaaaaa-0000-0000-0000-000000000001');
select pg_temp.refuse($q$insert into feuillet.read_volume (book_id, volume) values ('b2222222-2222-2222-2222-222222222222', 1)$q$,
    'tome lu pour un roman', '23503');
select pg_temp.refuse($q$insert into feuillet.read_volume (book_id, volume, kind) values ('b2222222-2222-2222-2222-222222222222', 1, 'ROMAN')$q$,
    'tome lu forcé en ROMAN', '23514');
select pg_temp.refuse($q$insert into feuillet.read_volume (book_id, volume) values (gen_random_uuid(), 1)$q$,
    'tome lu pour un livre inconnu', '23503');
select pg_temp.refuse($q$insert into feuillet.read_volume (book_id, volume) values ('b3333333-3333-3333-3333-333333333333', 1)$q$,
    'tome déjà lu, sans on conflict', '23505');
select pg_temp.refuse($q$insert into feuillet.read_volume (book_id, volume) values ('b3333333-3333-3333-3333-333333333333', -1)$q$,
    'tome négatif', '23514');
select pg_temp.refuse($q$insert into feuillet.read_volume (book_id, volume) values ('b3333333-3333-3333-3333-333333333333', 10000)$q$,
    'tome trop grand', '23514');
select pg_temp.refuse($q$insert into feuillet.read_volume (book_id, volume) values ('b3333333-3333-3333-3333-333333333333', null)$q$,
    'tome nul', '23502');
insert into feuillet.read_volume (book_id, volume) values ('b3333333-3333-3333-3333-333333333333', 0), ('b3333333-3333-3333-3333-333333333333', 9999);
-- Un livre qui a des tomes lus ne peut plus changer de type.
select pg_temp.refuse($q$update feuillet.book set kind = 'ROMAN', volume_count = null where id = 'b3333333-3333-3333-3333-333333333333'$q$,
    'changement de type d''un manga qui a des tomes lus', '23503');
commit;

-- Cascades : supprimer un livre supprime ses tomes lus ; supprimer une saga détache ses romans
-- sans les supprimer.
begin;
select pg_temp.connecte_comme('bbbbbbbb-0000-0000-0000-000000000002');
insert into feuillet.book (id, kind, title, status) values ('b4444444-4444-4444-4444-444444444444', 'MANGA', 'Manga de B', 'EN_COURS');
insert into feuillet.read_volume (book_id, volume) values ('b4444444-4444-4444-4444-444444444444', 1);
insert into feuillet.saga (id, title) values ('52222222-2222-2222-2222-222222222222', 'Saga de B');
insert into feuillet.book (id, kind, title, status, saga_id, saga_position)
    values ('b5555555-5555-5555-5555-555555555555', 'ROMAN', 'Tome de B', 'LU', '52222222-2222-2222-2222-222222222222', 1);
commit;

begin;
select pg_temp.connecte_comme('aaaaaaaa-0000-0000-0000-000000000001');
delete from feuillet.book where id = 'b3333333-3333-3333-3333-333333333333';
do $$ begin
    assert (select count(*) from feuillet.read_volume) = 0, 'cascade : tomes lus du manga supprimé restants';
end $$;
delete from feuillet.saga where id = '51111111-1111-1111-1111-111111111111';
do $$ begin
    assert (select count(*) from feuillet.saga where id = '51111111-1111-1111-1111-111111111111') = 0, 'saga non supprimée';
    assert (select count(*) from feuillet.book where id = 'b1111111-1111-1111-1111-111111111111') = 1, 'le roman de la saga supprimée a disparu';
    assert (select saga_id is null from feuillet.book where id = 'b1111111-1111-1111-1111-111111111111'), 'le roman reste rattaché à une saga supprimée';
    assert (select user_id from feuillet.book where id = 'b1111111-1111-1111-1111-111111111111') = 'aaaaaaaa-0000-0000-0000-000000000001', 'le roman détaché a perdu son propriétaire';
end $$;
commit;

-- Les lignes de B n'ont pas bougé.
begin;
select pg_temp.connecte_comme('bbbbbbbb-0000-0000-0000-000000000002');
do $$ begin
    assert (select count(*) from feuillet.book) = 2, 'cascade : livres de B touchés';
    assert (select count(*) from feuillet.read_volume) = 1, 'cascade : tomes lus de B touchés';
    assert (select saga_id from feuillet.book where id = 'b5555555-5555-5555-5555-555555555555') = '52222222-2222-2222-2222-222222222222', 'saga de B détachée';
end $$;
commit;

-- Sans compte connecté, rien n'est lisible ni écrivable, même schéma ouvert à `anon`.
begin;
set local role anon;
select pg_temp.refuse('select * from feuillet.saga', 'lecture anonyme des sagas', '42501');
select pg_temp.refuse('select * from feuillet.book', 'lecture anonyme des livres', '42501');
select pg_temp.refuse('select * from feuillet.read_volume', 'lecture anonyme des tomes lus', '42501');
select pg_temp.refuse($q$insert into feuillet.book (id, user_id, kind, title, status) values (gen_random_uuid(), 'aaaaaaaa-0000-0000-0000-000000000001', 'ROMAN', 'x', 'LU')$q$, 'insertion anonyme', '42501');
commit;
begin;
grant usage on schema feuillet to anon;
set local role anon;
select pg_temp.refuse('select * from feuillet.saga', 'lecture anonyme des sagas, schéma ouvert', '42501');
select pg_temp.refuse('select * from feuillet.book', 'lecture anonyme des livres, schéma ouvert', '42501');
select pg_temp.refuse('select * from feuillet.read_volume', 'lecture anonyme des tomes lus, schéma ouvert', '42501');
rollback;

-- Un compte connecté ne peut pas vider les tables (`truncate` ignore le RLS).
begin;
select pg_temp.connecte_comme('aaaaaaaa-0000-0000-0000-000000000001');
select pg_temp.refuse('truncate feuillet.saga cascade', 'truncate des sagas par un compte', '42501');
select pg_temp.refuse('truncate feuillet.book cascade', 'truncate des livres par un compte', '42501');
select pg_temp.refuse('truncate feuillet.read_volume', 'truncate des tomes lus par un compte', '42501');
select pg_temp.refuse('select feuillet.set_updated_at()', 'appel direct de la fonction du déclencheur', '42501');
commit;

-- Droits exacts, RLS et politiques.
do $$ begin
    assert (select string_agg(privilege_type, ',' order by privilege_type)
            from information_schema.table_privileges
            where table_schema = 'feuillet' and table_name in ('saga', 'book') and grantee = 'authenticated')
        = 'DELETE,DELETE,INSERT,INSERT,SELECT,SELECT,UPDATE,UPDATE', 'droits de authenticated sur saga et book non minimaux';
    assert (select string_agg(privilege_type, ',' order by privilege_type)
            from information_schema.table_privileges
            where table_schema = 'feuillet' and table_name = 'read_volume' and grantee = 'authenticated')
        = 'DELETE,INSERT,SELECT', 'droits de authenticated sur read_volume non minimaux';
    assert not exists (select 1 from information_schema.table_privileges
                       where table_schema = 'feuillet' and grantee in ('anon', 'PUBLIC')),
        'anon ou PUBLIC a un droit sur une table de feuillet';
    assert not has_schema_privilege('anon', 'feuillet', 'usage'), 'anon a l''usage du schéma feuillet';
    assert has_schema_privilege('authenticated', 'feuillet', 'usage'), 'authenticated n''a pas l''usage du schéma feuillet';
    assert not has_function_privilege('anon', 'feuillet.set_updated_at()', 'execute'), 'anon peut exécuter la fonction du déclencheur';
    assert not has_function_privilege('authenticated', 'feuillet.set_updated_at()', 'execute'), 'authenticated peut exécuter la fonction du déclencheur';
    assert (select bool_and(relrowsecurity) from pg_class
            where relnamespace = 'feuillet'::regnamespace and relkind = 'r'), 'RLS inactive sur une table de feuillet';
    assert (select count(*) from pg_class where relnamespace = 'feuillet'::regnamespace and relkind = 'r') = 4,
        'nombre de tables inattendu dans feuillet';
    assert (select count(*) from pg_policies where schemaname = 'feuillet' and tablename = 'saga') = 4, 'politiques de saga';
    assert (select count(*) from pg_policies where schemaname = 'feuillet' and tablename = 'book') = 4, 'politiques de book';
    assert (select count(*) from pg_policies where schemaname = 'feuillet' and tablename = 'read_volume') = 3, 'politiques de read_volume';
    assert not exists (select 1 from pg_policies where schemaname = 'feuillet' and roles <> '{authenticated}'),
        'une politique de feuillet vise un autre rôle que authenticated';
end $$;

-- Realtime : les quatre tables de feuillet rejoignent la publication, les autres y restent.
do $$ begin
    assert (select count(*) from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'feuillet') = 4,
        'tables de feuillet absentes de la publication Realtime';
    assert (select count(*) from pg_publication_tables where pubname = 'supabase_realtime') = 6,
        'la publication Realtime a un contenu inattendu';
    assert exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'temoin'),
        'public.temoin a quitté la publication Realtime';
    assert exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'cartouche' and tablename = 'temoin'),
        'cartouche.temoin a quitté la publication Realtime';
end $$;

-- Supprimer un compte supprime ses données (et seulement les siennes).
delete from auth.users where id = 'bbbbbbbb-0000-0000-0000-000000000002';
do $$ begin
    assert (select count(*) from feuillet.book where user_id = 'bbbbbbbb-0000-0000-0000-000000000002') = 0, 'livres du compte supprimé restants';
    assert (select count(*) from feuillet.saga where user_id = 'bbbbbbbb-0000-0000-0000-000000000002') = 0, 'sagas du compte supprimé restantes';
    assert (select count(*) from feuillet.read_volume where user_id = 'bbbbbbbb-0000-0000-0000-000000000002') = 0, 'tomes lus du compte supprimé restants';
    assert (select count(*) from feuillet.book where user_id = 'aaaaaaaa-0000-0000-0000-000000000001') > 0, 'livres de A supprimés avec le compte de B';
end $$;

select 'OK : tous les tests RLS passent' as resultat;
