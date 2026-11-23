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

# Rappels locaux — Sprint 06A

## Périmètre et consentement

06A prépare un moteur de décision et des préférences. **Aucune notification n'est
programmée ou envoyée**, aucune permission demandée, aucun worker/récepteur/alarme
pédagogique ajouté. Les workers audio/synchronisation restent inchangés. 05B est
fusionné PR#35/mainceaebf5 ; ses mentions anciennes de brouillon sont historiques.

Paramètres → Rappels de révision explique le périmètre avant l'interrupteur d'accord.
L'activation est volontaire, locale, distincte des permissions système, IA, microphone,
synchronisation et sauvegarde. Désactivée par défaut sur installation sans préférences.
Une activation explicite antérieure peut persister après redémarrage/mise à jour ;
aucune migration/import ne crée cet accord. Une désactivation pose immédiatement une barrière atomique en mémoire, même si une
écriture est déjà en cours ; sa mutation ne peut pas être ignorée comme une action
occupée. Un ticket monotone empêche une écriture ancienne d'acquitter une révocation
plus récente. Un accord ancien encore en file ne peut pas repasser devant celle-ci.
La barrière ne se lève qu'après la révocation persistée correspondante ; pendant
une écriture ou une erreur, la lecture de politique est aussi bloquée.
Une erreur disque ne peut garantir une révocation durable : elle est visible et exige
une nouvelle tentative ; aucune éligibilité n'est exposée pendant cette erreur.

L'accord prépare un futur usage ; **il ne signifie pas que 06A émet des rappels**.
Le manifeste n'ajoute ni POST_NOTIFICATIONS, SCHEDULE_EXACT_ALARM, USE_EXACT_ALARM,
service permanent ou wake lock pédagogique. La permission Android sera une condition
indépendante en06B, après action volontaire ; le domaine accepte un état explicite
GRANTED/NOT_REQUIRED/DENIED/UNKNOWN. Aucun fournisseur de permission n'est simulé en
production pour prétendre à une autorisation système.

## Valeurs initiales et choix produit

| Réglage | Défaut |
|---|---|
| Accord | Non |
| Fréquence | Un maximum par jour civil ET au moins24h entre délivrances |
| Heure souhaitée |19:00 locale |
| Silence |21:00 inclus à08:00 exclu |
| Jours | Tous |
| Report rapide |24h réelles |
| Vacances | Non |
| Écran verrouillé | Aucun contenu pédagogique |
| Réseau/cloud | Aucun |

La fréquence est fixe dans la politique versionnée `memopousse-reminders-1`, pas un
quota personnalisable inventé. Une future modification sera versionnée. Aucun texte
culpabilisant, score de série ou pénalité. Les nouvelles cartes seules ne justifient
pas un rappel. Une carte due suffit pour l'éligibilité théorique, jamais une cascade.

Heure/silence : précision à la minute. L'heure préférée doit être hors silence ;
les deux bornes du silence activé doivent différer. Une configuration contradictoire
est refusée avec message sans modifier l'existant. Tous les jours peuvent être désactivés.
Le silence peut traverser minuit. En silence désactivé, ses heures restent mémorisées.

## Fenêtre et ordre des décisions

