# Synchronisation 01B — téléphone vers serveur personnel

## Contrat et garanties

Android conserve la source originale et crée un UUID une fois. Le serveur reçoit
les créations et suppressions ; rien n’est téléchargé automatiquement vers Room.
Les corrections faites dans l’API restent distantes. Aucun compte multi-utilisateur,
conflit fusionné, changement local de texte ou synchronisation multi-appareils.
Les dates Android restent celles de capture ; les dates backend sont celles de
réception/création serveur. Elles ne remplacent jamais les dates locales.

La capture est toujours locale d’abord. Quand la synchronisation est activée,
Room écrit capture + CREATE dans une transaction. Une erreur annule les deux et
le ViewModel garde le brouillon. L’outbox référence la ligne Room sans copie du texte.
Une réussite réseau n’est acquittée qu’après validation du protocole, de l’UUID,
source, langue, texte, révision et dates. L’export ne contient que les découvertes
visibles, jamais la configuration, le jeton ou son ciphertext.

## Configuration et consentement

Paramètres → Serveur personnel : saisir une origine HTTPS (sans chemin, query,
fragment ou identifiant), un Bearer de 32 à 512 caractères ASCII sans espace,
choisir l’activation puis Enregistrer le serveur. Tester la connexion n’envoie
aucune découverte ; il contacte /ready avec authentification et exige
`status=ready` et `sync_protocol=1`.

Les anciennes notes et celles capturées avec la sync désactivée restent LOCAL_ONLY.
La case « Envoyer aussi les découvertes actuellement sur ce téléphone » est décochée
par défaut. La cocher lors de l’enregistrement inscrit explicitement ces notes,
atomiquement, pour le serveur sélectionné. Les notes déjà liées à un autre serveur
ne sont pas réaffectées. Ne jamais activer cette case pour un backend de test si
le téléphone contient des notes privées à conserver uniquement sur l’appareil.

Chaque capture/opération conserve son origine normalisée. Modifier l’URL ne dirige
jamais les anciennes opérations vers le nouveau serveur. Reconfigurer l’ancienne
origine et son jeton les reprend. Changer uniquement le jeton réessaie les erreurs
auth/TLS/transitoires de cette origine ; un conflit reste bloqué automatiquement.
Une origine désigne une base serveur stable : ne pas la réutiliser avec une autre
base vide en supposant que les notes déjà acquittées seront réenvoyées.

Désactiver suspend les futurs appels ; un appel déjà engagé peut se terminer vers
son origine initiale. Les opérations restent persistantes. Oublier le serveur
retire sa configuration et son jeton chiffré, sans supprimer les notes/outbox.
« Synchroniser maintenant » est une demande explicite : elle remet les échéances
à zéro, renouvelle l’identité locale de l’opération (pas l’UUID de capture), et peut
revérifier un conflit avec le même UUID de capture et la même révision,
sans aucune possibilité d’écrasement automatique.

## États

| État Room | Signification | Reprise |
|---|---|---|
| LOCAL_ONLY | Aucun accord d’envoi pour cette capture | Inscription explicite |
| PENDING | Opération persistante non confirmée | Automatique |
| RETRY_WAIT | Tentative réservée ou erreur réseau/5xx | Backoff automatique |
| SYNCED | Création validée à distance, pas d’opération en attente | Copie locale conservée |
| AUTH_REQUIRED | Bearer refusé/manquant ou Keystore indisponible | Reconfigurer le jeton |
| CONFLICT | UUID/source/révision incompatible, ou UUID déjà supprimé | Examiner le serveur ; aucune fusion |
| ERROR | TLS, URL ou réponse incompatible | Corriger la configuration/serveur |

SYNCING n’est pas persisté : un travail interrompu reste honnêtement en attente.
Le nombre d’opérations inclut les suppressions masquées et les destinations inactives.
Un badge discret apparaît dans Mémoire. Le résumé conserve le type de la dernière
erreur, sans réponse HTTP brute ni donnée privée. La date de dernier envoi n’avance
qu’après un acquittement valide, et est remise à zéro lors d’un changement d’origine.

## Travail différé et interruptions

