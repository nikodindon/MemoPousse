# ADR 0003 — captures, travaux IA et mémoire structurée séparés

Sprint 02, autorisé après c6efd2c. La capture originale et le protocole de synchronisation
restent indépendants du modèle. Un worker Python séparé lit une file SQLite durable ;
FastAPI ne lance ni thread par requête ni modèle lourd. L’adaptateur est un client
minimal Chat Completions OpenAI-compatible, sans SDK fournisseur.

SQLite 2 → 3 ajoute consentement, jobs, runs, résultats, historique des corrections,
slot global de réservation et compteurs journaliers anonymes. Migration transactionnelle,
sans effacement des captures/tombstones. Room reste en v2 : pas de cache IA persistant
pour ce sprint. Android charge les résultats explicitement en lecture, sans importer
les éditions distantes de captures ; toute mutation de résultat est une action humaine.

Un job par UUID/révision. États persistants QUEUED, RUNNING, RETRY_WAIT, SUCCEEDED,
ACTION_REQUIRED, STALE ; UNANALYSED dérive de l’absence de travail et DISABLED indique
le consentement/configuration inactif sans supprimer les résultats antérieurs.
Une réussite est idempotente et n’est pas régénérée sur répétition de requête.
Au plus deux tentatives par cycle, quatre par révision avec relance explicite et
cooldown ; taille de file et budget journalier bornés. Les compteurs de coût survivent
aux suppressions de sources et ne contiennent ni UUID ni texte.

Réservation BEGIN IMMEDIATE, un appel actif par base avec lease et token d’exécution.
Le transport réseau est supervisé dans un processus court avec délai absolu incluant
DNS/TLS/lecture ; la lease dépasse ce délai. Aucun verrou SQL pendant le réseau.
Réponse tardive : publication conditionnée par token, lease, révision, absence de
tombstone et consentement actuel. Interruption : récupération du job avec tentative
déjà consommée. L’appel fournisseur n’est pas exactement-une-fois après un crash :
les compteurs bornent les reprises et seule la publication validée est atomique.

IA désactivée par défaut. Configuration fournisseur administrative via environnement
ou fichier secret ; aucune capture ni requête cliente ne choisit une URL réseau.
Consentement utilisateur lié à une empreinte URL/type/modèle/clé/paramètres ; cloud
requiert une autorisation séparée. Automatisation facultative distincte, uniquement
pour les captures portant une date client postérieure à cet accord (et pas plus de
5 minutes dans le futur). Historique, retard de synchronisation et anciens clients
sans date ne sont jamais inscrits implicitement ; analyse manuelle par capture.
L’accord ne garantit pas la confidentialité d’un proxy : un LiteLLM routant vers un
cloud doit être déclaré cloud, même si sa passerelle est autohébergée.

JSON Pydantic strict, clés dupliquées et constantes non JSON refusées ; trois listes
indépendantes, passages exacts vérifiés et positions Unicode calculées par le serveur.
Confiance non calibrée, faits non vérifiés. Une citation valide ne prouve pas que
l’énoncé est vrai ou fidèle : contrôle humain indispensable. Prompt système versionné,
source dans un message de données distinct, aucun outil/recherche réseau du modèle.

Corrections optimistes par révision de résultat, texte source immuable. Rejet et
suppression ne relancent pas une génération. Une modification de capture rend les
anciens résultats obsolètes ; elle n’écrase jamais une correction humaine. Suppression
de capture/tombstone : cascade des résultats et fence interdisant publication tardive.
Les pages/WAL/sauvegardes ne garantissent pas l’effacement forensique.

130 tests backend déterministes et 46 JVM réussis, Ruff/Lint et builds debug/release
sans erreur ; consultation/correction et banc physique validés sur Android 15 avec
fournisseur synthétique. Aucun vrai modèle autorisé disponible : qualité live non évaluée.
Voir ANDROID_VALIDATION et PROGRESS pour couverture et état de publication.

## Qualification 02B

La qualification réelle Qwen autorisée est désormais décrite dans
[QWEN_LIVE_QUALIFICATION](../QWEN_LIVE_QUALIFICATION.md). Prompt final extract-3,
source/schéma/adapter inchangés ; aucune réécriture des runs antérieurs. Exception
HTTP Python limitée à une IPv4 Tailscale CGNAT configurée et consentie ; timeout
self_hosted 1200 s maximum, lease timeout+15 s. Aucun nouveau service ou migration.

## Campagne 02C

Le [bilan homogène extract-3](../QWEN_FINAL_QUALIFICATION.md) rapporte douze cas
synthétiques réussis, sans modification de cette architecture ni du prompt pendant
la campagne. L’examen du propriétaire est en attente sur la PR #23 en brouillon.
Le budget est consommé ; aucun prompt 4, Whisper ou activation de notes privées.
