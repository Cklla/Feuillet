# Feuillet

Application Android personnelle pour suivre ses lectures, romans et manga : à lire, en cours, lu ou
abandonné. On cherche un livre par son titre français, on l'ajoute, et la bibliothèque se retrouve
sur tous ses appareils grâce à Supabase.

## Fonctionnalités

- **Bibliothèque** filtrable par statut, par type (romans, manga) et par saga, avec des puces d'année
  pour les livres lus ou abandonnés.
- **Recherche par titre français** dans le catalogue de la BnF (livres) et MangaBaka (manga), avec
  Google Books en secours. Le type de chaque résultat est affiché, et un même titre qui existe en
  roman et en manga donne deux résultats distincts.
- **Fiche d'un livre** : statut, année de lecture, note sur 5, format possédé (papier, numérique ou
  les deux), notes libres et résumé en français. Quand la BnF n'en a pas, le résumé anglais est
  traduit à la demande.
- **Manga** : une série par entrée, avec ses tomes à cocher, le prochain tome à lire et un « +1 »
  depuis la bibliothèque.
- **Sagas** : les romans d'une saga se regroupent sur une fiche qui montre la progression.
- **Statistiques et récap annuel** : lectures par année et par type, puis, du 25 décembre au
  31 janvier, un bilan de l'année avec une notification et un récap en images.

## Captures d'écran

| Bibliothèque | Recherche | Aperçu | Fiche roman |
|:---:|:---:|:---:|:---:|
| <img src="screenshots/bibliotheque.png" width="200" alt="Bibliothèque"> | <img src="screenshots/recherche.png" width="200" alt="Recherche"> | <img src="screenshots/apercu.png" width="200" alt="Aperçu avant ajout"> | <img src="screenshots/fiche-roman.png" width="200" alt="Fiche roman"> |

| Fiche manga | Saga | Statistiques | Compte |
|:---:|:---:|:---:|:---:|
| <img src="screenshots/fiche-manga.png" width="200" alt="Fiche manga"> | <img src="screenshots/saga.png" width="200" alt="Saga"> | <img src="screenshots/statistiques.png" width="200" alt="Statistiques"> | <img src="screenshots/compte.png" width="200" alt="Compte"> |

## Stack technique

| Domaine | Choix |
|---|---|
| Langage / UI | Kotlin 2.2, Jetpack Compose (Material 3, thème sombre), Navigation Compose |
| Persistance locale | Room |
| Réseau | Retrofit + OkHttp, kotlinx.serialization ; XML de la BnF lu avec `XmlPullParser` |
| Injection de dépendances | Hilt |
| Arrière-plan | WorkManager (envoi des écritures en attente, notification du récap) |
| Cloud | Supabase (Postgres, Auth par jeton Google, Realtime, Edge Functions), via supabase-kt |
| Images | Coil |
| Tests | JUnit4 + kotlinx-coroutines-test, avec des fakes ; `deno test` pour les fonctions |

## Architecture

MVVM, avec le repository comme source de vérité :

```
UI (Compose) ↔ ViewModel ↔ Repository ─┬─ Room (cache local, hors ligne)
                                       ├─ Supabase (synchro, schéma feuillet)
                                       └─ Retrofit (BnF, MangaBaka)
                                          Edge Functions (Google Books, traduction)
```

- L'interface ne lit que Room, même en ligne : l'affichage est immédiat et l'app marche hors ligne.
- Les écritures vont d'abord dans Room, puis une file d'attente les envoie à Supabase dès que le
  réseau est là. Un miroir Realtime relit les données quand elles changent ailleurs.
- Les appels qui demandent une clé secrète (Google Books, traduction) passent par des Edge
  Functions : aucune clé n'est embarquée dans l'application.

Les résumés viennent de la BnF (Licence ouverte). MangaBaka fournit l'identité des manga (titre,
couverture, nombre de tomes, synopsis anglais), Google Books les couvertures de romans et les
résultats de secours.

## Installation

