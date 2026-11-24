# Délivrance locale — Sprint 06B

## Contrat et consentement

Base : main/3476fb1882af5cb89166c3e10baa789559684f24, PR #36 fusionnée.
06A est clos : qualification Android15 finale au HEAD2161d81 :9 persistance,
1 UI opt-in,114 instrumentés actifs,14 ignorés, référence05B préservée.
Ses rapports historiques restent conservés ; les états « non fusionné » n'y sont
pas des interdictions actuelles. 06B doit rester une PR en brouillon pour examen.

Le fichier AtomicFile06A et son champ enabled gardent leur sens. **Ils ne suffisent
jamais à autoriser une notification réelle.** Room8 ajoute une activation indépendante,
absente/désactivée à l'installation et à la migration7→8, même si enabled06A=true.
L'action « Activer les notifications » seule écrit cet accord et augmente sa génération.
La demande POST_NOTIFICATIONS est un autre bouton ; accorder cette permission n'active
jamais le consentement. Aucun dialogue automatique à l'ouverture ou après migration.
Les permissions générales et le canal doivent également être autorisés. UNKNOWN/DENIED
sont bloquants ; un canal absent est UNKNOWN, y compris avant API33 si les notifications sont interdites par Android.

## Registre Room8 et migration

Migration7→8 additive, sans modification d'aucune table antérieure :

- reminder_activation : singleton id1, enabled et génération monotone. Pas de ligne
  préinsérée : une ancienne préférence ou une restauration pédagogique ne vaut pas accord.
- reminder_attempts : UUID technique aléatoire, réservation UTC, jour civil ISO,
  ZoneId, version de politique, génération, état, consommation UTC, publication UTC
  nullable, code d'issue fini. Aucun identifiant de carte/source/session ni texte privé.
- Index unique localDay, index reservedAt. Réservation et lecture du dernier créneau
  protégées par une transaction Room ; consommation conditionnelle state=RESERVED ET
  génération active. Le singleton et l'historique ne sont jamais purgés sur désactivation.

Le schéma8 est versionné. Les chemins1→8 à7→8 sont testés sur bases synthétiques,
colonnes et index historiques conservés, vérification des clés étrangères.
Les exports/sauvegardes pédagogiquesv1/v2 gardent leurs listes explicites et n'incluent
ni activation ni registre ni préférences, permission ou travaux WorkManager.
La sauvegarde système Android reste désactivée. Pas de migration destructive.

## Transitions et garanties

```text
RESERVED → CONSUMED → PUBLISHED
    │          ├──→ ABANDONED (conditions devenues invalides)
    │          └──→ UNCERTAIN (exception/interruption)
    └──→ ABANDONED (révocation/reprise après interruption)
```

Ordre : contexte frais → réservation transactionnelle → consommation COMMIT →
revalidation complète → barrière mémoire finale → au maximum un appel notify → résultat.
Le protocole pur accepte des ports de test, aucune dépendance Android dans son domaine.

**Pas d'exactement une fois.** Une consommation est une protection anti-spam, pas une
publication confirmée. PUBLISHED signifie uniquement que notify est revenu normalement,
pas qu'Android a affiché la notification ni que l'utilisateur l'a vue.
Un crash après consommation/avant notify manque volontairement l'envoi. Un crash après
notify/avant succès laisse un état incertain ; aucune reprise automatique de cet appel.
Au prochain démarrage, CONSUMED devient UNCERTAIN, RESERVED devient ABANDONED.
Une exception après notify simulé ne produit jamais de deuxième appel après reprise.
Result.retry, une reprise du même WorkRequest ou un remplacement d'APK sans effacement
ne suppriment pas l'exclusion durable. Le worker normal termine sans retry agressif.