WorkManager 2.10.5, contrainte CONNECTED, travail ponctuel unique en chaîne
APPEND_OR_REPLACE pour ne pas perdre un réveil pendant une tentative. Le retour au
premier plan ajoute au besoin un travail KEEP. Une demande manuelle REPLACE peut
remplacer le travail différé ; les opérations en Room restent intactes.
Un mutex applicatif sérialise aussi le rattrapage périodique unique (15 minutes,
horaire non garanti). Aucun service de premier plan permanent ni boucle réseau.

Chaque lot traite au plus 100 opérations éligibles. Les tentatives et échéances
sont persistées avant transmission : 30 s, 60 s, 120 s, etc., plafond 6 h.
WorkManager ajoute son propre backoff exponentiel. Les erreurs nécessitant une
action ne produisent pas de boucle ; aucune notification d’erreur répétitive.
Les délais de connexion/lecture valent 10 s et le corps de réponse est borné à
256 KiB (deux champs texte JSON de 20 000 caractères échappés compris). Une réponse perdue entraîne le même POST avec le même UUID.

WorkManager persiste ses travaux au redémarrage système et à la mort ordinaire du
processus. Android inhibe les tâches après un force-stop explicite de l’utilisateur
jusqu’à réouverture de l’app : Room conserve quand même toute la file. Le retour
au premier plan relance le rattrapage. Ne pas promettre un délai exact sous Doze,
économie de batterie ou restrictions spécifiques au fabricant.

## Suppression et concurrence

Une suppression utilisateur masque immédiatement la note. Pour une note LOCAL_ONLY,
elle peut être retirée directement. Pour toute note inscrite à une destination,
un DELETE remplace CREATE dans la transaction, avec un nouvel ID d’opération.
Même une création non confirmée peut avoir atteint le serveur : le DELETE est donc
toujours conservé jusqu’à un accusé de tombstone valide. Un accusé tardif du CREATE
est ignoré si l’ID d’opération a changé. Les échecs d’une ancienne configuration
sont aussi ignorés si son epoch a été remplacé : un ancien 401 ne peut pas rebloquer
un jeton corrigé. Une relance manuelle invalide de même les réponses en vol. La ligne masquée conserve la source et la
révision nécessaires jusqu’à confirmation, puis capture/outbox sont retirées.

`POST /api/v1/sync/tombstones` réserve durablement l’UUID, même absent côté serveur.
SQLite BEGIN IMMEDIATE sérialise créations, éditions et suppressions :

- Si la création gagne, le tombstone vérifie sa révision et la supprime.
- Si le tombstone gagne, une création tardive reçoit 410 et ne ressuscite rien.
- Si la réponse est perdue, répéter la suppression renvoie un accusé identique.
- Une modification distante portant la révision à 2 produit 409 face à une
  suppression connue en révision 1. Aucun texte n’est écrasé ou supprimé.

Résolution de conflit : conserver la copie locale (aucun téléchargement/fusion),
examiner explicitement la version distante avec les outils du backend. Pour décider
une suppression distante malgré son édition, l’opérateur peut soumettre un tombstone
avec la révision actuelle après examen ; le téléphone peut ensuite revérifier
l’acquittement avec Synchroniser maintenant. Un tombstone déjà présent est une
confirmation sûre même si la révision du téléphone est ancienne. Aucun bouton ne
force une nouvelle révision ni ne contourne 409. Les tombstones serveur n’expirent
pas ; les purger permettrait une résurrection lors d’un ancien retry.

## Migrations et sauvegardes

Room 1 → 2 : quatre colonnes ajoutées aux captures (état, destination, révision,
suppression logique), tables sync_outbox et sync_config. UUID, source, langue,
dates et processingStatus sont conservés. Toutes les anciennes lignes restent
LOCAL_ONLY ; aucune inscription implicite. Schémas générés 1.json/2.json versionnés.
Aucune migration destructive ; une version inconnue doit échouer visiblement.

SQLite backend 1 → 2 (et ancien schéma v0 reconnu) : table sync_tombstones ajoutée
et user_version=2, dans une transaction. Les captures existantes restent intactes.
Redémarrer reproduit sans perte la même version. Sauvegarder/restaurer la base
complète avec captures ET tombstones (API SQLite backup ou service arrêté avec WAL
correctement pris en compte). Ne pas copier seulement captures ni oublier les WAL.

