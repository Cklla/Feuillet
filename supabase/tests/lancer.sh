#!/usr/bin/env bash
# Rejoue la migration puis les tests d'isolation sur un Postgres jetable (Docker), en deux passes :
# sans aucun droit par défaut (un GRANT oublié fait échouer les tests), puis avec tous les droits
# par défaut (un droit en trop non retiré fait échouer les tests).
# Usage : supabase/tests/lancer.sh
#
# MIGRATIONS_DIR (facultatif) : dossier de migrations à rejouer à la place de
# supabase/migrations. Sert à vérifier que les tests détectent une régression (politique,
# contrainte ou GRANT retiré dans une copie de la migration) sans toucher au vrai fichier : voir
# supabase/tests/mutants.sh.
set -euo pipefail

cd "$(dirname "$0")/../.."
migrations_dir="${MIGRATIONS_DIR:-supabase/migrations}"
conteneur="feuillet-test-rls-$$"
trap 'docker rm -f "$conteneur" >/dev/null 2>&1 || true' EXIT

# Garde-fou statique : la migration s'exécute une fois, à la main, sur un projet partagé avec
# Pellicule et Cartouche. Aucune instruction destructive ni changement de droits par défaut
# (commentaires `--` ignorés).
if sed 's/--.*$//' "$migrations_dir"/*.sql \
    | grep -inE '\b(drop|truncate)\b|\bdelete[[:space:]]+from\b|alter[[:space:]]+default[[:space:]]+privileges'; then
    echo "Instruction interdite dans les migrations (voir lignes ci-dessus)." >&2
    exit 1
fi

executer() {
    docker exec -i "$conteneur" psql -U postgres -v ON_ERROR_STOP=1 -q <"$1"
}

# Catalogue de ce qui n'appartient pas à Feuillet : structure, droits, politiques des schémas
# `public`, `cartouche` et `auth`, et contenu de la publication Realtime hors `feuillet`.
instantane() {
    # pg_dump ajoute un jeton aléatoire (`\restrict`) à chaque sortie : exclu de la comparaison.
    docker exec "$conteneur" pg_dump -U postgres -s -x -n public -n auth -n cartouche \
        | grep -vE '^\\(un)?restrict '
    docker exec "$conteneur" psql -U postgres -At -c \
        "select n.nspname, c.relname, c.relacl, c.relrowsecurity from pg_class c join pg_namespace n on n.oid = c.relnamespace where n.nspname in ('public', 'auth', 'cartouche') order by 1, 2"
    docker exec "$conteneur" psql -U postgres -At -c \
        "select nspname, nspacl from pg_namespace where nspname in ('public', 'auth', 'cartouche') order by 1"
    docker exec "$conteneur" psql -U postgres -At -c \
        "select schemaname, tablename from pg_publication_tables where pubname = 'supabase_realtime' and schemaname <> 'feuillet' order by 1, 2"
}

# Une passe complète sur un conteneur neuf ; arguments : fichiers de simulation à jouer avant
# la migration.
passe() {
    docker run -d --name "$conteneur" -e POSTGRES_PASSWORD=test postgres:18 >/dev/null
    until docker exec "$conteneur" pg_isready -U postgres >/dev/null 2>&1; do sleep 1; done
    sleep 2

    for simulation in "$@"; do
        executer "$simulation"
    done
    local avant apres
    avant="$(instantane)"

    for migration in "$migrations_dir"/*.sql; do
        executer "$migration"
    done

    apres="$(instantane)"
    if [ "$avant" != "$apres" ]; then
        echo "La migration a modifié public, cartouche, auth ou la publication Realtime :" >&2
        diff <(echo "$avant") <(echo "$apres") >&2 || true
        exit 1
    fi

    executer supabase/tests/rls.sql
    executer supabase/tests/rls_tomes_possedes.sql
    docker rm -f "$conteneur" >/dev/null
}

echo "Passe 1 : aucun droit par défaut"
passe supabase/tests/00_simulation_supabase.sql
echo "Passe 2 : tous les droits par défaut"
passe supabase/tests/00_simulation_supabase.sql supabase/tests/01_droits_par_defaut.sql
