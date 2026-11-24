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

## Revue06B RUNNING — 24 novembre2026

Le risque du HEAD e5d5697 est reproduit sur Android15/WorkManager réel : la réconciliation
froide peut supprimer un RUNNING valide avant execute. Correctif : préserver RUNNING
compatible, updateWork pour avancer un ENQUEUED/BLOCKED compatible sans interruption,
REPLACE pour génération/configuration obsolète et chaînage borné du successeur.
Voir REMINDER_DELIVERY, section de revue et protocole futur de notification réelle.
Banc UUID/debug uniquement, permission/diffuseur simulés, aucun essai réel autorisé.
Room8, FSRS/21paramètres,30/5 et sauvegardesv1/v2 inchangés. Référence05B et inventaires
privés préservés ; aucune inférence IA/STT. PR#37 reste en brouillon, sans fusion.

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

# Sprint06A — état matériel du 23 novembre2026

ADB n'est pas utilisable dans la session actuelle : ouverture de tcp5037 refusée.
Aucune nouvelle installation, réinitialisation de permission ou manipulation de
notes. Les traces06A préexistantes rapportent UI synthétique1/1 réussie, clair/sombre
130% et recréation ; persistance7 cas avec1 échec de fixture AtomicFile corrigée.
Les9 tests actuels de persistance, la barrière de révocation et le contrôle d'intégrité
05B du HEAD final restent à rejouer sur l'appareil autorisé, sans nouvelle référence.

59fichiers de l'inventaire privé PC inchangés,67preuves antérieures inchangées.
Aucun appel IA/STT, aucun budget modifié. Les captures examinées sont exclusivement
le banc synthétique06A ; aucune capture personnelle publiée. [Méthode et limites](REMINDER_POLICY.md).
Les rapports antérieurs ci-dessous sont conservés comme historiques.

---

# PR #28 — validation physique finale, 20 novembre 2026

ADB `0N14A16I24104423` en état device, téléphone RMX3834 Android15 déverrouillé.
HEAD examiné 3ff98271400a0d48b1ffc130586ba61ea445aa80 confirmé, checkout propre
avant corrections du banc. Installation debug0.7.0 et testAPK avec `adb install -r`,
sans désinstallation, pm clear, remplacement de base ou changement système global.
Aucun code de production/backend modifié pendant cette validation.

## Préservation sur appareil

Nouvelle référence privée closure-before avant installation, identifiant
804b2c00-5420-4aef-936a-12aa235d3d21, conservée sur le téléphone sans exporter de lignes.
Comparaison closure-after réussie après migration réelle Room5→6, après premier E2E
et après toute la suite finale. Empreintes identiques pour captures (dont H2), cartes,
événements, étapes, sessions, outbox, configuration, brouillons audio et fichiers audio.
Les schémas historiques ne sont pas réécrits. Les quatre copies vocales hôtes et les
deux registres historiques sont également vérifiés identiques à leur inventaire privé.
Les empreintes détaillées, bases, contenus, voix et images restent hors Git.

## Room et non-régression

Suite finale : **OK (83 tests), 74 actifs réussis et 9 opt-in ignorés**, zéro échec.
Cela comprend 40 tests Room cartes/révisions/propositions/sauvegardes : les sept tests
ProposalPersistenceTest demandés et un huitième ajouté, 23 ReviewPersistenceTest et
neuf BackupPersistenceTest. Les autres tests historiques audio/sync/accessibilité
restent actifs ; les tests nécessitant un opt-in sont exécutés séparément ci-dessous.

- Migrations réelles 5→6, 4→6 et 1→6 sur bases synthétiques, validation du schéma par
  Room, colonnes/données historiques comparées et foreign_key_check vide.
- Carte/provenance atomiques, double acceptation concurrente/idempotente, correction
  conservée après actualisation, rejet bloquant l'acceptation, révision de source ou
  serveur changée refusée, suppression logique et absence de résurrection.
- Édition après acceptation : origine AI_EDITED et provenance marquée, anciens événements
  et contenus évalués intacts. SQL en échec : rollback carte/provenance/décision.
- Archive v1 figée réellement restaurée deux fois ; cartes manuelles inchangées.
- Archive v2 des deux origines AI_ACCEPTED/AI_EDITED avec provenance identique ; propositions
  rejetées/en attente exclues, aucune configuration/consentement restauré, nouvelles
  captures LOCAL_ONLY sans outbox, réimport sans doublon, collisions divergentes refusées.
- Nouveau test : trigger SQL refusant la provenance pendant restauration ; zéro objet
  restant dans la base cible après rollback. Refus mémoire de 18 millions d'octets
  et anciens tests de rollback/import/concurrence toujours réussis.

## Parcours réel et SAF

`/tmp/memopousse-validation-venv/bin/python scripts/test-proposals-adb.py 0N14A16I24104423`
a terminé PASS avec ProposalPhoneTest.verifiedKnowledgeToRestorableAcceptedCard.
API/worker et token temporaires, loopback/ADB reverse dédié, bases source/cible
synthétiques nommées par UUID. Adaptateurs FakeExtraction/FakeCards en mémoire :
aucune connexion au fournisseur affiché `synthetic-card-fixture`/127.0.0.1:1.
La configuration personnelle n'est jamais utilisée ni remplacée.

Capture synthétique créée et synchronisée, extraction simulée, vérification via UI,
consentement cartes distinct et identité du fournisseur, deux propositions reçues,
question corrigée au clavier/sauvegardée, Activity recréée, une carte acceptée,
seconde proposition rejetée. Provenance consultée dans le détail, quiz avec réponse
absente avant révélation, autoévaluation et événement unique. CreateDocument/OpenDocument
réels, exportv2 avec une seule carte acceptée, prévisualisation cible vide sans écriture,
confirmation, restauration équivalente par hash canonique, deuxième import zéro ajout,
événement conservé, captures LOCAL_ONLY sans outbox. Les contrôles Room couvrent aussi
l'acceptation répétée et les éditions après acceptation.

BackupSafTest.realSafRoundTripOnIsolatedDatabases, opt-in backup_saf=true : **OK (1 test)**.
Annulation export/import/confirmation, rotation, document invalide, conflit, empreinte,
réimport, quiz restauré et réouverture Room réussis avec le fournisseur SAF local.
Seuls les documents synthétiques créés par ces tests sont supprimés via leurs URI.
Bases de test, token, reverse et processus temporaires nettoyés ; l'application normale
est rouverte (am start Status:ok). Aucun nettoyage de notes, H2 ou voix du propriétaire.

## Revue visuelle et limites

Écrans réels de production injectés avec dépendances synthétiques. Clair/sombre et
fontScale1.3 limités à leur composition, sans changer les préférences globales.
Dix images synthétiques inspectées en privé : consentement, identité fournisseur,
question éditable/clavier, décisions, provenance, quiz masqué/révélé et états
attente/obsolescence/erreur. Texte lisible et défilement possible ; cibles applicatives
contrôlées à au moins48dp, libellés accessibles, retour clavier et recréation d'Activity.
La question corrigée persiste après fermeture du clavier et recréation, sans acceptation
automatique. Les états d'erreur/attente/obsolescence de la revue UI sont injectés par
un client simulé, pas produits par un incident d'un service personnel.

Deux incidents du banc ont été corrigés sans retirer d'assertion : sélection du titre
d'un dialogue au lieu de son bouton ; action lancée avant activation après une réponse
asynchrone. Le ciblage exige un ancêtre cliquable/actif et attend la persistance Room.
Aucun défaut de production n'a été découvert. Le contrôle TalkBack complet, autres
fournisseurs SAF, très grands textes de consentement et génération Qwen réelle ne
sont pas qualifiés par ces essais. La revue visuelle Codex ne vaut pas audit humain
complet d'accessibilité. Aucun réglage de volume, thème système ou réseau modifié.

Aucun appel Whisper/Qwen/LiteLLM/cloud. Budgets03B24/24,03C8/20 inchangés ; qualification
cartes0/10, budget seulement proposé. Empreintes prompt/schéma/manifeste et journal
neuf vide vérifiés inchangés. PR #28 en brouillon, aucune fusion, aucun Sprint05.

---

# Sprint 04B-1 — validation physique finale de PR #27, 19 novembre 2026

Le téléphone `0N14A16I24104423` (RMX3834, Android 15) est revenu autorisé et
réellement déverrouillé (`showing=false`, `mInputRestricted=false`). HEAD initial
examiné `aa9924d87646063705ae0157a7af2120c758ba61`, PR toujours en brouillon.
Installation par `adb install -r`, sans désinstallation, effacement ou réglage global.

## Restauration et SAF réellement exécutés

- Les **neuf** tests `BackupPersistenceTest` réussissent, notamment le précontrôle SQL
  sur 18 millions d'octets et le refus de snapshot/preview sans mutation.
- `BackupSafTest`, opt-in `backup_saf=true`, **réussi sur l'appareil**. Écran produit,
  CreateDocument/OpenDocument et clavier système réels, fournisseur local Downloads.
  Source/cible Room isolées `backup-saf-UUID-{source,target}.db`, aucune archive de
  découvertes personnelles. Fixture : une capture synthétique, deux cartes, deux
  sessions (terminée/interrompue), trois étapes dont une révélée non évaluée et deux
  évaluations ; dix objets au total.
- Export fermé avec succès, relecture/validation SHA-256 et égalité du payload
  restauré ; preview seule sans écriture, annulation du sélecteur, de la preview et
  du dialogue de confirmation sans mutation. Confirmation puis restauration des dix
  objets, réimport avec zéro ajout, recréation d'Activity pendant la preview et après
  restauration sans duplication. Réouverture Room : cartes et événements persistants.
- Le même document synthétique est rendu invalide puis sélectionné réellement :
  erreur visible, état cible identique. Réécriture de la fixture valide et modification
  locale d'une carte : deux collisions (carte/étape), confirmation désactivée, refus
  par ViewModel et empreinte locale inchangée. Retour Android annule proprement.
- Quiz Compose réel sur les cartes restaurées : réponse initialement masquée,
  révélation et autoévaluation ; un seul événement supplémentaire et deux anciens
  événements intacts, puis arrêt de session et réouverture de la base.