Une fenêtre journalière commence à l'heure choisie et finit au premier début de silence
suivant dans le même jour, sinon au début du lendemain (borne exclue). On ne récupère
pas une fenêtre manquée après sa fermeture. Exemple19h/silence21h–8h : fenêtre[19h,21h[.
À22h le candidat suivant est demain19h, pas demain8h. Une date désactivée/vacances n'a
pas de fenêtre. Aucun décalage d'une échéance FSRS pour remplir cette fenêtre.

Le domaine pur `domain/reminders` reçoit préférences, instant, ZoneId, état du calendrier,
pending réel, nombre de cartes échues, session ACTIVE, permission, dernier reçu de
**délivrance** et réservation en cours. Aucun appel système/Room/réseau/horloge implicite.

Ordre stable des refus :

1. Accord absent ; permission absente/inconnue.
2. Calendrier non READY ou pending>0 ; aucune carte échue.
3. Horloge antérieure à la dernière délivrance ; réservation concurrente.
4. Report actif ; vacances ; jour désactivé ; silence.
5. Limite de fréquence ; hors fenêtre.

La décision contient eligible, raison, candidat temporel éventuel, fenêtre et action
OPEN_DAILY_REVIEW ou RESUME_SESSION. Elle ne contient aucun UUID de capture, question,
réponse, citation ou texte personnel. Une session ACTIVE choisit seulement l'action
future de reprise ; aucune étape créée/modifiée et aucune seconde session.

Pas de candidat calculé pour accord/permission/calendrier/cartes absents ou réservation :
il faut un changement externe, pas une boucle de retry. Aucun candidat pour vacances
indéfinies ou zéro jour autorisé. Sinon recherche bornée sur15jours après le minimum
(report, reçu+24h, jours suivants le reçu original ET sa date dans le fuseau actuel) ; une longue période de vacances est sautée
par calcul direct. Un candidat est **conditionnel** : il faut tout revérifier à cet instant.

## Dates, fuseaux et horloge

Instants UTC pour report/délivrance, heure civile pour préférences/jours/vacances.
Le report est Duration24h, pas « même heure demain » : lors d'un changement d'heure,
l'heure affichée peut différer. Une borne de report est exclue du blocage : à l'instant
exact de fin, les autres conditions sont réévaluées.

Vacances sans dates : jusqu'à désactivation. Avec deux dates : début ET fin inclus
selon le fuseau courant ; deux dates requises, ordre valide. Fin de vacances =début
du jour suivant, puis recherche de l'heure préférée. Voyager peut changer le jour civil
présenté sans toucher aux instants FSRS ou au reçu original.

Résolution locale Java time : heure inexistante décalée de la durée du saut ; heure
double résolue avec le premier offset (occurrence antérieure). Le temps effectivement
obtenu est revérifié : s'il tombe dans le silence ou un autre jour (date civile sautée),
pas de fenêtre ce jour-là. La seconde occurrence ne crée pas un second créneau.
Les journées de23/25h ne sont pas calculées en ajoutant86400000ms.

Anti-spam conservateur : le reçu garde instant ET jour civil de délivrance. Refus si
jour courant<=jour mémorisé, même jour recalculé dans le nouveau fuseau, ou moins de24h
écoulées. Une horloge reculant ne réécrit jamais le reçu ; le prochain candidat attend
au minimum reçu+24h et un jour civil ultérieur. Un voyage peut donc retarder un rappel.
Une horloge avançant ne rattrape pas une ancienne fenêtre ; pas de rafale rétroactive.
Les fréquences ne sont pas des contraintes FSRS ni une garantie de mémoire.

## Persistance et lecture du calendrier

`ReminderStore` : fichier AtomicFile privé `noBackupFilesDir/reminder-preferences-v1`,
record binaire strict <=512octets, version de format1 et politique explicite. Types
bornés, booléens stricts, champs supplémentaires/troncature/versions futures refusés.
Aucune chaîne libre de contenu, secret, URL ou identifiant pédagogique. Les préférences
ne font pas partie de Room7, ni des archives pédagogiquesv1/v2, ni de CaptureExport.
Les règles de sauvegarde système restent excluantes et noBackupFilesDir n'est pas
une source de restauration du consentement.

DataStore Preferences a été étudié : il ajouterait ici une dépendance alors qu'un seul
record typé et borné peut être écrit par l'API plateforme déjà disponible minSdk26.
AtomicFile seul n'offre pas de verrou ; une instance applicative partagée et un Mutex
sérialisent lectures/transformations, sur Dispatchers.IO. Écriture, flush, fsync,
finishWrite et relecture de vérification précèdent la publication READY. Une écriture
interrompue ne valide pas le nouveau record. Aucun snapshot UI périmé n'est écrit en bloc :
chaque mutation transforme le dernier état validé. Stockage non prévu pour plusieurs
processus Android : le registre de délivrance06B demandera ses propres garanties.

Un fichier absent donne enabled=false sans écriture implicite. Un record illisible/futur
reste intact, état ERROR bloquant ; réessayer relit, réinitialiser explicitement remplace
uniquement les préférences par défaut désactivées. Ni base Room ni historique effacés.
Les brouillons horaires/date dans l'écran survivent à une recréation via rememberSaveable.

`ReminderReader.evaluate()` est une lecture explicite, sans abonnement à la reconstruction.
Il utilise le snapshot transactionnel DailyRepository (pending canonique, échéance<=now,
source vivante, révision/fingerprint/dernier événement actuels), et lit ACTIVE dans la
même transaction. Une erreur connue du reconstructeur bloque aussi. Consentement relu
après le snapshot, ainsi que la barrière de révocation ; chargement/erreur/changement
ou révocation en attente donne aucun résultat utilisable.
**Ce contrôle n'est pas une transaction distribuée consentement/délivrance** : 06B doit
revérifier juste avant envoi. Aucune restauration n'appelle ce lecteur ou un scheduler.

## Frontière 06A / 06B et idempotence

06A n'a **aucun registre de délivrance actif**, aucune réservation de production,
aucun envoi. Le moteur pur refuse un reçu de période déjà délivrée ou une réservation
en cours fournis dans son contexte. Deux évaluations du même contexte sont identiques :
**éligibilité ne réserve et ne délivre rien**. Les tests ne présentent pas ce prédicat
comme un verrou atomique persistant. La protection des envois concurrents est une
condition préalable à06B, pas une fonctionnalité factice déclarée livrée.

Architecture proposée06B, non implémentée : travail différé unique WorkManager déjà
présent, sans alarme exacte. Planifier explicitement selon préférences/fenêtre ; une
reconstruction devenue READY ne déclenche pas d'envoi. À l'exécution réelle, relire
accord, permission/notifications bloquées, calendrier complet, cartes dues, fenêtre,
jours, silence, report, vacances, fréquence et session. Réserver durablement une clé
stable de période avec contrainte unique/transaction, puis relire l'accord avant notify.
Désactiver doit annuler le travail unique et invalider ses réservations ; redémarrage
ne doit pas recréer une délivrance acquittée. Aucun payload pédagogique dans WorkData.

Un reçu est créé uniquement après une délivrance, jamais lors d'une simple décision.
Le cas crash entre notify et reçu doit être choisi/documenté (identifiant de notification
stable, stratégie conservatrice sans retry douteux) ; l'atomicité Room/OS n'existe pas.
La permission sera demandée après une action volontaire dédiée, distincte du présent
interrupteur. Le futur contenu sera générique : « Tes révisions MemoPousse sont prêtes. »
Aucune question/réponse/découverte/provenance sur écran verrouillé ou dans les logs.

L'heure est approximative : Doze/contraintes peuvent retarder WorkManager, qui devra
refuser un envoi devenu hors fenêtre. Aucun service permanent, réveil agressif ou
notification réelle dans06A. Références officielles examinées :
[AtomicFile](https://developer.android.com/reference/android/util/AtomicFile),
[permission notifications](https://developer.android.com/develop/ui/compose/notifications/notification-permission),
[WorkRequest et délais](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work).

## Validation observée — 23 novembre2026

La base mainceaebf5 et la fusion de PR#35 ont été vérifiées via GitHub. L'implémentation
06A présente dans le checkout a été auditée et complétée sans réinitialiser son travail.
Deux correctifs additionnels : ticket de révocation immédiat qui ne peut être acquitté
par une ancienne écriture ; prochain candidat hors du jour de délivrance dans le
fuseau actuel, y compris voyage et journée de25h.

- **91 tests JVM sans socket réussis**, dont30 ReminderPolicyTest, sélection des jours,
  silence, report, vacances, DST/horloge, sérialisation stricte, permission simulée,
  reprise ACTIVE et absence de contenu privé. Les963 transitions FSRS indépendantes
  et sauvegardes restent couvertes dans ce sous-ensemble.
- Les60 sources Kotlin de production et18 fichiers JVM ont été recompilés avec
  Kotlin2.2.21 et le plugin Compose en cache. Il s'agit d'une compilation directe,
  pas d'un build Gradle/APK. Les26 fichiers instrumentés ont aussi été recompilés avec le module de production
  en friend-path, comme dans la chaîne de test Gradle ; ce n'est pas une exécution
  sur Android.
- L'exécution de toute la suite JVM a été tentée :129 tests,71 erreurs rapportées,
  principalement sockets interdites et erreurs de teardown qui en découlent. Le
  premier lancement direct omettait aussi les ressources de test ; ce point a été
  corrigé avant la passe91/91. Les quatre classes HTTP restent à exécuter en CI ;
  aucun test CI n'est désactivé ou affaibli dans le dépôt.
- Backend inchangé :207 réussis,19 live opt-in ignorés,54 erreurs de création des
  serveurs locaux dues au refus de socket. Ce n'est pas une suite backend verte.
  La CI doit rejouer les261 tests standards sans appeler de modèle réel.
- Ruff check et format :54 fichiers conformes. XML FR/EN concordants.
- Lint CLI hors ligne :0 erreur,12 avertissements historiques Typos/PluralsCandidate,
  19 JARs de règles de bibliothèques chargés ; pas de baseline ou de règle supprimée.
  Les alertes de nouvelles versions ne sont pas vérifiées hors ligne.
- Les commandes Gradle debug/release/instrumenté ont été tentées : cache wrapper
  global en lecture seule ; essai avec GRADLE_USER_HOME temporaire refusé par
  FileLockContentionHandler / Could not determine a usable wildcard IP.
  Aucun nouvel APK produit par cette session ; les builds complets seront observés en CI.
- Docker local inaccessible (permission denied sur le socket) ; aucun service ou
  réglage Docker modifié. Le job container reste inchangé pour la CI.

ADB : could not install *smartsocket* listener: Operation not permitted. Cette
session ne peut ni déterminer si le téléphone est déverrouillé ni rejouer l'instrumentation.
Ne pas prétendre aux tests sur le HEAD final. Les preuves **préexistantes** restent
intactes sous artifacts/qualification/reminders-06a : le parcours synthétique clair/
sombre130%, retour/recréation et absence de nouvelle notification rapporte1/1 réussi.
La première passe de persistance rapporte7 tests avec1 échec : une destination vide
considérée comme obstruction pouvait être remplacée par AtomicFile. Le test emploie
maintenant un parent qui est un fichier ordinaire, sans modifier les permissions ni
assouplir l'assertion. Le cas IO hors thread principal et le cas ticket de révocation
portent la suite actuelle à9 tests de persistance, **pas encore rejoués sur appareil**. Le banc final emploie une clé ViewModel UUID
propre au corpus et vérifie l'identité du stockage avant d'afficher les commandes :
il ne peut pas réutiliser par accident le ViewModel des paramètres personnels.
Les deux captures synthétiques antérieures ont été inspectées/lues uniquement ;
aucune capture d'un écran personnel ni aucun accès aux notes du téléphone n'a eu lieu ici.

Inventaire privé PC antérieur :59 fichiers vérifiés,0 absent,0 différence ; les67
fichiers de preuves préexistants sont inchangés. Les contenus et chemins détaillés
restent privés, jamais dans Git. Aucun appel IA/STT, aucun accès Tailscale/LiteLLM,
aucune modification de budget ERNIE10/10,Whisper24/24 et8/20,Qwen. La référence05B
incluant les projections n'a pas été remplacée ; son contrôle final sur téléphone
reste à rejouer après rétablissement ADB. H2/voix/historiques/outbox ne sont pas des fixtures.

La PR reste en brouillon. Vérifier les six checks du HEAD exact (push et pull_request,
Android/backend/container) ; ne pas confondre leur compilation instrumentée avec une
exécution sur appareil. Aucune fusion automatique ni Sprint06B/07/08.

Commande matérielle dans un terminal disposant d'ADB, avec serial autorisé :

```bash
cd /home/niko/projects/memopousse/artifacts/MemoPousse-checkout
./scripts/test-adb.sh SERIAL
adb -s SERIAL shell am instrument -w -r -e reminder_phone true -e class com.nikodindon.memopousse.integration.ReminderPhoneTest com.nikodindon.memopousse.debug.test/androidx.test.runner.AndroidJUnitRunner
```

Avant et après, reprendre la référence d'intégrité05B existante avec
ReviewMigrationBaselineTest, sans en créer une nouvelle ni réinitialiser les préférences.
La suite directe refuse tout effacement/désinstallation ; le test opt-in n'utilise que
son fichier UUID sous noBackupFilesDir. Revenir ensuite à l'application normale.
