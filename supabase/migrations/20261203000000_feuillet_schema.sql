-- Schéma de Feuillet : le suivi de lecture (romans et manga).
--
-- Feuillet partage le projet Supabase de Pellicule (schéma `public`) et de Cartouche (schéma
-- `cartouche`). Tout ce qui suit vit dans le schéma dédié `feuillet` : cette migration ne crée,
-- ne modifie et n'accorde rien dans `public`, `cartouche`, `auth` ni ailleurs, à une seule
-- exception près : l'ajout des trois tables de `feuillet` à la publication Realtime (les tables
-- déjà publiées ne sont pas touchées).
--
-- Trois tables :
--   - `saga`        : une série de romans (ex. Harry Potter), avec sa propre fiche ;
--   - `book`        : un roman (un par tome) ou une série de manga (une seule ligne) ;
--   - `read_volume` : les tomes lus d'une série de manga (jamais pour un roman).
--
-- Chaque ligne appartient à un compte (`user_id`) et n'est visible que par lui (RLS). Les
-- références entre tables sont des clés composites `(id, user_id)` : une ligne ne peut pointer
-- que vers une ligne du même compte, même si son auteur en connaît l'identifiant.
--
-- Conventions communes avec Pellicule et Cartouche (le futur site les portera telles quelles) :
-- UUID générés par le client, `user_id` rempli par `auth.uid()` et jamais envoyé, dates de
-- lecture en millisecondes epoch (`bigint`), bornes en `check`.
--
-- Valeurs figées (le client ignore une ligne qui en sort) :
--   - `book.kind`             : ROMAN, MANGA ;
--   - `book.status`           : A_LIRE, EN_COURS, LU, ABANDONNE ;
--   - `synopsis_source`       : EDITEUR (résumé français de la BnF), TRADUIT (synopsis anglais
--                               traduit), AUCUN (la source n'a pas de synopsis : résultat
--                               définitif, enregistré pour ne plus le redemander). Aucun texte de
--                               Google Books n'est enregistré : pas de valeur pour cette origine.
--
-- À appliquer une seule fois, à la main, dans l'éditeur SQL du tableau de bord, après une
-- sauvegarde. Un rejeu échoue (le schéma existe déjà) sans rien modifier. Ensuite, ajouter
-- `feuillet` aux schémas exposés de l'API (Settings → API → Exposed schemas) sans retirer
-- `public` ni `cartouche`. Si une lecture répond `PGRST205` (table introuvable dans le cache de
-- schéma), lancer `notify pgrst, 'reload schema';`.
--
-- Retour arrière (efface toutes les données de Feuillet ; Pellicule et Cartouche ne sont pas
-- concernés) : retirer `feuillet` des schémas exposés, puis
--   drop schema feuillet cascade;
-- Les tables quittent la publication Realtime avec le schéma.

create schema feuillet;

create table feuillet.saga (
    -- UUID généré par l'application : conservé tel quel, et le rejeu d'une écriture en attente
    -- reste idempotent. Aucune valeur par défaut, pour qu'un oubli côté client soit une erreur
    -- plutôt qu'un identifiant inventé par le serveur.
    id uuid primary key,
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    title text not null check (char_length(title) between 1 and 300),
    synopsis text check (char_length(synopsis) between 1 and 10000),
    synopsis_source text check (synopsis_source in ('EDITEUR', 'TRADUIT', 'AUCUN')),
    -- Date de récupération du résumé, exigée par la Licence ouverte de la BnF (epoch en ms).
    synopsis_fetched_at bigint check (synopsis_fetched_at between 0 and 32503680000000),
    cover_url text check (char_length(cover_url) <= 2000 and cover_url like 'https://%'),
    -- Notice BnF du tome 1, dont viennent le résumé et le rattachement des tomes.
    bnf_ark text check (char_length(bnf_ark) between 1 and 200),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    -- Un synopsis n'existe qu'avec une origine qui en porte un ; `AUCUN` et l'absence d'origine
    -- ne portent pas de texte.
    constraint saga_synopsis_coherent_check
        check ((synopsis is null) = (synopsis_source is null or synopsis_source = 'AUCUN')),
    -- Cible de la clé étrangère composite de `book`.
    unique (id, user_id)
);