Suite complète finale : **OK (73 tests)**, 65 actifs et 8 opt-in ignorés, incluant
les neuf cas BackupPersistenceTest, les migrations historiques et le test
ServerSettingsAccessibilityTest. 81 tests JVM, Lint debug/release et APK
 debug/release/instrumenté réussis. Backend non modifié ; ses 227 tests et Ruff
étaient validés au HEAD de départ et sont rejoués par la CI du complément.

## UX, accessibilité et corrections du banc

Captures d'écran **synthétiques** inspectées localement : clair et sombre, texte à
130 %, preview, confirmation, erreur invalide, conflit et quiz. Défilement et boutons
accessibles sans champ masqué bloquant ; cibles applicatives au moins 48 dp contrôlées.
Clavier réel du sélecteur utilisé ; aucune modification de police, thème ou volume
système. Les thèmes et la densité sont injectés uniquement dans la composition du
banc, l'écran produit est réutilisé avec ses modèles réels. Ce n'est pas un essai de
tous les fournisseurs SAF, ni un profilage exhaustif des animations/pertes de frames.

Les premières tentatives ont révélé une erreur de **nettoyage du test**, qui perdait
la permission temporaire du document après fermeture d'Activity et masquait l'erreur
secondaire. Le banc conserve maintenant l'accès persistant au seul document choisi,
puis supprime ce document synthétique et libère le grant. Une éventuelle erreur de
nettoyage est ajoutée comme erreur secondaire au lieu de masquer l'erreur primaire. Aucun changement de
permission globale ou du code de production nécessaire.

Une passe générale a révélé une fixture de conflit dépendant de l'ordre aléatoire
des UUID : la première carte n'avait pas forcément la première capture pour parent.
La fixture retrouve maintenant le parent par `captureId`. Clés étrangères, refus de
collision et assertions inchangés ; suite relancée intégralement.

Le test historique `ServerSettingsAccessibilityTest` passe à nouveau, sans modifier
son assertion auparavant bloquée par le verrouillage. **TalkBack complet non exécuté** :
la vérification des labels/cibles/navigation ne remplace pas un parcours vocal avec
le lecteur d'écran. Aucune promesse de conformité exhaustive d'accessibilité.

## Préservation et limites

Nouvelle référence d'empreintes, UUID `14bb018f-9190-4162-97f2-66efb7bc4709`, créée avant
installation/tests et comparée après. Captures dont H2, cartes, événements, étapes,
sessions, configuration, outbox, brouillons et fichiers audio comparés sur appareil ;
aucun contenu source exporté pour ce contrôle : comparaison réussie. Deux documents
synthétiques laissés par les essais interrompus sont identifiés par nom UUID, contenu
synthétique exact et SHA-256, puis retirés ; six fichiers de bases isolées anciennes
sont retirés par leur nom de fixture, jamais la base personnelle. Quatre voix et journaux privés hôtes
également contrôlés par SHA-256. Aucun appel modèle, 03B24/24 et 03C8/20 inchangés.

Les essais vierges concernent des bases isolées ; aucune restauration destructive
sur la base personnelle. Les captures de diagnostic ne sont pas versionnées. Aucune
validation de cloud SAF, chiffrement, médias restaurés ou grand corpus supplémentaire
revendiquée : limites et banc de volumes dans BACKUP_RESTORE. La recréation d'Activity
et la réouverture de Room sont testées ; aucune nouvelle extinction forcée du téléphone.
PR #27 à conserver **en brouillon**, sans fusion avant examen des résultats.

Les essais initialement bloqués et leurs résultats ci-dessous restent l'historique.

---

# Sprint 04B-1 — preuves de restauration, 19 novembre 2026

Téléphone `0N14A16I24104423`, RMX3834 Android 15, ADB autorisé. Installation debug
`adb -s SERIAL install -r ...` et APK de tests sans désinstallation/effacement.

## Exécuté

- 81 tests JVM ; Lint debug/release et builds debug/release/instrumenté réussis.
- `BackupPersistenceTest` : 8 tests réussis, bases privées de test nommées
  `backup-test-UUID.db`, supprimées uniquement par leur propre registre de fixtures.
  Équivalence des champs et liens, plusieurs révisions/instantanés, session arrêtée
  et active révélée, statistiques, nouvelle évaluation après import, réimport,
  séquences rebasées, conflit divergent, mutation après preview, rollback par trigger
  SQL, source tombstonée, état SYNCED/outbox/config/audio approuvé inchangés.
- Suite instrumentée sans UI : `am instrument -w -e notClass
  com.nikodindon.memopousse.ui.ServerSettingsAccessibilityTest ...` : **OK (71 tests)**,
  63 actifs et 8 opt-in ignorés. Migrations 4→5 et 1→5 historiques incluses ; aucune
  nouvelle migration, schéma Room5 inchangé. Pas de connectedDebugAndroidTest.
- Banc `BackupBenchmarkTest`, opt-in `backup_benchmark=true` : cinq cas indépendants,
  bases source/cible synthétiques ; égalité SHA canonique après chaque restauration.
  10 000 cartes et 20 000 évaluations traitées sans troncature. Résultats numériques
  seuls récupérés, pas de base personnelle. Voir BACKUP_RESTORE pour temps et PSS
  échantillonnée en fin de cas (pas de mesure de pic).
- `ReviewMigrationBaselineTest` phases closure-before/closure-after avec nouvel UUID
  `73f68dd4-3e8d-459f-8b5c-3d4c7fb415b7` : empreintes identiques de toutes les lignes
  captures/config/outbox/audio et quatre tables pédagogiques, plus fichiers audio.
  Calcul privé sur appareil, aucune donnée source copiée vers le PC.
- Inventaire privé des quatre voix/copies et deux journaux historiques : six
  empreintes vérifiées inchangées. Aucun appel modèle, 03B24/24 et 03C8/20 inchangés.

## Bloqué par le verrouillage — ne pas confondre avec une validation physique UX

Le téléphone était verrouillé (`showing=true`, `mInputRestricted=true`). Un lancement
complet de la suite a produit un échec de ServerSettingsAccessibilityTest
« Missing UI control: Paramètres » ; son assertion n'a pas été modifiée. Déverrouillage
simple demandé, sans réveil/déverrouillage forcé ni changement de réglage global.

Le test opt-in `BackupSafTest` est compilé mais reste **non exécuté** : écran produit,
CreateDocument/OpenDocument réels, bases synthétiques isolées, preview/annulation,
confirmation, double import et recréation Activity ; clair/sombre et densité texte
130 % injectés seulement dans la composition de test. Il n'exporte jamais les
captures personnelles et nettoie uniquement son document SAF synthétique par URI.
Ce dispositif préparé ne constitue pas une preuve d'UX réussie. Revue visuelle du
clavier/sélecteur, erreurs, thèmes, texte agrandi et parcours TalkBack complet restent
à effectuer après déverrouillage. Aucun screenshot privé publié.

