## Sprint06B — état courant

06A est fusionné PR#36/main3476fb1, qualification physique finale réussie :9 tests
persistance,1 UI opt-in,114 instrumentés actifs et14 ignorés ; voir la PR pour les
preuves finales. Les mentions historiques d'attente ci-dessous sont conservées.
06B ajoute Room8 et le registre local, activation réelle distincte désactivée par
défaut, worker unique sans réseau et notification générique secrète. Aucune activation
du profil personnel ou notification réelle de test autorisée. Les garanties, limites
et procédures sont dans [REMINDER_DELIVERY](REMINDER_DELIVERY.md). Pas d'exactement
une fois ; consommation avant appel, reprise incertaine sans rejeu. FSRS-6/quotidien,
sauvegardesv1/v2, budgets et backend inchangés. PR06B en brouillon, aucun07/08.

# Sécurité et confidentialité

## Implémenté

- Accès réseau Android uniquement pour le serveur personnel explicitement configuré
  et activé ; micro explicite au premier plan, aucune permission stockage large.
- Room dans l'espace privé de l'app, allowBackup=false et règles XML explicites
  excluant tous les domaines cloud/transfert appareil (Android 12+) et backup ancien.
- Export à l'initiative de l'utilisateur, suppression locale confirmée.
- API Bearer avec comparaison constante, secret >=32 caractères sans défaut.
- SQLite paramétré, UUID validés, texte borné, schémas stricts, révisions optimistes.
- Authentification de toutes les routes de données et de disponibilité.
- Pas de télémétrie ni appel cloud implicite ; Uvicorn est lancé sans access-log.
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

Le Bearer Android est chiffré AES-GCM avec une clé Android Keystore non exportable ;
l’origine normalisée est liée par AAD. Room ne stocke que le ciphertext. Le champ
UI est masqué, non sauvegardé avec l’état ; erreurs, diagnostics et exports n’exposent
ni jeton ni réponse privée. Oublier le serveur retire sa configuration sans effacer
les notes. Les sauvegardes Android restent désactivées.

Le client exige HTTPS, TLS système et validation du nom d’hôte. Toutes les redirections
sont refusées. Debug uniquement : HTTP vers le littéral 127.0.0.1 autorisé par XML
et validateur pour ADB reverse ; aucun HTTP distant/Tailscale, même en debug. Release :
aucune exception HTTP. Timeouts 10 s, réponse bornée à 256 KiB. Tester la connexion
est une action explicite qui contacte /ready sans envoyer de découverte.

Les notes préexistantes ne sont jamais inscrites sans consentement. La destination
est fixée par capture/opération : changer l’URL ne transfère pas l’historique à un
autre serveur. Les suppressions sont authentifiées, conditionnées par révision et
conservent des tombstones durables. Les lignes masquées Android gardent leurs données
jusqu’à confirmation de suppression ; SQLite/WAL n’offre pas d’effacement forensique.

Tailscale Serve/HTTPS est documenté, non activé : aucune règle réseau, ACL, pare-feu,
Funnel ou serveur personnel modifié. Le Bearer reste obligatoire. Les noms DNS des
certificats peuvent être publiés par Certificate Transparency ; choisir un nom non
sensible. [Guide et limites](SYNCHRONIZATION.md).

L'API actuelle limite le texte après lecture JSON ; pour toute exposition distante,
placer un reverse proxy authentifié/TLS avec limite de corps 128 KiB, délais et
limites de fréquence. L'export entier peut consommer beaucoup de mémoire : prévoir
un export streaming pour les gros volumes. Aucun service n'est déployé publiquement.

Les dépendances sont fixées mais non auditées automatiquement dans cette session.
Dependabot et pip check sont configurés ; ils ne remplacent pas un audit CVE.
Les migrations Room 1→2 et SQLite user_version 1→2 sont versionnées et testées ;
aucune migration destructive ni purge de tombstones.

## Traitement IA facultatif — Sprint 02

Configuration administrative et accord utilisateur distincts, IA désactivée par défaut.
Un fournisseur cloud (même derrière une passerelle privée) exige un consentement distant.
Anciennes captures exclues de l’automatisation ; analyse manuelle précise uniquement.
L’empreinte du fournisseur invalide l’accord après changement. Les notes n’ont aucun
contrôle sur les destinations ou secrets. Aucun outil réseau donné au modèle.