create table feuillet.book (
    id uuid primary key,
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    kind text not null check (kind in ('ROMAN', 'MANGA')),
    -- Titre français (l'original, quand il diffère, va dans `original_title`).
    title text not null check (char_length(title) between 1 and 300),
    original_title text check (char_length(original_title) <= 300),
    -- Liste courte : la taille cumulée est bornée pour empêcher une ligne anormalement grosse.
    -- Aucun élément nul ni vide : un client strict ignorerait le livre entier à la lecture.
    authors text[] not null default '{}'
        check (cardinality(authors) <= 50 and char_length(array_to_string(authors, ' ')) <= 2000
            and array_position(authors, null) is null and array_position(authors, '') is null),
    publisher text check (char_length(publisher) <= 200),
    -- Pour un manga : celui du tome 1 français.
    isbn13 text check (isbn13 ~ '^[0-9]{13}$'),
    -- `https://` seulement : le client affiche cette adresse telle quelle.
    cover_url text check (char_length(cover_url) <= 2000 and cover_url like 'https://%'),
    synopsis text check (char_length(synopsis) between 1 and 10000),
    synopsis_source text check (synopsis_source in ('EDITEUR', 'TRADUIT', 'AUCUN')),
    synopsis_fetched_at bigint check (synopsis_fetched_at between 0 and 32503680000000),
    -- Format possédé : deux options indépendantes, aucune, l'une, l'autre ou les deux.
    owns_paper boolean not null default false,
    owns_digital boolean not null default false,
    status text not null check (status in ('A_LIRE', 'EN_COURS', 'LU', 'ABANDONNE')),
    rating integer check (rating between 1 and 5),
    notes text check (char_length(notes) <= 5000),
    -- Date de fin de lecture ou d'abandon : epoch en millisecondes, borne haute large (an 3000).
    finished_at bigint check (finished_at between 0 and 32503680000000),
    -- Roman en saga : la saga et le rang du tome. La saga supprimée détache ses romans sans les
    -- supprimer (voir la clé étrangère).
    saga_id uuid,
    saga_position integer check (saga_position between 0 and 9999),
    -- Manga : nombre de tomes parus (`final_volume` de MangaBaka, édition japonaise, ou saisi à la
    -- main). Vide tant qu'il est inconnu.
    volume_count integer check (volume_count between 1 and 9999),
    mangabaka_id bigint check (mangabaka_id between 0 and 9999999999),
    google_books_id text check (char_length(google_books_id) between 1 and 100),
    bnf_ark text check (char_length(bnf_ark) between 1 and 200),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint book_synopsis_coherent_check
        check ((synopsis is null) = (synopsis_source is null or synopsis_source = 'AUCUN')),
    -- Une saga ne regroupe que des romans ; le nombre de tomes ne vaut que pour un manga.
    -- Quand la saga est supprimée, `saga_position` reste : les clients l'ignorent si `saga_id`
    -- est vide.
    constraint book_saga_roman_check
        check ((saga_id is null and saga_position is null) or kind = 'ROMAN'),
    constraint book_volume_count_manga_check check (volume_count is null or kind = 'MANGA'),
    -- Clé composite : un roman ne peut pas être rattaché à la saga d'un autre compte. Si la saga
    -- disparaît, seul `saga_id` est remis à null (`user_id` est obligatoire et reste).
    foreign key (saga_id, user_id) references feuillet.saga (id, user_id)
        on delete set null (saga_id),
    -- Cible de la clé étrangère composite de `read_volume`, qui y fixe le type MANGA.
    unique (id, user_id, kind)
);

create table feuillet.read_volume (
    book_id uuid not null,
    volume integer not null check (volume between 0 and 9999),
    user_id uuid not null default auth.uid(),
    -- Constante, jamais envoyée par le client : combinée à la clé étrangère ci-dessous, elle
    -- interdit un tome lu pour un roman (et empêche de changer le type d'un livre qui en a).
    kind text not null default 'MANGA' check (kind = 'MANGA'),
    primary key (book_id, volume),
    -- Clé composite : un tome ne peut pas pointer vers le livre d'un autre compte. Supprimer le
    -- livre supprime ses tomes lus.
    foreign key (book_id, user_id, kind) references feuillet.book (id, user_id, kind)
        on delete cascade
);

-- Les politiques RLS filtrent sur `user_id` ; les clés primaires couvrent déjà `id` et `book_id`.
create index saga_user_id_idx on feuillet.saga (user_id);
create index book_user_id_idx on feuillet.book (user_id);
-- Sert la clé étrangère vers `saga` (détachement des romans quand une saga disparaît).
create index book_saga_idx on feuillet.book (saga_id, user_id) where saga_id is not null;
create index read_volume_user_id_idx on feuillet.read_volume (user_id);

-- `updated_at` suit chaque modification, quel que soit le client (application ou site).
create function feuillet.set_updated_at() returns trigger
language plpgsql
as $$
begin
    new.updated_at := now();
    return new;
end;
$$;

-- Fonction de déclencheur : personne n'a à l'appeler, et le déclencheur n'exige pas ce droit.
revoke all on function feuillet.set_updated_at() from public;

create trigger saga_set_updated_at before update on feuillet.saga
    for each row execute function feuillet.set_updated_at();
create trigger book_set_updated_at before update on feuillet.book
    for each row execute function feuillet.set_updated_at();

alter table feuillet.saga enable row level security;
alter table feuillet.book enable row level security;
alter table feuillet.read_volume enable row level security;

-- `(select auth.uid())` plutôt que `auth.uid()` nu : évalué une fois par requête, pas par ligne.
create policy "sagas : lecture de ses lignes" on feuillet.saga
    for select to authenticated
    using (user_id = (select auth.uid()));

create policy "sagas : insertion de ses lignes" on feuillet.saga
    for insert to authenticated
    with check (user_id = (select auth.uid()));

-- `with check` : une ligne ne peut pas être réattribuée à un autre compte.
create policy "sagas : modification de ses lignes" on feuillet.saga
    for update to authenticated
    using (user_id = (select auth.uid()))
    with check (user_id = (select auth.uid()));

create policy "sagas : suppression de ses lignes" on feuillet.saga
    for delete to authenticated
    using (user_id = (select auth.uid()));

create policy "livres : lecture de ses lignes" on feuillet.book
    for select to authenticated
    using (user_id = (select auth.uid()));

create policy "livres : insertion de ses lignes" on feuillet.book
    for insert to authenticated
    with check (user_id = (select auth.uid()));

create policy "livres : modification de ses lignes" on feuillet.book
    for update to authenticated
    using (user_id = (select auth.uid()))
    with check (user_id = (select auth.uid()));

create policy "livres : suppression de ses lignes" on feuillet.book
    for delete to authenticated
    using (user_id = (select auth.uid()));

create policy "tomes lus : lecture de ses lignes" on feuillet.read_volume
    for select to authenticated
    using (user_id = (select auth.uid()));

create policy "tomes lus : insertion de ses lignes" on feuillet.read_volume
    for insert to authenticated
    with check (user_id = (select auth.uid()));

-- Pas de politique de modification : un tome lu s'ajoute ou se retire, il ne change jamais.
create policy "tomes lus : suppression de ses lignes" on feuillet.read_volume
    for delete to authenticated
    using (user_id = (select auth.uid()));

-- Droits d'accès aux rôles de l'API. Le RLS filtre les lignes, mais sans ces droits le rôle
-- `authenticated` est refusé avant même d'arriver aux politiques (SQLSTATE 42501) : un projet
-- Supabase récent n'accorde rien automatiquement, ni sur le schéma ni sur les tables.
--
-- On repart de zéro avant d'accorder : si le projet avait tout de même des privilèges par
-- défaut, `authenticated` hériterait aussi de `truncate` (qui ignore le RLS), `references` et
-- `trigger`, et `anon` d'un accès. Aucun accès sans compte connecté.
revoke all on schema feuillet from anon, authenticated;
revoke all on feuillet.saga, feuillet.book, feuillet.read_volume from anon, authenticated;
grant usage on schema feuillet to authenticated;
grant select, insert, update, delete on feuillet.saga, feuillet.book to authenticated;
grant select, insert, delete on feuillet.read_volume to authenticated;

-- Realtime sert de simple signal « quelque chose a changé » : l'application refait ensuite un
-- chargement complet. Les suppressions ne sont pas filtrées par le RLS côté Realtime, mais ne
-- transportent que la clé primaire (identité de réplication par défaut). Seules les tables de
-- `feuillet` sont ajoutées.
alter publication supabase_realtime add table feuillet.saga, feuillet.book, feuillet.read_volume;