Choix conservateur additionnel : **toute réservation protège sa période**, même abandonnée
avant consommation. Elle peut donc coûter un rappel supplémentaire. Elle n'est jamais
présentée comme délivrée. Protection au moins24h depuis le maximum réservation/consommation/publication observée ET jour civil
strictement ultérieur au jour réservé et au jour recalculé dans le fuseau courant.
Le domaine06A continue d'exposer un reçu ; l'adaptateur06B y injecte cette borne conservatrice comme
borne de protection, pas comme preuve de publication. Les compteurs pédagogiques n'en
déduisent jamais un succès. Horloge reculant/voyage/activation ne remettent pas le quota à zéro.

## Révocation et erreurs

La demande pose une barrière mémoire et incrémente une génération volatile immédiatement,
sans attendre Mutex/disque. Elle annule le travail unique et la notification stable606.
Le coordinateur tente ensuite **les deux** désactivations durables, Room et AtomicFile,
même si une première échoue ; les réservations non consommées sont invalidées. Les
anciens travaux portent leur génération et une empreinte de configuration, jamais des
contenus privés. Un accord ancien/en file ne peut contourner la génération de révocation.

Avant l'appel système : activation durable/génération fraîche, préférences et tickets
AtomicFile, permission/canal, calendrier canonique complet, cartes réellement dues,
horaires/jour/fenêtre/report/vacances/quota, puis barrière mémoire immédiatement après
la lecture finale de permission. Aucune suspension entre ce dernier contrôle et l'appel.
Les erreurs de lecture, de requête, de format ou d'écriture bloquent toute programmation
et sont exposées dans les paramètres. Les détails d'exception ne sont pas journalisés.

Limites irréductibles : aucune transaction ne couvre SQLite, AtomicFile, WorkManager et
NotificationManager ensemble. Une révocation qui commence après le dernier contrôle
peut croiser un appel système déjà engagé ; l'annulation est au mieux immédiate après
ce point, pas une garantie linéarisable avec Android. Si **aucune** écriture de désactivation
n'a pu réussir et que le processus meurt, l'ancien accord durable peut être relu. L'UI
signale explicitement ce risque et demande de réessayer. Une barrière RAM n'est pas durable.
Pas de qualification par vraie coupure électrique ou disque physiquement plein.

## Planification et cartes futures

Travail ponctuel unique memopousse-pedagogical-reminder, sans réseau, alarme exacte,
service permanent ou wake lock spécifique. Pas de worker périodique par carte.
Le délai est calculé entre instants UTC ; l'heure souhaitée est civile et approximative.
Les travaux équivalents restent uniques ; une nouvelle configuration remplace l'ancienne.
Un worker achevé peut chaîner un seul successeur différé. WorkManager conserve sa file
au redémarrage. L'historique Room constitue l'anti-doublon même si deux requêtes arrivent.