Le client refuse redirections, credentials dans l’URL, métadonnées cloud/link-local
et destinations interdites ; résolution contrôlée et adresse épinglée, TLS système.
Cloud HTTPS public par défaut ; passerelle privée uniquement par opt-in administratif,
sans retirer le consentement cloud. Self-hosted privé explicitement configuré permis.
Les URL privées restent sensibles ; ne pas publier de diagnostic personnel.

Aucun prompt, texte, réponse brute ou clé journalisé. Erreurs publiques à codes fixes.
Les secrets restent hors Git (fichier protégé recommandé), sans découverte automatique
des clés/services personnels. Quotas, timeout absolu, taille et retries bornés limitent
les coûts sans garantir leur montant exact. Publication vérifiée après réseau ;
correction humaine jamais écrasée par régénération. L’extraction n’est pas une
vérification factuelle. Les citations et la confiance ne prouvent pas la vérité.

Résultats Android sans cache durable, effacés de l’écran en arrière-plan/à la sortie ;
source disponible hors ligne. Suppression SQL de contenu non synonyme d’effacement
forensique des pages/WAL/backups. Sauvegarder/restaurer conformément à
[AI_PIPELINE](AI_PIPELINE.md), protéger aussi l’historique de corrections.

## Exception Python HTTP sur Tailscale — Sprint 02B

L’autorisation administrative MEMOPOUSSE_AI_TAILSCALE_HTTP_ADDRESS, vide par défaut,
porte sur une IPv4 CGNAT exacte et le même hôte littéral dans l’URL self_hosted.
Elle n’autorise ni toute la plage, ni les fournisseurs cloud, ni 100.100.100.200.
Toutes les adresses résolues doivent correspondre ; pas de seconde résolution avant
connexion, pas de redirection. Les autres protections réseau et la politique Android
HTTPS sont inchangées. Le tunnel chiffré doit être constaté par l’opérateur : une IP
100.64.0.0/10 n’est pas une preuve de Tailscale, et HTTP public n’équivaut pas à HTTPS.

L’empreinte de consentement inclut cette exception lorsqu’elle est configurée ;
aucun accord implicite supplémentaire. Le timeout maximal self_hosted devient 1200 s
(défaut 30, cloud 120), avec lease correspondante et arrêt gracieux worker adapté.
La qualification Qwen a utilisé uniquement des fixtures autorisées, sans modification
des services personnels ; [résultats et limites](QWEN_LIVE_QUALIFICATION.md).

## Audio Sprint 03

RECORD_AUDIO demandé uniquement au clic ; arrêt au passage en arrière-plan, aucune
écoute au lancement. Fichiers privés, pas de binaire SQLite, deux minutes/8 Mio.
Aucune master key LiteLLM dans Android : Android → backend Bearer → worker STT → moteur.
Le fournisseur réel, pas le lieu du proxy, détermine le consentement cloud.
Le changement d’empreinte arrête le travail jusqu’à accord explicite ; aucun envoi des
anciennes notes. TLS système, pas de redirections ni DNS rebinding. Pas de logs audio,
transcriptions, payloads ou clés. Le silence détecté ne devient jamais un récit fabriqué.

Upload streaming borné, format inspecté/décodé sous timeout et sans protocole réseau
ni référence de piste externe. UUID/hash idempotents, chemins générés côté serveur,
quota 256 Mio, file/budget/concurrence limités. Tombstones persistants, token de lease
et garde de destination empêchent les réponses tardives. Le nettoyage des orphelins
ne concerne que les fichiers générés non référencés âgés de plus de 24 h.

La suppression MemoPousse ne garantit pas la suppression des rétentions d’un fournisseur.
Préférer une clé virtuelle STT limitée et un modèle autohébergé. Faster-whisper exige un
modèle local explicitement installé et n’utilise CUDA que sur configuration explicite.
[Guide LiteLLM](LITELLM_INTEGRATION.md) : réseau hôte Docker jamais activé automatiquement.

## Whisper local 03B