## Sécurité, développement et Tailscale

TLS et noms d’hôtes sont vérifiés par le système. Toutes les redirections sont
refusées ; jamais de Bearer envoyé à une autre origine. Pas de logger HTTP.
Le jeton est chiffré AES-GCM par une clé Android Keystore non exportable, avec
l’origine en données authentifiées. Le champ est masqué et n’est pas sauvegardé
avec l’état UI ; vide, il réutilise le jeton seulement pour la même origine.
Une restauration sans clé exige la saisie d’un nouveau jeton. Aucune télémétrie,
fournisseur IA, sauvegarde automatique ou permission micro.

La release refuse tout HTTP. Le debug autorise seulement le littéral 127.0.0.1,
via la politique réseau XML ET la validation d’URL. Exemple de test isolé :

```bash
adb -s SERIAL_AUTORISE reverse tcp:18098 tcp:18098
# Backend synthétique lié à 127.0.0.1:18098 sur le PC.
# Dans le debug : http://127.0.0.1:18098 et jeton synthétique, sans inscription des anciennes notes.
# Après les tests : Oublier le serveur, retirer les seules notes et fichiers synthétiques.
adb -s SERIAL_AUTORISE reverse --remove tcp:18098
```

Pour un serveur personnel, conserver Compose lié à 127.0.0.1:8098 avec un Bearer
explicite fort dans .env. Déploiement = un utilisateur. Une installation Tailscale
existante peut fournir HTTPS via Serve, sous le contrôle de son propriétaire :

```bash
# Exemple documentaire, à exécuter seulement après examen de la configuration existante.
tailscale serve --bg http://127.0.0.1:8098
tailscale serve status
```

Serve apporte le transport HTTPS, pas des limites applicatives de corps/fréquence :
prévoir le reverse proxy et les limites décrits dans SECURITY avant une exposition distante.
Utiliser ensuite l’origine HTTPS du nom DNS réellement attribué par Tailscale,
avec le même Bearer ; pas l’IP HTTP du tailnet. Serve reste privé au tailnet ;
ne pas activer Funnel ni ouvrir de port public. Vérifier les ACL/grants, l’accès
du téléphone et le certificat. Les noms des certificats HTTPS peuvent apparaître
dans les journaux publics Certificate Transparency : choisir un nom non sensible.
Aucune configuration Tailscale, règle réseau ou déploiement personnel modifié ici.
Sources : [Serve](https://tailscale.com/docs/reference/tailscale-cli/serve),
[HTTPS Tailscale](https://tailscale.com/docs/how-to/set-up-https-certificates),
[WorkManager](https://developer.android.com/jetpack/androidx/releases/work),
[politique réseau Android](https://developer.android.com/privacy-and-security/security-config),
[Keystore](https://developer.android.com/privacy-and-security/keystore).

## Tests reproductibles

Dans le venv backend dev, `python scripts/test-sync-adb.py SERIAL` compile, installe
et orchestre le backend isolé, les cinq phases instrumentées, la panne, le redémarrage
du seul processus, la reprise et le nettoyage. Le banc vérifie aussi le vrai
ServerViewModel, les notes préexistantes non envoyées, l’absence du jeton dans les
logs filtrés par PID et la suppression des fixtures. Il refuse de remplacer une
configuration serveur personnelle. Le test réseau est conditionnel dans la suite
instrumentée générale, et doit passer strictement dans ce banc dédié.

[Résultats observés et limites](ANDROID_VALIDATION.md).

## Compatibilité IA du Sprint 02

Sync reste en protocole 1. Le backend SQLite v3 annonce aussi ai_protocol=1 dans
/ready ; Android peut alors joindre captured_at (date d’origine avec fuseau) à
la création. Sans cette capacité, le payload précédent est conservé. Aucun UUID,
texte ou contrat tombstone ne change. Cette date permet d’exclure de l’IA automatique
les captures antérieures au consentement ; elle ne permet pas d’importer des éditions
distantes. La consultation des résultats IA est explicite et distincte de l’outbox.