La lecture canonique DailyRepository fournit pending, due, ACTIVE et au maximum quatre
agrégats futurs avec MIN(due). NEW est exclu du motif pédagogique. La première échéance
future borne la recherche du créneau : demain est programmé même sans rouvrir l'app,
et une échéance19h30 peut être traitée dans[19h,21h[. Rien ne modifie les échéances FSRS.
Les préférences, vacances/report, fréquence, DST et jours sont appliqués à cette borne.
Une fenêtre manquée est sautée, pas rattrapée en rafale.

Reconciliation explicite à l'activation/modification ; au démarrage, au premier plan,
aux changements Room et d'heure/fuseau, elle ne crée pas de rattrapage immédiat dans une
fenêtre déjà commencée. Les travaux antérieurement valides sont conservés si équivalents.
Une reconstruction qui devient complète n'est jamais à elle seule une autorisation
immédiate. Si la reconstruction s'achève avant l'heure souhaitée, le créneau futur reste
possible. Calendrier incomplet/erreur : aucune nouvelle programmation. Worker : contexte
entièrement relu ; permission accordée lors de la planification n'est pas un bail.

## Notification et navigation

Canal « Révisions MemoPousse », importance LOW, pas de badge, visibilité SECRET.
Titre MemoPousse ; corps « Tes révisions sont prêtes. » (FR/EN), aucune quantité de
cartes ou donnée pédagogique. ID stable606. PendingIntent explicite et immutable,
CLEAR_TOP|SINGLE_TOP, action OPEN_REVIEWS, aucun extra privé. Un seul MainActivity
est réutilisé ; onNewIntent diffuse seulement un événement d'ouverture du tableau quotidien.
Processus arrêté : onCreate ouvre le tableau ; recréation : route sauvegardée conservée,
pas de rejeu d'un ancien intent. Aucune création de session au toucher. Le tableau
existant propose sa reprise ACTIVE ou son état réel (plus aucune échéance/reconstruction).

## Validation et reproduction

L'étapeA a été qualifiée **avant le branchement Android** :10 JVM et8 tests Room sur
Android15. La première injection de corruption attendait une exception SQLite alors
que le gestionnaire par défaut recréait le fichier. Cela a motivé un helper de
production préservant : onCorruption lève une erreur sans supprimer ni recréer la
base. Deux cas séparés vérifient le fichier illisible conservé à l'identique et la
table d'activation absente. Journal de première tentative conservé ; aucun contenu
personnel utilisé ni assertion de consentement affaiblie.

Les tests instrumentés utilisent des bases/noms de travaux/fichiers UUID synthétiques,
diffuseurs factices, horloge et permission injectées. Le test d'objet Notification
construit seulement l'objet et PendingIntent : jamais notify ni permission runtime.
Le contrat WorkManager vérifie les demandes concurrentes, remplacement et annulation
sous un nom isolé. L'instrumentation est directe : jamais connectedDebugAndroidTest,
pm clear ou uninstall. Les anciens tests06A restent présents ; leur assertion de
manifeste évolue pour vérifier POST_NOTIFICATIONS déclaré et absence d'alarmes exactes.

Commandes de base :

```sh
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest :app:lintRelease :app:assembleRelease
adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
adb -s SERIAL install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s SERIAL shell am instrument -w -r -e class com.nikodindon.memopousse.ReminderLedgerTest,com.nikodindon.memopousse.ReminderRuntimeTest,com.nikodindon.memopousse.ReminderAndroidContractTest com.nikodindon.memopousse.debug.test/androidx.test.runner.AndroidJUnitRunner
```

Réutiliser avant/après l'UUID privé05B, include_schedules=true, version attendue8 après
migration (7 avant), phase closure-after uniquement. Ne jamais remplacer sa référence.
Vérifier les59 fichiers privés,67 preuves et fichiers AtomicFile personnels. Les preuves
et captures restent ignorées/hors Git ; seuls agrégats et résultats synthétiques publiés.

**Notification réelle non autorisée et non qualifiée.** Aucun test automatique ne demande
la permission du profil personnel ni n'active sa configuration. Un accord distinct et
un profil/environnement isolé sont requis avant le pilote réel. Navigation complète par
appui sur une vraie notification, rendu OEM/écran verrouillé, Doze, reboot physique et
permission runtime doivent encore être qualifiés dans cet environnement. Ne pas
présenter le contrat PendingIntent ou le diffuseur factice comme ces essais réels.
La PR reste en brouillon, aucune fusion automatique, aucun07/08.

Références officielles consultées : [travail unique](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/manage-work),
[permission](https://developer.android.com/develop/ui/compose/notifications/notification-permission),
[notification](https://developer.android.com/develop/ui/compose/notifications/create-notification).
Les limitations de délai et l'autorisation runtime sont des règles Android ; les choix
anti-spam conservateurs et les pertes acceptées sont des décisions MemoPousse.

## Qualification finale06B — 23 novembre2026

- Build Gradle complet réussi :139 JVM,0 échec/ignoré ; FSRS963 transitions de
  référence et tests06A conservés. Lint debug/release0 erreur/25avertissements :
  13 annonces de versions,7 candidats pluriels historiques et5 mots du dictionnaire.
  Aucune baseline/règle désactivée ou dépendance changée pour les masquer.
- APK debug12 928 028octets, release unsigned9 161 124octets, instrumenté1 499 383octets.
  APK debug installé identique au build final par SHA256. Les empreintes restent
  dans le journal privé, pas des captures ou bases utilisateur dans Git.
- Android15/0N14A16I24104423 :33 ciblés réussis (registre10/runtime20/contrat Android3),
  puis150 actifs réussis/15opt-in ignorés/0échec dans la suite standard56,207s.
  Les33 ciblés sont aussi inclus dans150, pas des cas distincts supplémentaires.
- UI06B isolée1/1 en3,672s, UI06A isolée1/1 en22,514s, opt-in séparés. Activation réelle
  synthétique, révocation, recréation, clair/sombre et130% sans réglage global. Aucune
  permission demandée/modifiée ni nouvelle notification. Images06A synthétiques
  inspectées, aucune image d'écran personnel conservée. UI06B utilise un diffuseur
  qui échoue si un envoi ou une programmation malgré permission refusée est tenté.
- Backend261 réussis/19opt-in ignorés,74,08s ; Ruff54 fichiers conformes ; container
  isolé API/worker/fournisseurs factices réussi. Aucun modèle IA/STT réel appelé.
- Même référence privée05B réutilisée :1/1 avant installation enRoom7,1/1 après tests
  enRoom8,1/1 après ouverture normale. Anciennes données/tables et projections FSRS
  identiques. Préférences personnelles AtomicFile et compagnons identiques ;59 fichiers
  privés et67 preuves sans différence. Aucun nouveau baseline, nettoyage personnel,
  effacement, reset de permission, uninstall ou restauration personnelle.
- Application normale rouverte, APK/PID vérifiés et aucune exception fatale dans son
  AndroidRuntime filtré. Fixtures seules nettoyées, journaux originaux conservés.
- Première tentativeA :7/8, attente de corruption incorrecte ; journal conservé.
  Le helper préservant final et ses10 tests de registre passent. Les erreurs intermédiaires
  de compilation (import R ambigu dans les nouveaux fichiers) sont corrigées ; la
  compilation complète finale passe, aucun résultat partiel présenté comme réussite.
- CI finale à consulter sur la PR du HEAD publié ; les tests instrumentés ne sont
  pas exécutés par le jobCI, leur exécution ci-dessus est physique et distincte.

**Limite de qualification : aucun test notify réel autorisé/exécuté.** Permission runtime,
rendu OEM/verrouillage, toucher d'une vraie notification (premier plan/arrière-plan/processus
arrêté/recréation), Doze et reboot physique restent à qualifier sur profil isolé après
accord distinct. Le contrat PendingIntent et le routage sont testés/audités, pas présentés
comme ce parcours réel. PR en brouillon pour revue, pas de fusion automatique.
Budgets ERNIE10/10,Whisper03B24/24,03C8/20,Qwen inchangés ; aucun07/08 commencé.


## Protocole futur de notification réelle — accord distinct obligatoire

Ce protocole est une préparation, **aucune étape réelle n'est autorisée/exécutée par
la revue RUNNING**. L'autorisation de développement et les six checks CI ne valent
pas accord de permission/publication. Avant campagne, le propriétaire doit approuver
explicitement : HEAD/APK, environnement et numéro de série exacts, cas à exécuter,
nombre maximal d'appels notify, manipulation éventuelle de Doze/reboot de cet
**environnement isolé uniquement**, périmètre de collecte et nettoyage.

### Environnement et arrêt de sécurité

Priorité : un AVD Android15 neuf, sans compte Google, notes personnelles, audio, token,
backend, IA/STT ou réseau personnel configuré. Sinon environnement secondaire/profil
Android dédié expressément identifié. Aucun remplacement implicite par le téléphone
habituel `0N14A16I24104423` ou par son package personnel. Ne pas modifier sa permission,
son canal, son horloge, ses réglages d'alimentation/accessibilité ou ses notifications.
Le numéro de série de qualification doit être vérifié avant **chaque** commande ADB ;
si l'émulateur/profil n'est pas disponible, arrêter au lieu de changer de cible.

Installer l'APK examiné avec sa signature de debug attendue, relever SHA256/version,
API, empreinte d'image Android, fuseau et heure. Sur l'environnement neuf, vérifier
l'absence de données personnelles et le consentement réel désactivé. N'importer que
une sauvegarde explicitement synthétique ; jamais une sauvegarde du propriétaire.
Configurer les horaires/fenêtres de fixtures autour de l'heure réelle locale ; créer
une échéance par le parcours normal FSRS, sans modifier équations/paramètres/date
historique ni forcer les dates de production. Capturer l'état durable du registre
synthétique avant/après chaque essai.

Les cas indépendants demandant plusieurs notifications utilisent des AVD/profils
synthétiques distincts explicitement approuvés, ou attendent la vraie période24h.
**Ne jamais supprimer un registre ou modifier l'horloge pour contourner le quota.**
Une réinstallation `-r` doit conserver le registre et ne pas produire de doublon.

### Matrice à approuver puis exécuter

| Cas | Action autorisée après accord | Attendu et preuve |
|---|---|---|
| Installation/upgrade06A | Sur fixture neuve, upgrade depuis06A avec enabled=true | Aucun envoi, aucune demande automatique, activation réelle absente |
| Restaurationv1/v2 | Restaurer seulement un corpus synthétique | Ni permission, accord ni travail réactivé par import |
| Permission refusée | Appuyer sur le bouton dédié puis refuser dans le vrai dialogue Android | Aucun notify ; état refusé affiché, pas de dialogue répété automatiquement |
| Permission accordée seule | Accorder via l'action dédiée, accord applicatif réel toujours désactivé | Aucun envoi ; les deux consentements ne sont pas confondus |
| Activation volontaire | Activer les notifications avec permission accordée | Canal dédié LOW, travail unique et candidat approximatif visibles |
| Premier plan | Laisser le worker autorisé s'exécuter dans sa fenêtre | Une notification, texte générique, registre consommé puis résultat API observé |
| Arrière-plan | Quitter l'Activity sans arrêt forcé du package | Même contrat ; aucun service permanent ou payload pédagogique |
| Processus absent | Terminer seulement le processus de la fixture sans force-stop du package | Android peut lancer le worker, aucun remplacement de son RUNNING par le démarrage applicatif |
| Toucher/Activity ouverte | Toucher la notification de fixture | Tableau Mes révisions ; réutilisation de l'Activity, aucune session créée |
| Toucher/processus absent et recréation | Toucher une notification ancienne puis recréer l'Activity | Route conservée, ACTIVE proposée en reprise ; sinon tableau réel, pas de session automatique |
| Notification devenue ancienne | Évaluer les cartes synthétiques avant le toucher | Tableau sans échéance ou reconstruction affichée ; aucun quiz lancé automatiquement |
| Écran verrouillé | Verrouiller uniquement l'AVD/profil de qualification | Visibilité SECRET : aucune question/réponse/source/quantité privée affichée |
| Canal bloqué | Désactiver le canal via les réglages de la fixture | Aucun envoi, refus explicite même avec permission runtime accordée |
| Permission révoquée | Retirer l'autorisation dans les réglages isolés | Aucun envoi suivant ; activation applicative ne remplace pas la permission |
| Doze | Appliquer le mode idle seulement à l'émulateur approuvé | Retard accepté ; si réveil hors fenêtre, abandon sans rafale ni appel tardif |
| Reboot physique/AVD | Redémarrer seulement l'environnement approuvé, sans réinstaller | WorkManager récupère sa file ; registre conservé ; consommée jamais rejouée |
| Désactivation avant/après réservation | Révoquer depuis l'interface synthétique | Barrière mémoire, annulation du travail et de la notification active ; aucun appel supplémentaire |
| Réactivation et upgrade `-r` | Réactiver volontairement puis réinstaller sans effacement | Le quota historique et les consommations sont conservés |

La demande réelle de POST_NOTIFICATIONS se fait **par le bouton et le dialogue système**,
jamais par `pm grant`, reset de permission ou fixture qui présente une permission simulée
comme réelle. Pour Android<33, qualifier séparément l'interdiction globale et le canal ;
Android15 seul ne constitue pas une matrice complète API26→36.

### Relevés et acceptation

Pour chaque cas : HEAD/SHA APK, environnement et série, heures UTC/civiles/fuseau,
configuration synthétique, permission/canal, états WorkInfo avec ID/génération,
transitions du registre, nombre d'appels observés, notification réellement visible,
route obtenue et état des sessions. Distinguer retour notify, affichage constaté et
interaction humaine ; PUBLISHED seul ne prouve pas l'affichage. Ne pas promettre une
minute précise ni exactement une fois. Mesurer les retards autorisés sans déclarer
un échec uniquement parce que Doze diffère l'exécution dans la fenêtre.

Journaux limités au package/PID de qualification ; captures uniquement de l'AVD/profil
synthétique, jamais du téléphone personnel ni des notifications tierces. Comparer les
empreintes privées PC existantes avant/après ; la référence privée05B reste inchangée,
pas de nouvelle référence destinée à la remplacer. Pour le nettoyage : seulement les
notifications, travaux, bases et fichiers synthétiques identifiés. Pas de `pm clear`,
désinstallation destructive, suppression de registre de production ou reset de permission.
Rouvrir l'application normale si le propriétaire a utilisé son environnement secondaire,
sans toucher ses données. Fournir un bilan par cas et laisser la PR en brouillon tant
que la décision de revue/qualification n'a pas été prise. Aucun appel IA/STT ni07/08.

## Revue RUNNING/REPLACE — 24 novembre2026

### Diagnostic et reproduction

HEAD examiné : e5d569772aaf5d1c017a44bf4c27edb894123d4b, PR#37 en brouillon.
Le verrou de ReminderRuntime sérialise reconcile/execute, **pas la transition WorkManager
vers RUNNING**. Au démarrage à froid, Application.onCreate peut lancer reconcile(false)
avant que le worker RUNNING n'entre dans execute. À19h avec une carte échue, cette
réconciliation calcule demain19h ; le filtre initial ignore RUNNING puis REPLACE
annule et supprime l'exécution actuelle. Un rappel du jour peut donc être perdu.

Reproduction sur le véritable WorkManager Android15 : fichier/base/nom de travail UUID,
carte échue, activation durable et permission simulée accordées. Un vrai CoroutineWorker
est suspendu après son entrée en RUNNING mais avant execute. Nouveau runtime (lecture
durable, simulant Application au démarrage), deux reconcile. **Avant correctif : l'ID
RUNNING disparaît de getWorkInfoById**, qui renvoie null après remplacement ; le test
attendant sa conservation échoue. Le journal rouge est conservé hors Git. Il ne
s'agit pas d'une déduction à partir d'un faux repository. Les premiers problèmes du
banc (nullabilité Kotlin, nettoyageJUnit devant retourner Unit) sont distingués et
corrigés avant cette reproduction ; aucune assertion fonctionnelle retirée.

Références officielles examinées :
[REPLACE/KEEP/APPEND_OR_REPLACE](https://developer.android.com/reference/androidx/work/ExistingWorkPolicy),
[arrêt du worker](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/manage-work#stop_a_running_worker),
[updateWork](https://developer.android.com/reference/androidx/work/WorkManager#updateWork(androidx.work.WorkRequest)),
[guide de mise à jour](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/update-work).
REPLACE annule aussi RUNNING ; updateWork ne l'interrompt pas si l'état a changé après
lecture. Ce comportement API est également vérifié sur appareil, pas uniquement cité.

### Contrat corrigé

| Situation observée | Décision |
|---|---|
| RUNNING de même génération d'accord et empreinte de préférences, réconciliation externe | Préserver l'ID, quelle que soit l'heure du candidat futur ; le worker relit les conditions |
| ENQUEUED/BLOCKED compatible, candidat existant aussi tôt ou plus tôt | Conserver sans accumuler de demande |
| ENQUEUED/BLOCKED compatible, nouvelle échéance plus tôt | updateWork avec le même ID ; si entre-temps RUNNING, appliquer au prochain run sans annuler |
| Worker courant valide demandant son successeur, aucun futur équivalent | APPEND_OR_REPLACE : un seul successeur différé |
| Génération/empreinte obsolète | REPLACE intentionnel ; l'ancien input reste refusé par le runtime/registre |
| Aucun travail inachevé | KEEP atomique au démarrage de chaîne, protégeant une apparition concurrente compatible |
| Consentement/permission/calendrier invalide ou révocation explicite | Annulation conservée ; barrière mémoire immédiate et registre restent autoritaires |

Le contrat normal est **au plus un worker courant et un successeur ENQUEUED/BLOCKED**
dans la chaîne unique, pas plusieurs exécutions ou plusieurs successeurs. Un travail
RUNNING préservé n'est pas dispensé de relire consentement, génération, calendrier,
échéances et plage horaire. Préserver un worker devenu invalide n'autorise aucun envoi.
Le mécanisme n'est pas un remplacement global de REPLACE par KEEP.

Un Mutex partagé entre instances de l'adaptateur sérialise les opérations locales
lecture/choix/mise à jour/enqueue. La transition interne WorkManager peut toujours
survenir entre lecture et mutation : updateWork traite cette course sans annulation.
Deux passes bornées couvrent un travail terminé pendant l'update ; pas de polling ou
boucle de réveil. Si les deux updates arrivent sur un état terminal, préférer manquer
le candidat à remplacer une exécution dont l'état est devenu inconnu. Les changements
d'heure/préférences explicites font évoluer la génération durable et restent remplaçables.

updateWork conserve l'instant d'enqueue : le nouveau délai est l'ancien délai corrigé
du delta entre candidats UTC, pas un délai recalculé depuis maintenant. La génération
WorkInfo incrémentée par updateWork est **distincte de la génération de consentement**
dans Room/WorkData ; seule cette dernière vaut autorisation. Un contrôle de cancellation
coopérative supplémentaire précède publish dans le protocole, après consommation :
un coroutine stoppé laisse une tentative consommée/incertaine, sans rejouer l'appel.
L'annulation explicite ne prend pas le Mutex de planification et garde son effet immédiat.

### Banc isolé et portée

ReminderWorkManagerTest utilise le WorkManager réellement initialisé de l'application,
sans remplacement global de sa configuration, et uniquement un nom UUID dédié.
ReminderFixtureWorker appartient **au source set debug**, absent du build release.
Ses callbacks en mémoire ne connaissent que les dépendances synthétiques enregistrées
par l'instrumentation ; UUID inconnu après vraie mort du processus = failure, aucun
accès au repository personnel ou diffuseur Android. La production continue de créer
ReminderWorker ; seuls constructeur de WorkRequest et horloge sont injectables dans
l'adaptateur. Aucun nouveau composant réseau ni dépendance de test n'est ajouté.

Les reprises du runtime et fermetures/réouvertures de la base simulent la mort du
processus pour la qualification déterministe. Le cycle WorkManager RUNNING, BLOCKED,
annulation, updateWork et retry/backoff est réel. **Pas de prétendue mort OS réelle
entre deux instructions ou de coupure électrique** : cela reste au protocole futur
isolé et autorisé. Les résultats finaux ci-dessous doivent distinguer ces deux portées.

## Qualification de la correction RUNNING — 24 novembre2026

- Régression reproduite avant correctif : un vrai worker RUNNING suspendu avant execute
  disparaît après deux réconciliations froides (REPLACE, getWorkInfoById=null). Journal
  rouge conservé hors Git. Après correction, le même scénario passe sans retirer
  l'assertion de conservation de l'ID et avec une seule publication simulée.
- ReminderWorkManagerTest :13/13 réussis sur Android15 en15,36s. Scénarios : RUNNING
  compatible/deux réconciliations, ENQUEUED avancé au mêmeID, BLOCKED préservé, updateWork
  d'un RUNNING retournant APPLIED_FOR_NEXT_RUN, génération obsolète, nouvel horaire,
  révocation utilisateur, permission révoquée, nouvelle carte due pendant exécution,
  failure avant consommation, interruption après réservation/réouverture, interruption
  après consommation/réouverture, véritable Result.retry/backoff après publication
  simulée non acquittée (un appel total, état UNCERTAIN et publishedAt nul).
- Suite instrumentée complète :163 actifs réussis,15opt-in ignorés,0 échec,73,248s.
  Les13 nouveaux tests et les33 registre/runtime/contrat antérieurs y sont inclus ;
  ne pas les additionner comme cas distincts supplémentaires. Les9 AtomicFile et les
  migrations Room/historiques/FSRS/audio/sync/sauvegardes restent aussi exécutés.
- UI06B synthétique1/1 en3,625s et UI06A synthétique1/1 en26,215s, opt-in séparés.
  Aucune demande de permission réelle, aucune nouvelle notification ; état système
  inchangé. Aucun réglage global ou préférence personnelle utilisé pour ces UI.
- JVM140/140,0 échec/ignoré, dont vérification additionnelle d'une coroutine annulée
  après consommation ne pouvant publier. Les963 transitions FSRS sont conservées.
- Gradle complet debug/release/instrumenté et Lint réussis (2m38s) :0 erreur,
  25 avertissements historiques/de versions, aucune baseline/règle affaiblie.
- Backend261 réussis/19opt-in ignorés en80,26s, Ruff54 fichiers conformes ; container
  API/worker/fournisseurs factices isolés réussi. Aucun modèle réel appelé.
- APK debug installé identique au build final par SHA256 ; FixtureWorker présent
  dans le DEX debug et absent du DEX release, vérification effective des deux APK.
- Référence privée05B originale avec schedules :1/1 avant,1/1 après tests,1/1 après
  ouverture normale, Room8. Aucun nouveau baseline. Préférences AtomicFile personnelles
  et compagnons identiques à la clôture06B précédente et à l'avant-test ;59 fichiers
  privés/67preuves inchangés. Nettoyage limité aux fixtures et images cache synthétiques.
  Application normale rouverte, PID vivant, aucune exception fatale dans son log filtré.
- Room8/schéma/migration7→8, FSRS-6/21 paramètres, quotidien30/5 et sauvegardesv1/v2
  inchangés. Budgets ERNIE10/10,Whisper24/24 et8/20,Qwen intacts ; aucun07/08.
- Outillage de future qualification : émulateur, images système et /dev/kvm présents ;
  un AVD existant inventorié sans le démarrer ni le réutiliser. Prévoir un AVD neuf dédié,
  par exemple memopousse-reminders-06b-api35, après accord distinct. Aucun AVD créé,
  aucune permission ou notification réelle demandée/publiée, aucun Doze/reboot exécuté.

Les six checks du nouveau HEAD publié sont à consulter dans la PR#37, qui reste en
brouillon pour une **nouvelle revue**. Le précédent HEAD e5d5697 et ses checks verts
sont historiques ; ils ne valident pas à eux seuls cette correction. La préparation
à une revue logicielle est favorable, mais la notification réelle et les véritables
scénarios de mort du processus/Doze/reboot nécessitent toujours l'accord explicite et
l'environnement isolé définis dans le protocole. Pas de fusion automatique.
