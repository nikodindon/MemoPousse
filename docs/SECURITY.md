# Sécurité et confidentialité

## Implémenté

- Aucun accès réseau Android, aucun micro, aucune permission stockage large.
- Room dans l'espace privé de l'app, allowBackup=false et règles XML explicites
  excluant tous les domaines cloud/transfert appareil (Android 12+) et backup ancien.
- Export à l'initiative de l'utilisateur, suppression locale confirmée.
- API Bearer avec comparaison constante, secret >=32 caractères sans défaut.
- SQLite paramétré, UUID validés, texte borné, schémas stricts, révisions optimistes.
- Authentification de toutes les routes de données et de disponibilité.
- Pas de télémétrie ni appel cloud ; Uvicorn est lancé sans access-log.
- Docker non-root, capacités supprimées, filesystem en lecture seule hors volume.
- Compose lie le port uniquement au loopback ; aucune modification d'infrastructure.

## Limites

Un jeton = accès à toute la base d'un déploiement mono-utilisateur. Ne pas partager
un déploiement entre utilisateurs ; une évolution devra ajouter identité et filtres
owner à chaque opération. Tailscale seul n'est pas une authentification.

Les bases et exports ne sont pas chiffrés par l'application ; protection par OS,
verrouillage/chiffrement du téléphone, droits de fichiers et disque chiffré hôte.
Les sauvegardes de volumes sont à gérer et à protéger par l'opérateur. La suppression
SQL logique ne garantit pas l'effacement forensique des pages, WAL et anciennes
sauvegardes. Les applications de documents choisies peuvent transférer un export
vers un cloud ; ce choix relève de l'utilisateur.

Aucune application Android n'enregistre encore de jeton. Avant la sync : URL HTTPS
validée, refus des redirections vers un hôte différent, jeton chiffré avec Android
Keystore, pas de désactivation de validation TLS ni exception HTTP globale.

L'API actuelle limite le texte après lecture JSON ; pour toute exposition distante,
placer un reverse proxy authentifié/TLS avec limite de corps 128 KiB, délais et
limites de fréquence. L'export entier peut consommer beaucoup de mémoire : prévoir
un export streaming pour les gros volumes. Aucun service n'est déployé publiquement.

Les dépendances sont fixées mais non auditées automatiquement dans cette session.
Dependabot et pip check sont configurés ; ils ne remplacent pas un audit CVE.
La base backend a un schéma initial, pas encore un framework de migration.