Poids Small/Medium préexistants utilisés en lecture, révisions et SHA-256 contrôlés,
aucun GPU occupé ni service Qwen/LiteLLM touché. Runtime hors ligne : model.bin,
config.json et tokenizer.json locaux obligatoires avant import du moteur. Cela ferme
le fallback tokenizer distant de faster-whisper malgré local_files_only=True.
Modèles, corpus vocal, bases, registres et sorties restent hors Git. Aucun audio privé,
cloud, appel Qwen ou ERNIE dans cette campagne. Une défaillance acoustique ne crée
jamais une capture : correction et approbation humaines restent indispensables.

Migration SQLite v5 additive, paramètres publics sans secret ni chemin retournés ;
changement de profil/révision/paramètres invalide la destination antérieure plutôt que
réutiliser son consentement. Le préfiltre n'efface pas une voix faible non nulle.
Budget 24/24 strict, erreurs comprises ; scripts de test opt-in et séquentiels,
aucune remise à zéro autorisée. Registre privé sous /tmp, donc à conserver avant
nettoyage du temporaire. Notes personnelles du téléphone vérifiées intactes, ADB -r,
aucune désinstallation, aucun réglage global ni exposition publique.

## Sprint 04A — pédagogie strictement locale

Cartes, réponses et événements restent dans Room privé, sans nouveau réseau,
permission, secret ou export. Ils peuvent contenir des données sensibles ; aucune
journalisation de contenu. La suppression d'une source retire aussi les instantanés
d'évaluation via transaction/cascades contrôlées, y compris avant un tombstone distant.
La suppression d'une carte conserve source et audio. Les pages/WAL ne garantissent
pas l'effacement forensique. Édition optimiste, premier choix d'évaluation idempotent,
historique non réécrit. Tests exclusivement synthétiques dans des bases distinctes
ou sur UUID explicitement enregistrés. Aucun budget Whisper/Qwen/cloud consommé.
La conservation privée des quatre voix humaines précédentes reste obligatoire.


## Sauvegardes explicites 04B-1

Le JSON pédagogique est non chiffré : SHA-256 détecte une altération accidentelle mais ne garantit ni authenticité ni confidentialité. SAF est choisi explicitement ; un fournisseur cloud peut synchroniser le document, avertissement affiché. Liste blanche excluant secrets, configuration réseau, chemins, médias, outbox, tombstones, STT/IA et budgets. Les textes eux-mêmes restent sensibles. Import strict borné, preview sans mutation, collisions refusées, confirmation puis transaction avec rollback ; aucun réseau activé. Voir [BACKUP_RESTORE](BACKUP_RESTORE.md).

## Propositions de cartes — 04B-2

Le consentement d'extraction n'autorise pas la génération de cartes. Action explicite
par connaissance vérifiée, destination/modèle affichés, accord distant supplémentaire
pour le cloud. Cards désactivé par défaut. Pas de fournisseur choisi par le contenu,
pas d'outil LLM, secret/payload/réponse brute journalisé, ni nouveau cloud implicite.
Transport IA existant conservé : TLS, origine, DNS rebinding, métadonnées interdites,
redirections interdites, taille et timeout bornés. Quotas et tentatives persistants.

La carte et sa provenance sont locales, acceptées individuellement. Une citation
exacte n'est pas une preuve logique/factuelle. Les courses HTTP/Room ne sont pas une
transaction distribuée ; les limites et l'invalidation sont documentées dans
AI_CARD_PROPOSALS. Sauvegarde v2 sans URL, clés, cache de propositions ni audio,
non chiffrée et sans garantie d'authenticité par son SHA-256.

## Rappels — préparation06A

Accord applicatif désactivé par défaut et indépendant des permissions Android, IA,
audio et sync. Préférences sans payload pédagogique, hors Room/archives/system backup,
lecture/écriture bornées et fail-closed. Fichier absent =désactivé ; fichier corrompu
ou futur =erreur visible, pas d'activation implicite. Aucune notification/alarme/worker
ou permission ajoutée. Le futur registre de délivrance devra réserver durablement la
période et revérifier le consentement : l'éligibilité seule n'est pas un verrou.
Voir REMINDER_POLICY. Les tests utilisent uniquement des espaces synthétiques UUID.
