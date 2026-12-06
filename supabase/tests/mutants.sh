#!/usr/bin/env bash
# Prouve que les tests détectent une régression : chaque mutant est une copie de la migration
# dont une protection a été retirée, et `lancer.sh` doit échouer dessus. Un mutant qui passe
# signifie qu'un test manque.
# Usage : supabase/tests/mutants.sh
set -uo pipefail

cd "$(dirname "$0")/../.."
migration="$(ls supabase/migrations/*feuillet_schema.sql)"
migration_tomes_possedes="$(ls supabase/migrations/*feuillet_owned_volume.sql)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
echecs=0

# Arguments : nom du mutant, motif sed, migration visée (facultatif : celle du schéma). Toutes les
# migrations sont rejouées ; seule la migration visée est altérée.
mutant() {
    local nom="$1" motif="$2" cible="${3:-$migration}"
    mkdir "$tmp/$nom"
    cp supabase/migrations/*.sql "$tmp/$nom/"
    sed -E "$motif" "$cible" >"$tmp/$nom/$(basename "$cible")"
    if cmp -s "$cible" "$tmp/$nom/$(basename "$cible")"; then
        echo "MUTANT INVALIDE (le motif ne change rien) : $nom" >&2
        echecs=$((echecs + 1))
        return
    fi
    if MIGRATIONS_DIR="$tmp/$nom" supabase/tests/lancer.sh >"$tmp/$nom.log" 2>&1; then
        echo "MUTANT SURVIVANT (les tests auraient dû échouer) : $nom" >&2
        echecs=$((echecs + 1))
    else
        # Le motif de l'échec est affiché : un mutant « tué » par une erreur de syntaxe ne prouverait rien.
        echo "mutant tué : $nom ($(grep -m1 -E '^ERROR|interdite|modifié' "$tmp/$nom.log" | cut -c1-150))"
    fi
}

# Politique d'isolation affaiblie : la lecture ne filtre plus sur le compte.
mutant politique_lecture_livres \
    '/create policy "livres : lecture de ses lignes"/,/;/ s/using \(user_id = \(select auth.uid\(\)\)\)/using (true)/'
# Insertion pour le compte d'un autre.
mutant politique_insertion_sagas \
    '/create policy "sagas : insertion de ses lignes"/,/;/ s/with check \(user_id = \(select auth.uid\(\)\)\)/with check (true)/'
# Réattribution d'une ligne à un autre compte.
mutant politique_modification_livres \
    '/create policy "livres : modification de ses lignes"/,/;/ s/with check \(user_id = \(select auth.uid\(\)\)\)/with check (true)/'
# Clé étrangère composite remplacée par une clé simple : référence vers la saga d'un autre compte.
mutant fk_saga_simple \
    's/foreign key \(saga_id, user_id\) references feuillet.saga \(id, user_id\)/foreign key (saga_id) references feuillet.saga (id)/; s/on delete set null \(saga_id\)/on delete set null/'
# Tome lu rattaché à un livre sans contrainte de type : un roman pourrait avoir des tomes lus.
mutant tome_sans_type \
    "s/check \(kind = 'MANGA'\)/check (kind in ('MANGA', 'ROMAN'))/"
# Statut inconnu accepté.
mutant check_statut \
    "s/check \(status in \('A_LIRE', 'EN_COURS', 'LU', 'ABANDONNE'\)\)/check (status is not null)/"
# Auteurs : éléments nuls ou vides acceptés.
mutant check_auteurs_vides \
    "s/ and array_position\(authors, null\) is null and array_position\(authors, ''\) is null//"
# Couverture en http acceptée.
mutant check_couverture \
    "s/ and cover_url like 'https:\/\/%'//"
# Droit en trop pour anon.
mutant droit_anon \
    's/^grant usage on schema feuillet to authenticated;/grant usage on schema feuillet to authenticated, anon; grant select on feuillet.book to anon;/'
# Droit de vider les tables pour les comptes connectés.
mutant droit_truncate \
    's/^grant select, insert, update, delete on feuillet.saga, feuillet.book to authenticated;/grant all on feuillet.saga, feuillet.book to authenticated;/'
# RLS oubliée sur une table.
mutant rls_tomes \
    's/^alter table feuillet.read_volume enable row level security;//'
# Cascade retirée.
mutant cascade_tomes \
    '/foreign key \(book_id, user_id, kind\)/,/;/ s/on delete cascade//'
# Realtime : une table de feuillet manque à la publication.
mutant realtime_incomplet \
    's/add table feuillet.saga, feuillet.book, feuillet.read_volume;/add table feuillet.saga, feuillet.book;/'

# Tomes possédés : mêmes protections que les tomes lus, sur la migration qui crée leur table.
mutant possedes_lecture_ouverte \
    '/create policy "tomes possédés : lecture de ses lignes"/,/;/ s/using \(user_id = \(select auth.uid\(\)\)\)/using (true)/' \
    "$migration_tomes_possedes"
mutant possedes_insertion_ouverte \
    '/create policy "tomes possédés : insertion de ses lignes"/,/;/ s/with check \(user_id = \(select auth.uid\(\)\)\)/with check (true)/' \
    "$migration_tomes_possedes"
mutant possedes_sans_type \
    "s/check \(kind = 'MANGA'\)/check (kind in ('MANGA', 'ROMAN'))/" \
    "$migration_tomes_possedes"
mutant possedes_sans_rls \
    's/^alter table feuillet.owned_volume enable row level security;//' \
    "$migration_tomes_possedes"
mutant possedes_sans_cascade \
    '/foreign key \(book_id, user_id, kind\)/,/;/ s/on delete cascade//' \
    "$migration_tomes_possedes"
mutant possedes_droit_update \
    's/^grant select, insert, delete on feuillet.owned_volume to authenticated;/grant select, insert, update, delete on feuillet.owned_volume to authenticated;/' \
    "$migration_tomes_possedes"
mutant possedes_borne \
    's/check \(volume between 0 and 9999\)/check (volume >= 0)/' \
    "$migration_tomes_possedes"
mutant possedes_sans_index \
    's/^create index owned_volume_user_id_idx.*;$//' \
    "$migration_tomes_possedes"
mutant possedes_hors_realtime \
    's/^alter publication supabase_realtime add table feuillet.owned_volume;//' \
    "$migration_tomes_possedes"

# La migration touche un schéma qui ne lui appartient pas.
mutant objet_dans_public \
    's/^create schema feuillet;/create schema feuillet; create table public.intrus (id integer);/'

if [ "$echecs" -ne 0 ]; then
    echo "$echecs mutant(s) non détecté(s)." >&2
    exit 1
fi
echo "Tous les mutants sont détectés."
