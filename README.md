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

## Intégration continue

Seule une analyse de vulnérabilités des dépendances tourne en CI, sur planification. Les tests
unitaires se lancent en local.
