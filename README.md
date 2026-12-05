# Feuillet

Application Android personnelle de suivi de lecture : romans et manga, avec les statuts À lire,
En cours, Lu et Abandonné.

## Prérequis

- JDK 25 (celui qu'attend `gradle/gradle-daemon-jvm.properties`) ;
- SDK Android avec la plateforme 37 ;
- un fichier `local.properties` (non versionné) contenant `sdk.dir`, `SUPABASE_URL` et
  `SUPABASE_PUBLISHABLE_KEY`.

## Commandes

```
./gradlew testDebugUnitTest assembleDebug lintDebug
```

## Build de release

Le build de release est signé si un fichier `keystore.properties` (non versionné) existe à la racine
avec `storeFile` (chemin absolu, ou relatif à la racine du dépôt), `storePassword`, `keyAlias` et
`keyPassword` ; il exige alors aussi `SUPABASE_URL`,
`SUPABASE_PUBLISHABLE_KEY` et `GOOGLE_WEB_CLIENT_ID` dans `local.properties`. Sans `keystore.properties`,
`./gradlew assembleRelease` produit un APK non signé.

```
./gradlew assembleRelease   # APK
./gradlew bundleRelease     # bundle pour le Play Store
```

Distribuée par le Play Store, l'application est signée par la clé de signature gérée par Google : c'est
l'empreinte SHA-1 de cette clé (Play Console, « Intégrité de l'application »), et non celle du keystore
local, qui doit figurer sur un client OAuth Android. Chaque envoi exige un `versionCode` supérieur au
précédent (`app/build.gradle.kts`).

Les empreintes SHA-1 utilisées doivent être déclarées sur des clients OAuth Android du projet Google
Cloud, sans quoi la connexion Google est refusée.

## Limites connues

- Les résumés français viennent de la BnF et n'existent que pour une partie des notices (surtout les
  éditions récentes) ; sinon le résumé anglais est traduit à la demande, ou l'écran indique qu'aucun
  résumé n'est disponible.
- Le nombre de tomes d'un manga est celui de l'édition japonaise, vide tant que la série est en
  cours : il se corrige à la main sur la fiche.
- Les résumés Google Books ne sont jamais enregistrés : ils sont relus et retraduits à chaque
  déroulé.
- Une couverture de roman vient de Google Books ; un livre très récent peut en être dépourvu à
  l'ajout (un emplacement de remplacement s'affiche).
- La recherche de manga est limitée à 30 requêtes par minute (MangaBaka).
- Pas de light novels, pas de mode clair, pas de version tablette dédiée.
- L'application suppose une connexion pour rechercher et synchroniser ; la bibliothèque déjà
  chargée reste consultable hors ligne et les modifications attendent le retour du réseau.

## Intégration continue

Seule une analyse de vulnérabilités des dépendances tourne en CI, sur planification. Les tests
unitaires se lancent en local.