**Prérequis** : JDK 25 (voir `gradle/gradle-daemon-jvm.properties`), SDK Android avec la plateforme
37 (`minSdk` 24), un projet [Supabase](https://supabase.com/) avec le fournisseur Google activé, un
client OAuth Google *Web* et un client *Android*.

1. **Cloner** : `git clone https://gitlab.com/Cklla/feuillet.git`
2. **Configuration** : dans `local.properties` (ignoré par git) :
   ```properties
   sdk.dir=/chemin/vers/le/sdk/android
   SUPABASE_URL=https://votre-projet.supabase.co
   SUPABASE_PUBLISHABLE_KEY=sb_publishable_…
   GOOGLE_WEB_CLIENT_ID=identifiant_client_web_google
   ```
   Seules l'URL et la clé publishable entrent dans l'application ; la sécurité repose sur la sécurité
   par ligne de Postgres.
3. **Supabase** : appliquer `supabase/migrations/` dans l'éditeur SQL. La migration crée un schéma
   dédié `feuillet` (tables `saga`, `book` et `read_volume`) avec ses droits, sa sécurité par ligne
   et sa publication Realtime, sans toucher aux autres schémas. Il faut ensuite ajouter `feuillet`
   aux schémas exposés de l'API (Settings → API → Exposed schemas), sans retirer ceux déjà présents.
4. **Edge Functions** : déployer `feuillet-google-books` et `feuillet-traduction` (`verify_jwt =
   true`). Leurs secrets se posent dans Supabase, par exemple `FEUILLET_GOOGLE_BOOKS_API_KEY` pour
   Google Books, et ne sont jamais versionnés.
5. **Google Cloud** : déclarer sur des clients OAuth *Android* le package `fr.cklla.feuillet` et le
   SHA-1 de chaque clé de signature utilisée (`./gradlew signingReport`, plus celui de Play App
   Signing pour un build du Play Store).
6. **Lancer** : `./gradlew assembleDebug`, ou Run ▶ dans Android Studio.

### Build de release

Le build de release est signé si un fichier `keystore.properties` (non versionné) existe à la racine
avec `storeFile` (chemin absolu, ou relatif à la racine du dépôt), `storePassword`, `keyAlias` et
`keyPassword` ; il exige alors aussi `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY` et
`GOOGLE_WEB_CLIENT_ID` dans `local.properties`. Sans `keystore.properties`,
`./gradlew assembleRelease` produit un APK non signé.

```
./gradlew assembleRelease   # APK
./gradlew bundleRelease     # bundle pour le Play Store
```

Distribuée par le Play Store, l'application est signée par la clé que Google gère : c'est son
empreinte SHA-1 (Play Console, « Intégrité de l'application »), et non celle du keystore local, qui
doit figurer sur un client OAuth Android. Chaque envoi exige un `versionCode` supérieur au précédent
(`app/build.gradle.kts`).

## Sauvegarde

Le plan gratuit de Supabase n'a pas de sauvegarde automatique, et le projet est partagé avec d'autres
applications. Un export quotidien des données, schéma `feuillet` compris, est fait par le job de
sauvegarde du projet partagé, qui vit hors de ce dépôt. Il ne contient pas les comptes
(`auth.users`).

## Tests

```bash
./gradlew testDebugUnitTest            # application
deno test --no-lock supabase/functions # Edge Functions
supabase/tests/lancer.sh               # isolation entre comptes, droits, bornes (Docker)
supabase/tests/mutants.sh              # vérifie que ces tests détectent une règle retirée
```

Les tests de l'application portent surtout sur la logique pure (recherche en français, conversions,
filtres, prochain tome, statistiques, récap), les repositories et les ViewModels. Les analyseurs de
la BnF et de MangaBaka sont testés sur des réponses réelles enregistrées.

## Structure du projet

```
app/src/main/java/fr/cklla/feuillet/
├── data/           # Room, clients distants (BnF, MangaBaka, Supabase), recherche, synchro
├── di/             # Modules Hilt
├── domain/         # Modèles, interfaces de repository, cas d'usage, logique pure
├── notification/   # Canal, Worker et notification du récap
└── ui/             # Écrans Compose, navigation, thème
supabase/
├── migrations/     # Schéma `feuillet`, droits, sécurité par ligne, Realtime
├── functions/      # Edge Functions `feuillet-google-books` et `feuillet-traduction`
└── tests/          # Tests SQL d'isolation et de régression
```

## Choix techniques

- **Schéma Postgres dédié** : `feuillet` vit à part dans un projet Supabase partagé. L'app n'écrit
  jamais ailleurs, et la déconnexion est locale pour ne pas fermer les sessions des autres apps.
- **Catalogues français** : la recherche interroge la BnF plutôt que des bases en anglais ou en
  japonais, pour que le titre français soit celui qu'on trouve.
- **Pas de clé dans l'APK** : les clés Google Books et de traduction restent dans des secrets
  Supabase, derrière des fonctions qui vérifient le jeton de l'utilisateur.
- **Traduction sans relais** : l'app envoie une source et un identifiant, jamais un texte. La
  fonction relit elle-même le synopsis avant de le traduire.
- **UUID générés côté client** : un même identifiant dans Room et Supabase, donc des écritures hors
  ligne sans conflit.

## Limites connues

- Les résumés français de la BnF n'existent que pour une partie des notices, surtout les éditions
  récentes ; sinon le résumé anglais est traduit, ou l'écran indique qu'il n'y en a pas.
- Le nombre de tomes d'un manga vient de l'édition japonaise et reste vide tant que la série est en
  cours : on le corrige à la main sur la fiche.
- La recherche de manga est limitée à 30 requêtes par minute (MangaBaka).
- Pas de light novels, pas de mode clair, pas de version tablette.
- Une connexion est nécessaire pour chercher et synchroniser ; le reste marche hors ligne.

## Sources

[Bibliothèque nationale de France](https://catalogue.bnf.fr/) (catalogue général, Licence ouverte),
[MangaBaka](https://mangabaka.org/) et ses fournisseurs d'origine (usage personnel et non
commercial), Google Books. Ces mentions figurent aussi sur l'écran Compte.

## Confidentialité

Voir [PRIVACY.md](PRIVACY.md).

## Licence

Projet personnel, usage privé.