Complément mémoire final : précontrôle SQL du volume avant hydratation des snapshots
et collisions locales, compilé avec JVM/Lint/builds réussis. Un neuvième test Room
(18 millions d'octets de texte, refus export/preview sans mutation) est compilé mais
**pas exécuté** : ADB est ensuite passé à unauthorized. Les tentatives d'installation
et de lancement ont été refusées, sans réinitialisation ADB. L'APK installé auparavant
ne prouve donc pas ce complément final. Déverrouillage/autorisation USB demandés.

PR en brouillon jusqu'à examen ; aucun nettoyage des quatre enregistrements ou H2.
Aucun backend de test nécessaire pour ce sprint, aucun réseau/config serveur modifié.

---

# Validation Android — Sprint 01B, 15 novembre 2026

## Sources et build observés

Base du sprint : 3583b9a. Branche : feat/android-backend-sync.
Implémentation : 1b0c755 (backend), 103b528 (Android/outbox), 5f247c2 (banc physique),
4c5d242 (export et confidentialité), 3939e69 (erreurs des paramètres),
2b7b758 (réponses périmées/configuration et relance). Aucun LLM, audio ou déploiement personnel.

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug \
  :app:assembleDebugAndroidTest :app:lintRelease :app:assembleRelease
```

**BUILD SUCCESSFUL**, dernière exécution complète : 33 s, 143 tâches (24 exécutées).
Debug 0.2.0/versionCode 2 compilé et installé ; release non signée compilée pour
contrôler sa politique réseau, sans publication ni installation de release.

APK debug : android/app/build/outputs/apk/debug/app-debug.apk, 12 136 841 octets.
SHA-256 du build final :
`801fb1cbdc1ba71541392d87e849c738e36b23d8f837520fd31dac799b6bd41d`.
Les sources du banc E2E sont celles du code final ; le script recompilait/installe
l’APK à chaque exécution. Une recompilation après commit peut changer la signature
ou les métadonnées de l’APK sans modifier les sources fonctionnelles.

Lint debug **et** release : zéro erreur, 13 avertissements de versions de dépendances
(9 GradleDependency, 3 NewerVersionAvailable, 1 AndroidGradlePluginVersion).
Aucune baseline, règle désactivée ou mise à niveau arbitraire. La ressource française
ayant provoqué un faux positif orthographique a été reformulée.

## Tests automatisés

| Groupe | Résultat observé |
|---|---|
| JVM | 25 réussis : CaptureRules 3, CaptureViewModel 3, HttpSyncApi 13, SyncPolicy 4, CaptureExport 2 |
| Room/Keystore sur Android 15 | 19 réussis : 1 test historique + 18 de persistance/sync/sécurité |
| Backend | 34 pytest réussis, anciens tests conservés ; Ruff check/format et pip check réussis |
| E2E physique réel | 5 phases strictes réussies : online, offline, restart, resume, cleanup |

JVM : sérialisation fidèle (Unicode/espaces et source fortement échappée), réponses
200/201/401/403/409/410/5xx, 429, timeout, JSON invalide/trop volumineux, dates/révision
invalides, révisions entières 64 bits et dépassement SQLite rejeté côté API, redirection inter-origines non suivie, certificat TLS auto-signé refusé,
URL release/debug, injection d’en-tête refusée, backoff borné. L’export utilise une
liste explicite de champs, sans destination, état de sync, configuration ou jeton ;
les suppressions masquées ne sont jamais exportées.

Room : insertion atomique capture/outbox et rollback via trigger SQLite en échec,
consentement des anciennes notes, désactivation, changement de destination sans
réaffectation, retry/backoff, réponse perdue et réouverture de base, auth bloquée,
conflit sans modification de révision, ancien 401 après réparation du jeton et
ancien échec après relance manuelle ignorés, suppressions avant/après envoi, acquittement
de création concurrent à une suppression, absence de doublon et conservation locale.
Keystore : round-trip après réinstanciation, AAD d’une autre origine et ciphertext
altéré refusés. NetworkSecurityPolicy debug : seul 127.0.0.1 accepte HTTP.

Migration : le helper room-testing initial présentait un AbstractMethodError dû au
mélange JSON serialization 1.8.1/core 1.7.3 dans son classpath de test. Aucune version
applicative n’a été forcée pour le contourner. Ce helper inutilisé est retiré : le
test construit la vraie base SQLite v1 depuis le JSON versionné, insère une source
Unicode, puis fait ouvrir/migrer la base par Room et son validateur de schéma v2.
Les assertions contrôlent source, dates, langue, état LOCAL_ONLY et outbox vide.
Aucune migration destructive ou réduction de couverture.

## Banc de synchronisation physique reproductible

```bash
# Dans le venv backend dev, depuis la racine, avec SDK/Java/ADB disponibles :
python scripts/test-sync-adb.py SERIAL_AUTORISE
```

Le script compile/tests/lint le debug, installe sans désinstallation ni pm clear,
puis crée un backend FastAPI réel sur un port loopback éphémère. Base, Bearer et
répertoire temporaires sont isolés ; le seul tunnel ADB reverse créé est retiré.
Aucun Docker, serveur personnel, réglage réseau global ou Tailscale modifié.

PhoneSyncTest utilise le vrai Application/repository/Room/WorkManager/HttpSyncApi et
le ViewModel des paramètres. Le fixture privé est transmis par stdin ADB shell -T,
jamais en argument de commande ni dans les logs ; il est retiré après les essais.
Le script refuse de remplacer une configuration serveur personnelle déjà présente.
Les captures préexistantes ne sont pas inscrites, envoyées ou supprimées.

Sur **0N14A15I24100733 / RMX3834 / Android 15**, phases réussies :

1. Création d’une note locale avant configuration, puis configuration via le vrai
   ServerViewModel (HTTP distant rejeté, jeton chiffré, test /ready authentifié).
   Nouvelle découverte créée localement et envoyée automatiquement par WorkManager.
2. Vérification SYNCED/Room et backend ; vrai POST répété depuis Android donnant
   200 sans doublon. La note antérieure reste LOCAL_ONLY et absente du serveur.
3. Arrêt du backend isolé. Nouvelle capture conservée dans Room avec outbox,
   tentative/erreur RETRY et état RETRY_WAIT.
4. Force-stop du seul processus MemoPousse, PID absent, relance puis nouveau
   processus d’instrumentation : UUID, source, configuration et file retrouvés.
5. Rétablissement du même backend/base et retour au premier plan : envoi automatique
   observé côté SQLite serveur, **sans Synchroniser maintenant** pour cette reprise.
6. Suppression locale masquée, tombstone confirmé, absence de ligne backend.
   Ancien CREATE rejoué depuis Android : 410/CONFLICT, sans résurrection.
7. Nettoyage des seules notes synthétiques ; UUID des notes préexistantes conservés,
   aucune opération de cette destination restante, oubli du serveur via ViewModel,
   jeton/fixtures/tunnel/backend temporaires retirés.

À chaque phase éligible, le banc lit les logs du **seul PID MemoPousse connu**, sans
les afficher ni les conserver, et vérifie l’absence du jeton temporaire. Le secret
stocké dans Room est vérifié chiffré, et n’entre pas dans le sérialiseur d’export.
Les cinq phases ont été réexécutées après l’ajout de ces contrôles et ont réussi.

Le script général `scripts/test-adb.sh SERIAL` exécute les 19 tests indépendants du
backend. PhoneSyncTest est conditionnel sans `sync_phase`/fixture : il peut apparaître
comme un test ignoré dans cette suite générale. Il a bien été exécuté séparément
avec les cinq phases strictes du script E2E ; aucun échec de phase n’est accepté.

## Politique release vérifiée dans l’APK

AAPT2 a inspecté les XML binaires réellement empaquetés :

- Debug : base cleartextTrafficPermitted=false, exception de domaine 127.0.0.1,
  includeSubdomains=false ; comportement aussi testé via Android NetworkSecurityPolicy.
- Release : base cleartextTrafficPermitted=false, aucune exception de domaine.
  L’optimisation renomme le fichier XML : le chemin est résolu depuis les ressources.
- Aucun TrustManager permissif ni HostnameVerifier personnalisé. TLS négatif testé
  avec un serveur de test auto-signé JVM, sans toucher aux certificats du téléphone.

## Limites du contrôle initial 01B (avant clôture UX)

Lors du contrôle initial, l’écran du téléphone restait verrouillé : les nouveaux champs/boutons Compose n’étaient
pas pilotés visuellement. Cette limite est levée par la clôture UX ci-dessous. Leur vrai ViewModel, la configuration, la connexion,
l’outbox et les workers réseau ont été testés par instrumentation. Les parcours
visuels capture/recherche/détail/export/suppression de 01A avaient été validés sur
ce téléphone ; ils n’ont pas été rejoués visuellement pendant 01B. Les tests de
non-régression du ViewModel et du sérialiseur restent verts.

Pas de redémarrage physique du téléphone, mode avion imposé, disque réellement
plein ni matrice API 26→36. Le force-stop avec réouverture et l’arrêt/reprise du
backend ont été réellement exécutés. WorkManager reste soumis à Doze/contraintes
fabricant ; son planning ne garantit pas une minute exacte. HTTPS/Tailscale sur un
serveur personnel n’a pas été déployé/testé : procédure seulement documentée.
Le warning Starlette/httpx et les annonces de versions restent visibles.

État CI/publication à consulter dans [PROGRESS](PROGRESS.md) ; la CI ne remplace pas
le banc physique. [Protocole et garanties](SYNCHRONIZATION.md).

## Publication

[PR #16](https://github.com/nikodindon/MemoPousse/pull/16) fusionnée dans main
(659ea7d), après six checks verts sur cdc8b82 :
[run push](https://github.com/nikodindon/MemoPousse/actions/runs/43730318076),
[run PR](https://github.com/nikodindon/MemoPousse/actions/runs/43730401844).
Le SHA-256 matériel du dernier APK installé a été relu et correspond au build
`801fb1cbdc1ba71541392d87e849c738e36b23d8f837520fd31dac799b6bd41d`.
Les fichiers fixture/état sont absents et aucun tunnel ADB reverse ne reste.

Correctif de frontière : un entier de révision hors domaine SQLite renvoyait 500.
Six cas supplémentaires (PATCH/DELETE/tombstone, deux dépassements) renvoient
désormais 422 ; les 34 tests backend passent. Le client valide les entiers signés
64 bits sans accepter chaîne/flottant : 25 tests JVM. Les cinq phases physiques
ont été rejouées avec ce correctif et réussissent ; aucun changement de migration.

Le correctif de borne est fusionné via [PR #17](https://github.com/nikodindon/MemoPousse/pull/17)
en 8151d0a, après six checks verts sur 2b21198 :
[CI push](https://github.com/nikodindon/MemoPousse/actions/runs/43733568963),
[CI PR](https://github.com/nikodindon/MemoPousse/actions/runs/43733573986).
Un test supplémentaire vérifie qu’à la révision maximale, PATCH renvoie 409 sans
mutation, tandis que lecture et tombstone restent possibles (34 tests backend).
La release du parseur final a aussi été recompilée : BUILD SUCCESSFUL en 17 s.


## Clôture UX 01B — téléphone réel, 15 novembre 2026

Contrôle effectué sur le RMX3834 Android 15, serial `0N14A15I24100733`, écran
720 × 1600. Le téléphone était connecté, autorisé et déverrouillé au démarrage.
Aucun contournement du verrouillage. APK courant puis APK corrigé installés avec
`adb -s SERIAL install -r` ; aucune désinstallation ni remise à zéro.

### Méthode et observations visuelles

Navigation réelle par les onglets, saisie dans les champs et interactions ADB à
l’écran, captures temporaires inspectées ; le contrôle ne se limite pas au ViewModel.
Backend FastAPI actuel, SQLite temporaire et jeton synthétique distincts de tout
serveur personnel ; écoute uniquement sur loopback et un seul ADB reverse dédié.
Aucun serveur personnel n’était configuré. La base applicative contenait zéro
capture au début ; deux découvertes synthétiques ont été créées avant activation
pour vérifier l’absence d’envoi rétrospectif sans consentement.

| État / élément | Observation sur le téléphone |
|---|---|
| Non configuré | Champs vides, synchronisation désactivée, bouton de reprise désactivé, compteur nul et absence d’envoi automatique explicitée. |
| Adresse incorrecte | HTTP distant rejeté ; message en français, champ d’adresse signalé, aucun appel vers cette adresse. |
| Connexion réussie | `/ready` réel authentifié ; « Dernier test : connecté », serveur compatible ; ce libellé ne prétend pas qu’une note a été envoyée. |
| Authentification refusée | Jeton synthétique incorrect : erreur lisible et champ signalé, jamais de jeton ni réponse HTTP brute affichés. |
| Serveur indisponible | Seul le backend de test est arrêté : message accessible après le bouton Tester, les captures restent locales. |
| En attente | Capture créée pendant la panne : indicateur « En attente de synchronisation » dans Mémoire ; compteur persistant. |
| Reprise | Backend rétabli : réception vérifiée dans sa SQLite, date du dernier envoi et retour du compteur à zéro. |
| Synchronisé / local | Mémoire distingue la capture reçue des deux captures antérieures à l’activation, restées « Sur le téléphone uniquement ». |
| Action nécessaire | Un jeton synthétique erroné enregistré bloque une nouvelle capture : indicateur dans Mémoire, compteur et dernière erreur dans les paramètres ; reprise après correction du jeton. |
| Reprise manuelle | Bouton actif après configuration ; « Synchronisation programmée » visible, sans promesse de délai précis. |
| Oublier le serveur | Dialogue explicite et lisible ; annulation puis confirmation contrôlées, serveur/jeton retirés et notes conservées. |
| Jeton protégé | Saisie masquée, clavier de mot de passe ; champ vidé après sauvegarde et texte expliquant la réutilisation du jeton enregistré. |
| Consentement | Case décochée par défaut, jamais cochée lors d’une sauvegarde de configuration de ce contrôle. |
| Clavier / défilement | URI avec Suivant vers le jeton, Terminé ferme le clavier ; champs, boutons et bas du formulaire accessibles par défilement. |
| Thèmes | Formulaire, libellés, boutons, indicateurs et retours lisibles en clair et sombre ; aucun changement du thème global. |

### Corrections constatées et apportées

- Interrupteur et case : tout le libellé devient cliquable, alignement centré,
  cibles d’au moins 48 dp, rôles accessibles Switch/Checkbox et une seule action
  de bascule par ligne. Le consentement reste indépendant et explicite.
- Résultat placé après Tester, défilement automatique vers le message et région
  d’annonce polie ; indication visuelle des champs URL/jeton en erreur. Modifier
  les champs ou quitter l’écran retire l’ancien résultat du test.
- Clavier : actions Suivant/Terminé, fermeture au lancement d’une action ; marges
  système consommées une seule fois et barre d’onglets masquée pendant la saisie,
  supprimant la zone inutilisée observée au-dessus du clavier.
- État non configuré explicite ; dernière erreur de synchronisation identifiée
  séparément. Un simple test de connexion échoué ne promet plus une reprise
  automatique lorsque rien n’est enregistré/activé.

### Reproduction des contrôles automatisés concernés

Depuis `android`, Gradle : `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug
:app:assembleDebugAndroidTest :app:lintRelease :app:assembleRelease`.
Instrumentation directe uniquement, sans `connectedDebugAndroidTest` :

```bash
adb -s SERIAL install -r android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s SERIAL shell am instrument -w -r \
  -e class com.nikodindon.memopousse.ui.ServerSettingsAccessibilityTest \
  com.nikodindon.memopousse.debug.test/androidx.test.runner.AndroidJUnitRunner
```

Le nouveau test navigue dans la véritable MainActivity, vérifie les libellés
cliquables et l’état des cases, la cible de 48 dp, le consentement initial décoché,
l’erreur d’URL effectivement visible et sa région d’annonce polie. Il ne sauvegarde
aucune configuration et n’inscrit aucune note. Le banc lit les descendants Compose
et défile progressivement pour éviter de sauter un contrôle entre deux pages.

`ThemePreviewTest` est un outil instrumenté **opt-in** de contrôle visuel, ignoré
sans argument `ux_theme`. Sur API 31+, arguments `light`, `dark`, puis `restore` :
seul le thème de MemoPousse est changé avec
[UiModeManager.setApplicationNightMode](https://developer.android.com/reference/android/app/UiModeManager#setApplicationNightMode(int)).
La phase `restore` retire la surcharge locale sur Android 15
([implémentation AOSP](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android15-release/services/core/java/com/android/server/UiModeManagerService.java)).
Ne jamais utiliser une commande de changement de thème global pour ce banc.

APK debug corrigé : SHA-256
`312c2dac4e843e65bef006dd9702a57e6511e2ed8ea898305bc99d011266b5ba`.

### Portée

La limite du formulaire non inspecté visuellement est levée sur ce téléphone.
Il s’agit d’un contrôle d’accessibilité élémentaire (libellés, cibles, état des cases,
retours lisibles/annonçables), pas d’un audit TalkBack complet. Pas de changement
forcé de police globale, de matrice appareils/API, de reboot physique ni de
validation d’un serveur personnel HTTPS/Tailscale. Les cas réseau TLS/conflit et
réponses malformées gardent la couverture automatisée décrite plus haut ; ils ne
sont pas assimilés à des parcours visuels intégralement rejoués ici.
Aucun travail LiteLLM, Whisper ou Sprint 02.


Résultats de clôture : **25 tests JVM réussis**, **20 tests instrumentés réussis**
(les 19 Room/Keystore/sécurité et le nouveau test UX). Le runner affiche
`OK (22 tests)` : les deux scénarios opt-in PhoneSyncTest et ThemePreviewTest sont
ignorés sans leurs fixtures/arguments. Les trois phases de prévisualisation du
thème ont été exécutées séparément avec succès ; les cinq phases réseau du sprint
initial ne sont pas revendiquées comme rejouées par cette suite générale.
Lint debug/release et compilation debug/release : réussis, aucune erreur bloquante.
Les 13 annonces de versions et les avertissements de dépréciation API 36 du getter
de test d’accessibilité compatible API 26 restent visibles.

Le lancement `scripts/test-adb.sh SERIAL` a été interrompu (code 143) après les
installations, avant son résultat instrumenté ; il n’est pas compté comme réussi.
La commande `am instrument -w -r` complète a ensuite été exécutée directement :
`OK (22 tests)`, aucun échec, avec les deux exclusions explicites ci-dessus.
Le test UX seul a également donné `OK (1 test)`.

Nettoyage vérifié dans les deux SQLite : les cinq notes synthétiques retirées,
aucune capture ni outbox restante sur le téléphone (état initial identique), trois
tombstones confirmés dans le backend isolé. URL/jeton retirés par la confirmation
Oublier, thème applicatif restauré. Le backend et notre tunnel ADB ont été arrêtés.
SHA-256 relu dans l’APK installé : identique au build corrigé indiqué plus haut.
Les captures d’écran/dumps temporaires et le jeton de test ne sont pas versionnés.

Publication de cette clôture UX : [PR #18](https://github.com/nikodindon/MemoPousse/pull/18),
commit applicatif 19243b3 ; voir ses checks Android/backend/container et son état de fusion.

## Sprint 02 — extraction et consultation IA, 15 novembre 2026

Base c6efd2c ; branche feat/ai-knowledge-extraction, version Android 0.3.0/code 3.
Room reste v2, aucune migration ni copie de connaissances IA dans Room.

### Builds et tests observés

- Gradle : testDebugUnitTest, lintDebug, assembleDebug, assembleDebugAndroidTest,
  lintRelease et assembleRelease réussis (dernier build 57 s, --max-workers=1).
  46 JVM sans échec : 12 KnowledgeApi, 8 KnowledgeViewModel, 14 HttpSyncApi et
  12 règles/capture/export/politique existants. Aucune baseline Lint ajoutée ;
  les avis de versions de dépendances ne sont pas des erreurs bloquantes.
- Certains lancements combinés antérieurs ont été interrompus par SIGTERM/143 ;
  ils ne sont pas comptés comme réussites. Relance avec terminal persistant et un
  seul worker réussie, sans désactivation de contrôle ni changement de dépendance.
- Instrumentation directe sur Android 15, série 0N14A15I24100733 : 20 réussites
  (19 Room/synchronisation/Keystore + 1 accessibilité serveur). Le runner affiche
  OK (22 tests), dont 2 hypothèses opt-in ignorées : PhoneSyncTest et ThemePreview.
- APK debug installé avec conservation des données, SHA-256 local **et installé** :
  `aa13a382fb7d21caeb4a90dd3c80ba4457b3260e830ac94649ed486f7a453798`.
  Aucun uninstall, pm clear, reset ou réglage global du téléphone.

### Parcours réseau réel, modèle synthétique

`scripts/test-sync-adb.py --ai SERIAL` a réussi : phases online, ai, ai_offline,
ai_resume, cleanup. API FastAPI + worker séparé + faux fournisseur HTTP dans des
processus de test loopback, SQLite/temporaire, Bearer synthétique et ADB reverse.
Aucun endpoint, conteneur ou clé personnel découvert/utilisé.

La capture legacy reste locale et non analysée ; une source synthétique synchronisée
produit trois catégories via le véritable adaptateur HTTP. Répéter l’analyse ne
relance pas le modèle (compteur du faux fournisseur : un appel pour cette source).
Une correction humaine persiste. Après arrêt/redémarrage de l’API, Android affiche
l’indisponibilité sans perdre la source, puis recharge les résultats à la reprise.
Le nettoyage révoque l’accord IA, supprime uniquement les UUID synthétiques suivis,
attend les tombstones et vérifie la liste initiale ; retire jeton, configuration,
fixtures, tunnel et processus de test. Une seconde capture créée visuellement est
également enregistrée par ai_register_visual avant ce nettoyage.

### Inspection visuelle réellement effectuée

Téléphone d’abord verrouillé : aucun contournement, demande de déverrouillage.
Inspection ensuite sur téléphone déverrouillé, thème sombre système existant :

- Le récit français original avec accents est lisible, avec accès à l’analyse.
- Connaissance, sujet Meiji et réflexion personnelle sont affichés séparément.
- Avertissement IA/non vérifié, modèle, fournisseur, état terminé, citations et
  provenance restent accessibles par défilement ; actions de 48 dp minimum.
- Nouvelle capture synthétique saisie au clavier, sauvegardée, synchronisée puis
  analysée depuis l’interface. Le clavier ADB ne sait pas injecter certains accents
  sur cet appareil : saisie synthétique ASCII, sans modification du clavier global.
  Les accents de la capture précédente et du résultat serveur s’affichent correctement.
- Dialogue de correction : texte saisi, clavier refermé, Enregistrer accessible,
  résultat « Corrigé par vous · Non vérifié ». Retour à la découverte originale :
  récit intact, aucune substitution par le résumé corrigé.
- Paramètres IA : destination/modèle, avertissement de coût/tokens, autorisation
  distincte de la synchronisation, automatisation décochée et exclusion explicite
  des anciennes notes ; contrôles et pied de page accessibles par défilement.
- Un correctif de cycle de vie suspend le chargement/polling en arrière-plan et
  efface les résultats en mémoire ; reprise limitée au premier plan et rechargement.

Les captures écran de preuve sont temporaires et synthétiques, pas committées.
Pas de nouvelle revendication d’inspection exhaustive TalkBack, thème clair IA ou
matrice appareils ; le formulaire serveur 01B conserve sa validation antérieure.
Les messages hors ligne IA sont vérifiés par instrumentation, pas par une nouvelle
inspection visuelle de chaque erreur. TLS/auth/redirections/réponses invalides et
fences de provenance sont couverts par tests déterministes.

### Limites

130 tests backend et 6 tests live optionnels ignorés ; faux fournisseur déterministe
≠ qualité d’un vrai modèle. Aucun endpoint réel explicitement autorisé n’a été fourni.
Pas de test live LLM, pas de déploiement personnel/Tailscale, pas de reboot physique
supplémentaire ni simulation de disque plein durant ce sprint. La source locale
reste utilisable hors ligne ; les résultats IA nécessitent le backend, sans cache.
[Publication et CI observée](PROGRESS.md) · [protocole et sécurité](AI_PIPELINE.md).

## Sprint 03 — Android 15, 16 novembre 2026

Installation `adb install -r`, sans désinstallation ni effacement ; téléphone
0N14A15I24100733. 57 JVM réussis ; builds/Lint debug et release réussis.
28 tests Room (10 audio + 19 existants) réussis : double approbation, rollback capture/
outbox/audio, correction conservée, suppression après approbation et réponse tardive,
consentement cloud et destination, migration 2→3 conservant capture et opération existante.
Les trois premières erreurs du nouveau test provenaient d’une fixture sans jeton chiffré,
refusée conformément au contrat ; fixture corrigée, puis 28/28 ; test de permission refusée ajouté, 29/29.

`scripts/test-sync-adb.py --audio SERIAL` exécuté réellement avec backend/base isolés,
faux fournisseur STT et WAV synthétique. Phases online, audio_online, offline,
audio_offline, restart, audio_restart, resume, audio_resume et cleanup réussies.
Le processus est réellement force-stoppé. Le fichier/hash et la file survivent ;
WorkManager reprend automatiquement au rétablissement. Correction Unicode, double
validation → une capture, synchro confirmée, replay sans nouvel appel STT et suppression
des seuls UUID de test. L’ensemble des identifiants des notes préexistantes est inchangé.
Le jeton synthétique a été recherché uniquement dans les logs du PID MemoPousse,
sans fuite observée ; aucune clé LiteLLM n’a été transmise au téléphone.

Ce parcours valide le protocole, pas la fidélité acoustique. Annulation explicite de l’enregistrement avec confirmation ajoutée, builds/Lint
debug et release réussis. Le microphone natif et
la réécoute nécessitent une observation séparée : téléphone reverrouillé après le banc,
déverrouillage demandé ; aucune validation visuelle revendiquée à ce stade.

Revue de concurrence : le champ édité conserve maintenant les saisies locales face
aux réponses tardives, à un rafraîchissement Room ou à un aller-retour entre brouillons
avant commit. Cinq tests JVM supplémentaires couvrent ces courses, y compris un texte
volontairement effacé. Total final : 57 JVM. La permission refusée est simulée par un
Context instrumenté ; le dialogue Android réel reste à observer après déverrouillage.

## Sprint 03 — contrôle visuel réel, 17 novembre 2026

Le téléphone Android 15 a été retrouvé déverrouillé, sans contournement. APK du head
abaf971 installé sans effacement. Écran audio inspecté visuellement sur appareil :
explications, démarrage, compteur permanent, état local, réécoute, service et suppression.

- Dialogue Android réel observé ; refus testé puis message « Microphone non autorisé ».
  Une permission temporaire permet ensuite l’enregistrement natif ; indicateur Android
  microphone et compteur de durée visibles. Pas de microphone au lancement.
- Premier clip local : 54 s, 662 Kio. Un changement d’écran intervenu pendant le banc
  a déclenché l’ouverture du dialogue d’annulation ; retour à l’accueil Android pour
  arrêter le micro. Le fichier finalisé est conservé. Ce n’est pas un test acoustique.
- Réécoute MediaPlayer démarrée et arrêtée par les boutons, état « Arrêter la lecture »
  observé. Arrêt réel du processus, relance : brouillon présent et SHA-256 du fichier
  inchangé. Aucun binaire audio copié sur le PC ni envoyé au backend/fournisseur.
- Second clip court : compteur visible à 2 s, arrêt explicite « Arrêter et conserver »,
  durée finale 2 s / 40 Kio. Annulation confirmée d’un troisième clip : seul ce clip
  est supprimé et le microphone arrêté ; les deux précédents restent présents.
- Thèmes sombre et clair inspectés avec le helper limité à l’application ; réglage
  propre à MemoPousse restauré ensuite, aucun thème global modifié. Boutons visibles
  mesurés 96–104 px de hauteur à densité 2, soit 48–52 dp. Aucun libellé coupé observé.
- Serveur non configuré : message compréhensible, audio local conservé, aucun upload
  autorisé. Défilement permet d’atteindre les commandes inférieures.
- Les deux clips réels identifiés par leurs dates de création sont supprimés avec
  confirmation via l’interface ; répertoire audio vide après ce nettoyage ciblé.

La validation ci-dessus clôt le blocage physique du 16 novembre. Elle vérifie
l’enregistrement, le décodage et les commandes de lecture, pas une mesure auditive
contrôlée de fidélité ni une qualification acoustique de Whisper. L’envoi/transcription
reste testé avec WAV et fournisseur synthétiques ; ERNIE n’a reçu aucun audio.

### Correction, clavier et restauration du texte

Le banc `--audio --hold` a été exécuté avec fournisseur et WAV synthétiques, puis
l’écran de transcription inspecté : clavier ouvert, caractères Unicode conservés,
défilement et bouton d’approbation accessibles au-dessus du clavier. Une correction
entièrement synthétique a été approuvée par le bouton : détail de la découverte et
lien de réécoute visibles, une seule création confirmée sur le backend isolé.
Son UUID réel a été inscrit au registre de nettoyage du banc ; aucun résultat n’a
été substitué ni aucune assertion de non-régression désactivée.

Un défaut visuel a été reproduit lors d’un retour à l’écran : sélection restaurée
avant la première émission Room, champ affiché vide malgré la correction persistée.
Correction : sélectionner à l’arrivée effective du brouillon et initialiser l’éditeur
sur sa première émission. Réinstallation sans effacement, texte retrouvé et approbation
UI réussie. Nouveau test JVM de restauration asynchrone : **58 JVM** au total,
Lint/builds debug et release réussis. Les observations de refus, enregistrement et
réécoute sont de vrais contrôles sur téléphone, pas uniquement le Context simulé.

## Sprint 03B — 17 novembre 2026 : vraies inférences Whisper, voix importée

RMX3834 Android 15, serial 0N14A15I24100733. APK debug et APK de test recompilés et
installés avec `adb -s SERIAL install -r`, jamais désinstallés ni données vidées.
59 JVM ; Lint debug/release, assembleDebug/Release et assembleDebugAndroidTest réussis.
Instrumentation directe générale : **31 exécutés avec succès, 3 opt-in ignorés**
(runner affiche OK (34 tests), pas 34 tests actifs). Dont nouvelle vérification de
langue japonaise dans l'approbation Room ; aucune migration Android ajoutée (Room v3).
Les deux bancs Whisper ci-dessous exécutent leurs phases séparément.

Deux parcours `scripts/test-whisper-adb.py --profile FAST|MEDIUM --import-fixture
--authorized --root ...` réussis : setup / import / offline / restart / finish / cleanup.
Fichier TTS vocal A1 importé (WAV 4,344 s, hash au rapport), **pas enregistré au micro**.
Le mode microphone a été tenté sans appel Whisper : une attente UI a été corrigée,
puis le garde-fou a constaté volume média nul avant capture. Aucun réglage global
modifié, aucune interaction de déverrouillage contournée. La demande d'intervention
physique n'ayant pas reçu de réponse, aucune nouvelle voix naturelle n'est qualifiée.

Brouillon local et consentement vers backend loopback isolé, panne avant upload,
arrêt réel du processus et réouverture, persistance du fichier/file, rétablissement,
vrais Small/MEDIUM CPU INT8, résultat visible dans champ éditable. ACTION_SET_TEXT
corrige le texte synthétique, puis clic d'approbation réel et seconde approbation :
une seule capture Room et une seule création backend. Source audio/hash et texte STT
brut associés à la correction, listes d'UUID préexistants vérifiées intactes.
Suppression uniquement des fixtures, config/jeton temporaires oubliés, tunnel ADB
retiré, processus/base/stockage backend isolés supprimés. Aucun ancien contenu envoyé.

FAST 13,010 s et langue cs erronée, MEDIUM 20,141 s et mots « poules / wacker » :
**pipeline technique réussi, fidélité acoustique non réussie**. Ne pas confondre le
texte corrigé avec la sortie du modèle. Locale UI non imposée à l'upload ; langue
détectée conservée, mais mauvaise détection cs non corrigée par simple édition française.
Cette limite et les omissions nécessitent un suivi avant usage multilingue quotidien.

[Corpus, paramètres, mesures et limites](WHISPER_SMALL_MEDIUM_BENCHMARK.md).
Pas de test Android Whisper en CI ordinaire, pas de capture privée ni génération IA.
Les validations microphone/réécoute du Sprint 03 sont conservées séparément ; elles
ne prouvent pas le parcours microphone → vraie transcription de 03B.

## Préparation 03C — 17 novembre 2026, aucune nouvelle inférence

Voir [diagnostic acoustique 03C](WHISPER_03C_ACOUSTIC_DIAGNOSIS.md).
Huit WAV historiques intacts et décodages PCM/PyAV/FFmpeg identiques ; pas de clipping.
Intelligibilité TTS non certifiée sans écoute humaine ; aucune conclusion générale sur
Whisper. Auto/fr/ja explicites avant envoi, langue détectée séparée de la correction
et capture approuvée protégée. Migration Room 3→4 additive, backend SQLite v5 inchangé.
Chronologie et métriques de segments préparées sans changer les paramètres d'inférence.
Corpus humain seulement proposé : consentement, voix japonaise et fichiers manquants.
Nouveau budget **20 proposé, non autorisé, zéro appel exécuté** ; ancien 24/24 inchangé.
Aucun Qwen/cloud ni activation du microphone. Volume média nul ne bloque pas la parole
humaine directe. PR #25 reste brouillon ; ne pas fusionner sur la seule CI ni lancer 04.

Validation déterministe 03C : 60 JVM, 34 tests instrumentés actifs + 3 ignorés
(runner OK (37 tests)), Lint/builds debug/release et APK de tests réussis.
Installation -r sans effacement ; aucun enregistrement humain ni appel Whisper.
Les tests Room vérifient 3→4, conservation du brut/correction, verrouillage de la
langue demandée après envoi, correction persistante après réponse tardive et
immutabilité de la capture approuvée. Ce résultat ne constitue pas une écoute humaine.

Le banc `scripts/test-sync-adb.py --audio SERIAL` passe aussi en 03C avec fournisseur
STT **simulé** : online/audio_online, offline/audio_offline, restart/audio_restart,
resume/audio_resume et cleanup. API réelle isolée, approbation/capture/sync, reprise,
idempotence et tombstones vérifiés. Notes préexistantes conservées ; fixtures seules
nettoyées, serveur/jeton/tunnel temporaires retirés. Aucun modèle Whisper ou Qwen
appelé : ce succès vérifie le logiciel, pas la fidélité acoustique.

## 03C-FR-v2 — huit comparaisons sur voix naturelle, 18 novembre 2026

[Rapport français](WHISPER_03C_FRENCH_VOICE.md). Quatre clips enregistrés et écoutés
par le propriétaire dans MemoPousse, mêmes fichiers Small/Medium, CPU INT8/fr explicite.
Huit appels sur huit consommés, sans retry, 8/20 au registre 03C ; ancien 03B 24/24 intact.
TTS/japonais suspendus explicitement, aucun budget réaffecté ni voix privée publiée.
WER regroupé : Small 7,35 % contre Medium 2,45 % ; temps moyens 20,8 s / 67,4 s,
pics RSS 827 / 2217 Mio. Medium meilleur sur H1 et H4, pas de gain de sens sur H2/H3.
Négation H2 conservée dans les deux, écholocation à corriger ; H4 sans phrase entière
manquante repérée, mais sommeil/souhait altérés par Small et corrects dans Medium.
Une faible erreur de mots ne garantit pas la fidélité du sens. Pas de comparaison
auto/fr indépendante ni de généralisation au bruit, à d'autres voix ou langues.

Pipeline H2 complet vérifié : véritable upload Android, worker Small réel compté
comme troisième essai, réception Room, correction/approbation par le propriétaire,
une seule capture Room/API au même UUID et texte identique, SYNCED et outbox vide.
Transcription brute, audio et provenance préservés, approbation répétée idempotente.
Les quatre originaux et copies voix restent conservés jusqu'à accord explicite de
nettoyage. Paramètres/tunnel/API temporaires retirés après contrôle, sans effacer les
données. Acoustique et parcours favorables à un pilote français **supervisé**.
PR #25 reste brouillon, aucune fusion, aucun appel cloud/Qwen/LiteLLM ni Sprint 04.

## Sprint 04A — cartes et quiz locaux, 18 novembre 2026

Base `daa4a5c`, branche `feat/04a-local-review-cards`, Android 0.5.0/code 5,
Room 5. RMX3834 Android 15, **0N14A16I24104423**, déverrouillé par le propriétaire.
Le téléphone a été confirmé après raccordement ; un autre appareil détecté n'a pas
été manipulé. Installations uniquement `adb -s SERIAL install -r`, instrumentation
directe ; aucun uninstall, pm clear, connectedDebugAndroidTest ou réglage global.

### Migration réelle et protection des données

`python scripts/test-review-adb.py SERIAL --migration-from-v4` a réussi : APK de tests
installé avant le nouveau target, empreintes privées calculées sur l'appareil en v4,
installation conservatrice, ouverture v5 puis comparaison identique des lignes de
captures, sync_outbox, sync_config, audio_drafts et de tous les fichiers audio.
Les contenus ne sont pas copiés sur le PC : seule la preuve de réussite est retournée.
La copie complète de base initialement envisagée a été refusée par le contrôle
automatique et abandonnée au profit de cette vérification locale moins intrusive.
L'empreinte de référence reste privée sur le téléphone, sans réinitialisation.

Les tests de migration reconstruisent aussi les schémas exportés 4 et 1, peuplent
les colonnes et comparent chacune après ouverture Room 5. Le cas v4 contient sources
LOCAL_ONLY, SYNCED et PENDING, outbox, configuration et brouillon audio approuvé
avec texte brut/correction/langues/provenance synthétiques. Aucun ancien champ
n'est modifié, aucune carte n'est créée automatiquement.

### Parcours UI réel et durabilité

Les cinq phases baseline-before / baseline-after / prepare / exercise / resume
ont réussi sur l'appareil. La fixture possède un UUID privé enregistré et un marqueur
`[04A TEST]` ; le banc refuse un serveur personnel activé ou des cartes préexistantes.

- Deux cartes saisies et sauvegardées dans la vraie interface ; Unicode conservé,
  source en lecture seule et apparition immédiate dans la liste.
- Question seule dans l'arbre d'accessibilité ; réponse absente avant révélation.
- Révélation explicite, recréation réelle d'Activity, double activation du même
  contrôle : un seul événement, carte suivante avec réponse cachée.
- Arrêt réel par `am force-stop`, relance puis Reprendre : première évaluation
  conservée, deuxième carte correctement restaurée, aucune évaluation rétroactive.
- Deuxième évaluation, résumé avec un À revoir et un Correct ; historique durable.
- Édition question en révision 2, ancien événement conservé en révision 1 avec son
  contenu d'origine ; pas d'écrasement historique.
- Suppression confirmée de la première carte : source conservée et une carte restante.
- Suppression de la source depuis son vrai dialogue, avec avertissement cartes et
  historique : dernière carte/étapes/événements retirés. Seule la fixture est supprimée.
- Comparaison finale des empreintes des anciennes données et audios : identiques.
  Métadonnées de session synthétique et registre de fixture seuls nettoyés.

`ReviewPersistenceTest` vérifie en bases temporaires : cartes multiples, collisions
UUID, sources absentes/supprimées, niveaux/révélation, double clic, révisions optimistes,
instantanés historiques, modification pendant session, cascades physiques/logiques,
rollback, reprise après réouverture, statistiques et ordre en cas d'heure identique,
recherche Unicode et 1 000 cartes avec lectures bornées et étapes distinctes.
`SyncPersistenceTest` vérifie aussi cartes/historique face au véritable accusé CREATE
simulé arrivant après une suppression concurrente, sans changer ses assertions réseau.
La surveillance de source du ViewModel retire un brouillon devenu orphelin ; les
saisies restent conservées après un échec SQL tant que la source existe.

### Validation technique et périmètre

Les tests JVM, instrumentés et les builds/Lint finaux sont récapitulés dans PROGRESS.
Les scénarios opt-in sont comptés séparément ; les tests standard restent sans modèle
ni serveur personnel. Une CI verte ne remplace pas les observations physiques.

Le premier émulateur jetable API 36 a servi à mettre au point le banc avant le
raccordement du téléphone ; il a été arrêté pour libérer la RAM. Les erreurs initiales
étaient une fixture de recherche dont les deux réponses contenaient le même mot et
les sélecteurs UI de champs/dialogues. Le défilement entre écrans/questions a été
corrigé, puis le parcours physique complet a réussi avec les assertions inchangées.
Pas de validation de reboot physique, panne disque réelle ou audit TalkBack exhaustif.
Cartes sans planification/FSRS, statistiques déclaratives, aucun appel IA/STT/cloud.
Les quatre voix 03C et journaux 24/24 et 8/20 restent préservés hors Git.

### Résultats finaux 04A et inspection visuelle

65 JVM réussis, 55 tests instrumentés actifs réussis et 6 opt-in ignorés : runner
OK (61 tests). Les 21 nouveaux cas Room ont été revérifiés séparément sur le téléphone
après ajout explicite des états LOCAL_ONLY/SYNCED/PENDING au schéma v4 de départ.
227 backend réussis/19 live ignorés ; Ruff backend et script de test ADB réussis.
Lint debug/release : zéro erreur, 16 avertissements de versions/pluriels existants,
aucune baseline. APK debug/release et APK instrumenté compilés avec succès.

Liste, détail, Progression, question cachée et réponse révélée ont été inspectés sur
les captures du vrai téléphone en thèmes clair et sombre. Police 130 % injectée dans
la composition de test uniquement : pas de changement de police système. Titres et
boutons se replient sans troncature observée, défilement disponible ; les cibles des
interactions sont contrôlées à 48dp minimum. L'inspection initiale montrait une liste
repoussée sous les indicateurs : Progression est maintenant séparée et une session
active présente Reprendre au lieu de commandes concurrentes de nouvelle session.

Le premier ACTION_CLICK sémantique ne montrait pas le clavier ; cette capture n'est
pas retenue comme preuve IME. Un vrai appui injecté a ensuite ouvert la fenêtre de
clavier Android, présence vérifiée par TYPE_INPUT_METHOD. Les images finales montrent
Enregistrer et Annuler au-dessus du clavier, en clair et à police 130 % sombre.
Les captures privées ne montrent que les fixtures et ne sont pas publiées dans Git.
Thème applicatif restauré après chaque inspection. L'arbre d'accessibilité est testé,
sans prétendre à un audit humain exhaustif sous TalkBack.

Sur le code final, le parcours prepare/exercise/force-stop/resume et la visite de
Progression ont réussi ; les variantes visuelles ont leur propre registre et leur
nettoyage. Seuls les UUID synthétiques enregistrés ont été retirés. Le contrôle final
`ReviewMigrationBaselineTest/after-pipeline` confirme captures, outbox, brouillons et
fichiers audio d'origine strictement identiques aux empreintes prises avant 04A.

`scripts/test-sync-adb.py --audio SERIAL` : neuf phases réussies et nettoyage terminé,
vrai backend SQLite isolé, faux STT HTTP. Panne, arrêt du processus, reprise automatique,
correction, approbation unique et tombstones validés. Aucun moteur Whisper/Qwen/cloud.
La configuration de test a été oubliée, sans URL/Bearer actif ; son epoch a été
renouvelée conformément à la protection contre les réponses tardives. La conservation
stricte de sync_config avait été contrôlée avant/après la migration et avant ce banc.
Liste ADB reverse vide après retrait du tunnel. Aucun autre service modifié.

APK debug du build et APK installé : SHA-256 identique
`c94c3c8a6ec61c9b9eb6cada10012c7653ff8729a0c0c2e56fccb33add151aff`.
Publication et CI du HEAD final : [PR #26](https://github.com/nikodindon/MemoPousse/pull/26),
maintenue en brouillon pour examen sans fusion automatique.

## Clôture 04A — 19 novembre 2026

HEAD examiné b8dcd11 confirmé inchangé, puis correction du bouton d'historique avec
une ligne d'anticipation. Aucun changement des transactions, migrations ou schémas.
68 JVM réussis (3 nouveaux tests de pagination), 56 instrumentés actifs et 6 opt-in
ignorés : runner OK (62 tests). Les 22 tests Room couvrent notamment 101 événements,
frontières de pages, évaluations répétées, édition pendant session, rollback,
suppressions transactionnelles et migrations 4→5/1→5.

Téléphone RMX3834 Android 15 confirmé 0N14A16I24104423, déverrouillé. Installation -r,
sans effacement. Nouvelle référence d'empreintes de clôture créée sur appareil avec
UUID dédié, sans réécrire l'ancienne référence de migration. Avant/après : toutes
les anciennes lignes captures/outbox/configuration/audios et toutes les lignes
pédagogiques préexistantes ainsi que les fichiers audio sont identiques. Aucun
contenu privé exporté, aucune capture personnelle/H2 ni voix supprimée.

Parcours ReviewPhoneTest prepare/exercise/force-stop/resume réussi : une évaluation
par étape, reprise, édition et conservation de l'ancien événement. Après édition,
le contrôle UI vérifie explicitement que le bouton supplémentaire n'existe pas
pour l'unique événement historique. Nettoyage limité aux UUID synthétiques du banc.
Toutes les migrations et tests transactionnels utilisent des bases distinctes.

Lint debug/release : zéro erreur ; tests JVM, APK debug/release et APK instrumenté
réussis. APK installé/build SHA-256 : `2437c9a19d25efb3265d7c1c5ed6f8663e258a9395ad6ef62d3e929946789889`.
Les six checks du nouveau HEAD et la CI de fusion sont suivis sur
[PR #26](https://github.com/nikodindon/MemoPousse/pull/26).
Aucun appel Whisper/Qwen/LiteLLM/cloud ; journaux 03B 24/24 et 03C 8/20 intacts.

**Sprint 04A validé pour un pilote local supervisé, sans prétendre qu'une sauvegarde
pédagogique est déjà disponible.** Sauvegarde/export dédiés des cartes et événements
avec restauration vérifiée : priorité avant usage intensif, pas encore implémentés.
Autoévaluations déclaratives, pas de FSRS, de génération IA, de synchronisation
pédagogique ou de preuve scientifique de mémorisation. Aucun 04B/05 démarré.

### Incident de préparation CI et correctif limité au runner

Le backend PR du SHA 3364d63 a atteint les 10 minutes de timeout avant les tests,
pendant l'installation de FFmpeg : petits paquets servis lentement et `Ign:` répétés
sur `azure.archive.ubuntu.com`. Le backend push du même SHA a installé les mêmes
outils et passé 227 tests/19 ignorés. Une relance backend seule est restée dans la
même préparation ; les tests ne sont jamais déclarés réussis sur ces tentatives.
[Exécution historique](https://github.com/nikodindon/MemoPousse/actions/runs/44479692916).

Le complément CI retire uniquement l'entrée exacte du miroir Azure de
`/etc/apt/apt-mirrors.txt` du runner GitHub éphémère, si FFmpeg doit être installé.
Les miroirs officiels archive.ubuntu.com/security.ubuntu.com déjà présents restent
configurés, avec signatures de paquets et TLS inchangés. Aucun runner personnel,
pare-feu ou service local modifié ; aucune assertion, étape de test ou timeout du
job supprimé. Le filtre a été vérifié sur fixtures isolées (HTTP/HTTPS Azure,
fallbacks conservés et noms ressemblants non modifiés), puis est validé par les six
checks du nouveau HEAD. Source du format :
[configuration officielle des runners](https://github.com/actions/runner-images/blob/main/images/ubuntu/scripts/build/configure-apt-sources.sh),
[incident mainteneur](https://github.com/actions/runner-images/issues/14594).

## Sprint 04B-2 — état initial avant la validation complémentaire du 20 novembre 2026

Appareil prévu 0N14A16I24104423. Baseline de préservation Room5 enregistré avant
modification (phase closure-before, identifiant privé c401cba7-d6b4-45dd-a2cd-687b5681219a).
Le téléphone est ensuite passé à **unauthorized**. Aucun nouvel APK installé ; aucune
migration réelle du propriétaire exécutée. Réautorisation USB demandée, aucun verrou
contourné, paramètre global changé, pm clear ou désinstallation effectué.

Ne pas revendiquer de validation physique Room6, migration5→6/1→6, UI de propositions,
quiz IA ou SAF v2 à ce stade. Bancs prêts : ProposalPersistenceTest, migrations enrichies
ReviewPersistenceTest et ProposalPhoneTest opt-in. `scripts/test-proposals-adb.py SERIAL`
lance exclusivement une API/worker fictifs loopback et des bases synthétiques, jamais
Qwen/STT/cloud ; nécessite l'appareil autorisé/déverrouillé et les APK de test à jour.

Parcours prévu : capture synthétique synchronisée vers backend isolé, extraction
fictive, vérification humaine via UI, consentement cartes distinct, deux propositions,
édition/acceptation une/rejet autre, Activity recréée, quiz/événement, SAF v2 puis
restauration dans une autre base et réimport sans doublon. Aucun remplacement de la
configuration personnelle. Contrôle closure-after et inventaire privé à comparer
après installation avant toute conclusion de préservation physique.

Les quatre voix et journaux historiques restent privés, sans suppression autorisée.
Budgets03B24/24 et03C8/20 inchangés ; aucune inférence réelle nouvelle. Les résultats
physiques des anciens sprints restent des preuves historiques, pas celles du nouveau
code. TalkBack complet reste non réalisé.

Contrôles sans appareil : 89 tests JVM réussis ; schéma6 généré, précontrôle SQL5→6
conforme sur données synthétiques ; 253 tests backend réussis/19 opt-in ignorés et
Docker fictif isolé terminé code0. Ils ne remplacent ni la migration Room réelle ni
l'inspection UI. Aucune donnée personnelle Android lue/exportée depuis unauthorized.

Lint debug/release et assemblages debug/release/AndroidTest réussis en local ; 89 JVM
sans échec. Zéro erreur Lint, 21 avertissements (dépendances/pluriels/dictionnaire).
Dernier nettoyage de validations identiques revérifié par une passe Gradle distincte ;
résultat final et six checks suivis sur PR #28. Le runner physique refuse effectivement
unauthorized avant création de backend/worker : aucun nouveau test Room/UI exécuté.

## Sprint05A — 21 novembre 2026, validation en cours

Téléphone attendu0N14A16I24104423, Android15 RMX3834, ADB device et déverrouillé au
départ. Installation par adb install-r, aucune désinstallation/pm clear. Référence
privée closure-before Room6 puis closure-after Room7 : tests réussis ; toutes les
anciennes lignes (captures/H2, outbox/config, audios, cartes/événements/sessions/étapes,
provenance et brouillons de propositions) et les fichiers audio comparés sur appareil
sans export de contenu. La projection nouvelle est volontairement exclue du hash
des anciennes tables.

42 tests Room ciblés réussis : FSRS10, cartes24 et propositions8, avec migrations
6→7/1→7, rollback, suppression et réimport. Test supplémentaire des deux origines IA
avec historique et rebasage compilé, exécution finale encore attendue.
Banc FsrsBenchmarkTest opt-in réussi :100/1000/10000 cartes,20000 événements,
comparaison de chaque projection restaurée ;302,574s, métriques dans FSRS_SCHEDULER.

Le téléphone s'est verrouillé pendant le banc : aucun contournement ou changement
système. Quiz physique final (trois évaluations avec oubli), suite instrumentée
complète et comparaison finale attendent son déverrouillage. L'APK de test seul a
été mis à jour après le banc ; aucune donnée effacée. Aucun modèle/serveur IA appelé,
aucun changement de réseau, service, backend ou budget. TalkBack complet reste hors
validation ; aucune nouvelle interface quotidienne n'est livrée au Sprint05A.

## Sprint 05A — validation physique finale du 22 novembre 2026

Cette validation clôt les attentes matérielles du compte rendu du 21 novembre,
sans effacer ce compte rendu ni rejouer le benchmark. HEAD applicatif examiné et
testé : `2627613869d5b9bb9c4aa738908d8c0aebe5f83b`, checkout propre, six checks verts.
Téléphone `0N14A16I24104423`, Android 15 RMX3834 : ADB `device`, écran réellement
déverrouillé (`showing=false`, `mInputRestricted=false`). Aucune installation nouvelle
nécessaire : APK debug/test déjà installés du HEAD examiné, empreintes locales
respectivement `af298658604ec35e62e3e9d723a86f13c08156893dd7ec606d8d914f7bc1a84f`
et `0d00043ba6ead8119ee4838063869c10ff69d1ba889807e641e6032ceb8af4af`.

### Tests effectivement exécutés

Instrumentation directe, sans connectedDebugAndroidTest, désinstallation ou pm clear.
Tous les scénarios métier emploient des bases synthétiques dédiées, supprimées par
leurs propres finally/After ; la base personnelle n'est jamais cible de restauration.

- `ProposalPersistenceTest.fsrsForBothAiOriginsSurvivesRestoreAndSequenceRebase` :
  **1/1 réussi, 1,689 s**. AI_ACCEPTED et AI_EDITED évaluées, provenance/révisions,
  restauration d'événements dans une base non vide, séquences rebasées, état mathématique
  complet identique, UUID du dernier événement conservé, second import sans décalage
  et sans mutation de l'événement local préexistant ni création d'outbox.
- `FsrsPhoneTest.realQuizUsesAtomicSchedulerAndIsolatedRestore`, opt-in `fsrs_phone=true` :
  **1/1 réussi, 11,886 s**, dès la première passe. UI réelle du quiz : réponse masquée
  puis révélée, Correct puis Facile puis À revoir dans trois sessions, LEARNING avec
  échéance de dix minutes puis RELEARNING. Répétition d'une note déjà enregistrée sans
  nouvelle transition, recréation d'Activity sans événement ajouté, archive v2,
  restauration isolée avec comparaison de `SchedulingState` complet (phase, pas,
  stabilité, difficulté, dernier temps et échéance), réimport sans objet ajouté,
  réouverture Room avec trois événements persistants. Aucun réseau/fournisseur.
- Suite ordinaire complète : **97 tests déclarés, 86 actifs réussis, 11 opt-in ignorés,
  zéro échec**, durée **41,775 s**. Aucun ignoré n'est compté comme réussi.

| Classe active | Réussis |
|---|---:|
| CapturePersistenceTest | 1 |
| AudioPersistenceTest | 14 |
| SyncPersistenceTest | 18 |
| ReviewPersistenceTest | 24 |
| BackupPersistenceTest | 9 |
| ProposalPersistenceTest | 9 |
| FsrsPersistenceTest | 10 |
| ServerSettingsAccessibilityTest | 1 |

Les dix tests FSRS actifs couvrent reprise d'une reconstruction de 600 événements
après fermeture/réouverture, séquence canonique et horloge reculant, NEW après édition
sans réattribution d'ancienne note, double grade concurrent, rollback SQL, suppressions
physiques/tombstones et cascades, état incomplet non exposé comme prêt, sauvegardes
v1/v2, échéances historiques indépendantes de l'import et frontière due<=at.
Les migrations 6→7 et 1→7 ont repassé dans ReviewPersistenceTest, sans modification
non dérivée des données. Le test de capacité de 18 millions d'octets figure parmi
les neuf BackupPersistenceTest exécutés ; refus contrôlé sans mutation.

Les onze opt-in ignorés dans la passe ordinaire sont : BackupBenchmarkTest,
FsrsBenchmarkTest, BackupSafTest, FsrsPhoneTest, HumanVoiceE2eTest, PhoneSyncTest,
PhoneWhisperTest, ProposalPhoneTest, ReviewMigrationBaselineTest, ReviewPhoneTest et
ThemePreviewTest (une méthode chacun). FsrsPhoneTest est exécuté séparément ci-dessus ;
ReviewMigrationBaselineTest l'est avant et après les essais. Le benchmark FSRS réussi
le 21 novembre reste valide et **n'a pas été relancé**. Les huit autres bancs restent
non exécutés aujourd'hui ; leurs qualifications historiques ne sont pas réattribuées
à cette passe. Aucun Whisper réel ou appel IA n'a eu lieu.

### Préservation finale et retour normal

Avant les essais puis après : `ReviewMigrationBaselineTest` en `closure-after`,
Room7, même UUID privé et même référence du 21 novembre, **1/1 réussi à chaque fois**
(0,227 s puis 0,165 s). Aucune nouvelle baseline et aucune réinitialisation. Comparaison
sur appareil de toutes les lignes captures (H2 incluse, aucun texte copié), cartes,
provenance IA, événements, sessions, étapes, sync_config, sync_outbox, audio_drafts,
brouillons/demandes de propositions, et SHA-256 de tous les fichiers audio privés :
**identiques**. La projection dérivée nouvelle reste hors du hash des anciennes tables.
Empreintes des quatre copies vocales et des journaux/budgets historiques côté PC :
**identiques** à l'inventaire privé conservé. Les références et résultats privés restent
hors Git ; seuls méthodes et agrégats sont publiés.

Arrêt réel du processus puis ouverture normale observés : `Status: ok`, `LaunchState:
COLD`, activité MainActivity, lancement998 ms avant le dernier contrôle. Retour à
l'application normale après instrumentation ; aucune fixture personnelle supprimée,
aucune configuration/règle réseau modifiée, aucun benchmark supplémentaire.
Budgets inchangés : ERNIE cartes10/10, Whisper03B24/24,03C8/20, historiques Qwen intacts.

Aucun code de production ni banc modifié pour ces résultats. Mise à jour documentaire
uniquement ; CI du HEAD documentaire final et preuves de publication suivies sur
[PR #30](https://github.com/nikodindon/MemoPousse/pull/30), conservée en brouillon sans fusion.
Conclusion technique favorable à l'examen de fusion, pas une preuve de mémorisation.
Pas d'optimisation personnelle, notification ou sélection quotidienne en05A ; backfill
potentiellement long, JSON non chiffré, autres fournisseurs SAF et TalkBack complet
restent non qualifiés. Aucun05B/06 commencé.

## Sprint05B — révisions quotidiennes, 23 novembre2026

Base main05758e6, PR#30 fusionnée ; toutes les mentions précédentes d'attente05A
sont historiques. Téléphone0N14A16I24104423 `device`, déverrouillage vérifié séparément
avant installations/tests. `adb install -r` uniquement ; instrumentation directe,
aucun connectedDebugAndroidTest, pm clear, désinstallation ou réglage global.

### Parcours et contrôle UI synthétiques

`DailyPhoneTest.dailyQuizRecoveryAndRestorableHistory` opt-in : deux bases nommées
aléatoirement, source/cible synthétiques ; aucune restauration dans memopousse.db.
Historiques préparés par le vrai moteur local, sans modèle IA. Compteurs initiaux
2échues (dont1enretard),2NEW,1LEARNING et1RELEARNING. Priorité RELEARNING, réponse
masquée/révélation, grade Hard, échéance validée +15min, pause/reprise puis recréation
avec réponse déjà révélée. GradeGood, double grade sans événement/transition de plus,
résumé, découverte de2NEW, révision libre volontaire d'une carte future et abandon.
Détail avec provenance/historique/planification. Sauvegardev2 programmatique, restauration
isolée, reconstruction de tous les états mathématiques, provenance/événements identiques,
réimport zéro nouvel objet. Aucune outbox/config créée. Il ne s'agit pas d'une nouvelle
qualification du sélecteur SAF, dont le bilan04B reste conservé.

Erreur SQL de reconstruction injectée dans la base cible : état récupérable, réessai
et READY seulement après pending=0. Test défensif d'un statut localREADY avec pending>0 :
aucun zéro définitif ni départ quotidien. Clair/sombre et130% en fenêtre de test,
largeur280dp, contrôle Tab du focus, labels accessibles et cibles>=48dp. Inspection
visuelle des compteurs/détail/quiz/chargement/erreur ; valeurs alignées après correction
d'une mauvaise coupure à130%. [Captures exclusivement synthétiques](DAILY_REVIEW.md#captures-synthétiques-android15).
Aucun audit vocal TalkBack complet, rotation physique ou réglage système modifié ;
la recréation Activity est réellement exécutée par ActivityScenario.

Parcours avant optimisation :1/1,23,424s (une première version visuelle avait aussi
réussi en24,854s). La passe finale est consignée ci-dessous. Le benchmark05B opt-in
réussit1/1 en88,886s pour100/1000/10000 cartes ; les temps détaillés excluent la
préparation des fixtures et sont publiés dans DAILY_REVIEW. Backfill10000=42,825s,
contre75,022s avant regroupement des lectures. La première tentative échouée du banc
est conservée ; aucun échec transformé en résultat réussi. Benchmark05A non relancé.

### Suites et non-régression

Première passe complète :118 déclarés,105 actifs réussis,13 opt-in ignorés,0échec,
44,259s. Répartition active : Audio14,Backup9,Capture1,DailySelection19,Fsrs10,
Proposal9,Review24,Sync18,accessibilité paramètres1. Migrations6→7 et1→7, suppression,
rollback, curseurs/horloge, provenance IA, sauvegardesv1/v2 et rebasage couverts.
Room reste7 : aucun nouveau schéma/migration05B. Les quatre tests JVM05B portent le
total à99, zéro échec ;963 transitions indépendantes conservées. Lintdebug/release,
buildsdebug/release et APK instrumenté du code optimisé réussis. Backend261réussis,
19live ignorés ; Ruff check/format54fichiers conformes. Docker isolé réussi avec
fournisseurs OpenAI/STT **simulés**, aucun appel de modèle réel ni service personnel.

Les13 opt-in ignorés en suite ordinaire : BackupBenchmark,DailyBenchmark,FsrsBenchmark,
BackupSaf,DailyPhone,FsrsPhone,HumanVoiceE2e,PhoneSync,PhoneWhisper,ProposalPhone,
ReviewMigrationBaseline,ReviewPhone,ThemePreview (une méthode chacun). DailyPhone et
DailyBenchmark sont exécutés séparément ; la baseline aussi avant/après. Les dix autres
restent ignorés dans cette passe ; les succès historiques ne leur sont pas réattribués.
Les références mathématiques et schémas/archives n'ont pas changé.

### Passe finale après optimisation et intégrité

Parcours DailyPhone : **1/1 réussi,24,179s**. Suite complète : **118 déclarés,
105 actifs réussis,13 opt-in ignorés,0échec,44,393s**. Aucun test ignoré revendiqué
comme exécuté. Build optimisé :99JVM, Lintdebug/release, buildsdebug/release et
instrumenté réussis. APK debug installé SHA-256 `4c9f0360e1d42e3f01c972d9f24fdadbb286bd1237066d58a7db0971ee9a9012`.

Avant installation : contrôle avec la référence privée05A conservée,1/1réussi,
puis référence05B additionnelle incluant aussi review_schedules, sans remplacer
l'ancienne. Après tous les tests : **les deux références sont identiques**,1/1chacune.
Captures/H2, cartes/provenance, événements/sessions/étapes, sync/outbox/configuration,
brouillons/propositions et SHA-256 des fichiers audio privés inchangés. Comparaisons
sur appareil uniquement, aucun contenu personnel copié/publié.23entrées d'inventaire
historique PC contrôlées,0différence : quatre copies voix, budgets et journaux05A/03B/03C/
ERNIE préservés. Les bases synthétiques sont supprimées uniquement par leurs noms UUID ;
aucun nettoyage des données personnelles ou des voix autorisé/effectué.

Arrêt du processus et ouverture normale : Status ok, lancement COLD, MainActivity,
1780ms. Aucun état de test laissé comme destination de restauration. Aucun changement
réseau/Tailscale/service personnel ou global Android. ERNIEcartes10/10,Whisper03B24/24,
03C8/20 et Qwen inchangés ; aucun appel IA/STT. Les logs détaillés restent privés hors Git.

Qualification favorable à un examen technique de05B, PR en brouillon sans fusion.
Limites : backfill10000≈42,8s, mesures à une passe/debug, TalkBack vocal complet non
réalisé, pas de notification ni personnalisation FSRS ; JSON non chiffré et autres SAF
non requalifiés. Une échéance ou autoévaluation ne prouve pas un souvenir réel.
