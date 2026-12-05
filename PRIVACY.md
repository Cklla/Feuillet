# Politique de confidentialité

Feuillet est une application personnelle de suivi de lecture, distribuée seulement à quelques
testeurs invités (test interne sur le Play Store), sans publication publique : ce document décrit les
données traitées pour toute personne qui l'utilise.

## Données traitées

- **Compte Google** (connexion Google, puis Supabase Auth) : identifiant de compte et adresse
  e-mail. Ils servent uniquement à identifier l'utilisateur et à cloisonner ses données.
- **Suivi de lecture** : titres, auteurs, éditeurs, ISBN, couvertures (adresses), résumés, statuts,
  années de lecture ou d'abandon, notes personnelles, notes libres, formats possédés, sagas et
  tomes de manga lus.
- **Termes de recherche** : ce qui est tapé dans l'écran Recherche est envoyé aux sources
  ci-dessous pour renvoyer des résultats. L'application ne les conserve pas.

Aucune autre donnée n'est demandée : pas de géolocalisation, pas de contacts, pas d'identifiant
publicitaire, pas de statistiques d'usage ni de rapport de plantage envoyés à un tiers.

## Stockage

- Le suivi est stocké sur l'appareil (base locale) et synchronisé sur Supabase (Postgres hébergé),
  dans un schéma dédié à Feuillet où chaque ligne est rattachée à un compte. La sécurité par ligne
  (RLS) empêche un compte d'accéder aux données d'un autre, et les inscriptions sont limitées à une
  liste d'adresses autorisées.
- La session de connexion est stockée sur l'appareil, chiffrée avec une clé liée à l'appareil.
- Aucune donnée locale n'est incluse dans les sauvegardes Android ni dans les transferts
  d'appareil à appareil.
- La déconnexion est locale : elle efface la session et les données de cet appareil, sans fermer les
  sessions des autres applications ou appareils du même compte.

## Services tiers interrogés

- **BnF (catalogue général)** : reçoit les termes de recherche (titre, auteur, ISBN) depuis
  l'application, et voit l'adresse IP de l'appareil. Les résumés français de ses notices sont
  enregistrés dans le suivi avec leur date de récupération (Licence ouverte).
- **MangaBaka** : reçoit les termes de recherche des manga depuis l'application, et voit l'adresse IP
  de l'appareil. Ses titres, couvertures et résumés sont des données de tiers, utilisées à titre
  personnel et non commercial.
- **Google Books**, par une fonction Supabase (`feuillet-google-books`) : reçoit les termes de
  recherche en repli de la BnF et pour trouver une couverture. Aucun texte descriptif de Google Books
  (résumé, extrait) n'est enregistré ; seules les données bibliographiques et l'adresse de la
  couverture le sont.
- **Traduction automatique** : quand un résumé n'existe qu'en anglais, la fonction Supabase
  `feuillet-traduction` reçoit uniquement la source (`MANGABAKA` ou `GOOGLE_BOOKS`) et l'identifiant
  du livre chez cette source (pas un identifiant de Feuillet) ; elle relit elle-même le résumé à la
  source puis l'envoie à **Anthropic** pour traduction. Aucune donnée de compte n'est transmise à
  Anthropic. Les résumés traduits à partir de MangaBaka sont enregistrés ; ceux de Google Books ne le
  sont jamais.
- **Serveurs d'images** des sources : les couvertures sont chargées directement depuis leurs
  adresses ; ces serveurs voient donc l'adresse IP de l'appareil.
- **Supabase** (authentification, base, fonctions) et **Google** (connexion) : voir plus haut.

Aucune vente, aucun partage à des fins publicitaires, aucun traceur.

## Conservation et suppression

Les données sont conservées tant que le compte est utilisé. Retirer un livre de la bibliothèque le
supprime de l'appareil et du serveur. Pour une suppression complète du compte et des données
associées, écrire à l'adresse ci-dessous.

## Contact

contact@cklla.fr
