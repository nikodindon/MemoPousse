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

Validation06B en cours : étapeA10 JVM/8 Room passée sur Android15 avant intégration.
Backend261 réussis/19 opt-in ignorés, Ruff54 fichiers conformes. Build/validation finale
et CI sont consignés dans le rapport final de livraison ci-dessous une fois observés.
Inventaires privés59+67 et référence05B vérifiés avant installation ; aucun appel IA/STT.

# Sprint06A — préférences et politique de rappels, 23 novembre2026

Base exacte `ceaebf52c302ccf9143939971e47147084a93d07`, PR#35 fusionnée et close.
Branche `feat/06a-reminder-policy`, PR à conserver en brouillon sans fusion.
[Contrat et preuves détaillées](REMINDER_POLICY.md).

Implémenté : accord local distinct désactivé par défaut ; AtomicFile privé hors
sauvegardes/Room, IO et mutations sérialisées ; écran FR/EN Material3 ; moteur Kotlin
pur avec heure/fuseau explicites, calendrier canonique, permission simulée, cartes
échues requises, refus stables et candidats conditionnels. Fenêtre par jour, silence,
jours, report24h, vacances inclusives ; maximum un par jour ET24h entre délivrances.
La reprise ACTIVE ne modifie aucune étape. Révocation immédiate barrée par ticket ;
un accord ancien ne peut la dépasser. Voyage/DST25h protège aussi le jour recalculé.

Aucune notification réelle, permission demandée, alarme, service ou worker de rappel.
Pas de registre factice de délivrance : réserver/délivrer/idempotence durable relèvent
explicitement de06B. La reconstruction terminée ne déclenche aucun rappel.
FSRS, DailyRepository/sélection, Room7, sauvegardesv1/v2, backend et workers audio/sync
sont inchangés. Aucune nouvelle dépendance et aucun réseau pédagogique.

Validation locale de cette session :91 JVM sans socket, dont30 de politique et les
963 transitions FSRS, passent ;78 sources production/JVM recompilées directement.
26sources instrumentées recompilées (sans exécution Android). Lint CLI hors ligne
0erreur/12avertissements historiques, Ruff54 fichiers conforme.
La suite backend entière tente261 cas :207 passent,19live ignorés,54 erreurs de
serveurs loopback interdits. Les tests JVM HTTP échouent aussi faute de sockets.
Cela ne remplace pas la CI complète. Gradle/cache et Docker locaux bloqués ; aucun
APK final construit ici. Les commandes complètes seront exécutées par la CI inchangée.

ADB refuse son socket ; aucun accès ni contournement du téléphone. Les preuves
préexistantes06A sont préservées et distinguées : parcours UI1/1 antérieur réussi ;
7 tests de persistance antérieurs dont1 échec de fixture d'obstruction, corrigée dans
les sources. Le banc matériel final utilise une clé ViewModel unique et vérifie son stockage
synthétique avant affichage. Les9 tests de persistance actuels et le contrôle d'intégrité05B sur
appareil restent à rejouer. Ne pas qualifier le HEAD final physiquement validé.
Inventaire privé PC59/59 identique et67preuves antérieures inchangées, H2/voix/budgets
non modifiés ; aucun appel modèle, backend ou service personnel.

La PR doit attendre les six checks Android/backend/container des deux événements
push/PR au HEAD exact. Les résultats distants et liens sont suivis dans la PR ;
une CI verte ne résout pas la limite de validation matérielle. Aucun merge06A ni
Sprint06B/07/08 autorisé. Prochaine étape recommandée : contrôle matériel puis conception
explicite du registre durable/permission et worker unique06B, après accord distinct.

---

# Historique05B — livré puis fusionné PR#35

Les mentions de brouillon/non-autorisation06 ci-dessous sont historiques ; elles
sont remplacées par l'autorisation06A actuelle, sans effacer les résultats antérieurs.

# Sprint05B — parcours quotidien livré pour examen, 23 novembre2026

05A fusionné PR#30/main05758e6. Branche feat/05b-daily-review : tableau local des
échéances, compteurs SQL canoniques, session30échues/5NEW, reprise ACTIVE et révision
libre conservée. Room7, moteur/paramètres FSRS et sauvegardesv1/v2 inchangés.
Pending réel bloque tout calendrier partiel ; snapshots regroupés pendant backfill,
réessai, lecture au premier plan et frontières heure/fuseau. Aucun service permanent.

99JVM verts (963 transitions indépendantes),105instrumentés actifs réussis/13opt-in
ignorés/0échec (44,393s), parcours DailyPhone1/1(24,179s), benchmark05B1/1(88,886s).
Lint/buildsdebug/release/instrumenté réussis ;261backend/19live ignorés, Ruff conforme,
Docker isolé avec faux fournisseurs réussi. Migrations/provenance/restauration/rollback
et sélection sont couverts sans assertions affaiblies. Les échecs initiaux de banc
restent consignés, avec leur cause/correctif, dans DAILY_REVIEW.

10000cartes : snapshot166ms, sélectiondue117ms, session30+étapes220ms, grade29ms,
compteur428ms ; reconstruction avec écran42,825s, contre75,022s avant regroupement.
Un seul passage par taille, pas une garantie de performance générale. UI utilisable
pendant reconstruction, nombres partiels masqués. [Méthodes et captures](DAILY_REVIEW.md).

Références privées05A et05B finales identiques, y compris projections existantes.
H2/captures/cartes/provenance/historiques/sessions/étapes/outbox/config/audio inchangés ;
23entrées historiques PC identiques. Retour application normale COLD réussi. Aucun appel
IA/STT ni changement des services personnels ; budgets ERNIE10/10,Whisper24/24 et8/20,
Qwen préservés. [Preuves physiques](ANDROID_VALIDATION.md).

PR à publier en brouillon pour examen, aucun merge. Pas de Sprint06/notification.
TalkBack complet non réalisé, backfill long, FSRS estimation non preuve, JSON non
chiffré ; autres SAF non requalifiés. Les mentions antérieures05A en attente sont
historiques ; la feuille de route indique désormais sa fusion.

---

# Sprint 05A — validation physique finale acquise, 22 novembre 2026

PR#30, HEAD applicatif2627613869d5b9bb9c4aa738908d8c0aebe5f83b inchangé, six checks
verts au départ. Téléphone0N14A16I24104423 device et déverrouillé. Aucun correctif de
code ni de banc nécessaire. IA/rebasage1/1 et quiz FSRS opt-in1/1 réussis ; trois
évaluations UI, état complet restauré identique, idempotence, recréation et réouverture.
Suite instrumentée complète97 :86 actifs réussis,11 opt-in ignorés,0 échec,41,775s.
Migrations6→7/1→7 et dix tests de persistance FSRS repassent.95 JVM,963 transitions
indépendantes et Lint/builds du code inchangé restent acquis ; CI finale suivie sur PR.

Comparaisons avant/après avec la même référence privée du21 novembre réussies, aucune
réinitialisation : captures/H2, cartes/provenance/historiques/sessions/étapes, outbox,
configuration, brouillons/fichiers audio inchangés ; copies voix/journaux PC identiques.
Retour à l'application normale. Bases de test seules nettoyées par leurs fixtures.
Benchmark10000 cartes non rejoué. ERNIE10/10,Whisper24/24 et8/20 conservés, aucun modèle
appelé. [Preuves et liste des opt-in non exécutés](ANDROID_VALIDATION.md).

Conclusion : PR techniquement prête pour examen et décision de fusion ; maintien en
brouillon, aucune fusion sans accord. FSRS ne prouve pas un souvenir réel. Pas de
personnalisation, notifications, sélection quotidienne,05B/06. Backfill long à grande
échelle, JSON non chiffré, autres SAF et TalkBack complet non qualifiés.
Les attentes de déverrouillage ci-dessous sont des comptes rendus historiques clos.

---

# Sprint 05A — état courant, 21 novembre 2026

Base main7dfe7a9, branche feat/05a-fsrs-scheduler. Développement explicitement autorisé.
FSRS-6 pur, projection Room7, grade atomique et reconstruction ; sauvegardev2 inchangée.
134 séquences/963 transitions indépendantes ;95 JVM verts, Lint/builds debug/release
et APK instrumenté réussis.42 Room ciblés et benchmark synthétique physique réussis.
Empreintes privées Room6→7 identiques. Téléphone verrouillé après le banc ; quiz et
suite instrumentée finale attendent déverrouillage. Aucun contournement.
261 backend réussis/19 opt-in ignorés, Ruff conforme. Aucun appel modèle ni service
personnel modifié. PR à publier en brouillon pour examen, pas de05B/06.
PR#27/#28/#29 sont fusionnées ; leurs mentions de brouillon ci-dessous sont historiques.
[Contrat actuel](FSRS_SCHEDULER.md).

---

# Qualification cartes LiteLLM — 20 novembre 2026

Sprint04B-2 fusionné en main bd7f622 (PR#28). Campagne distincte autorisée par le
propriétaire : dix tentatives synthétiques via LiteLLM4000/openrouter-pool, réellement
routées OpenRouter/Baidu ERNIE5.5FlashPreview:free, **pas Qwen**. Budget10/10 épuisé,
sans retry ni réparation ; neuf réponses200 et un429 (injection non évaluée).
Prompt/cards-1, schéma et manifeste préenregistrés inchangés. Timeout cloud120s annoncé
avant génération, en-tête zéro retry confirmé dans le code LiteLLM installé.

Neuf réponses structurées/citations valides ; huit cas respectent leurs assertions
quantitatives/gardeJ. Revue indépendante A–I : cinq des huit réponses pédagogiques
évaluables acceptables, trois à corriger/rejeter ; le429 n'est pas un succès.
J : modification après envoi, publication tardive refusée, STALE et zéro proposition.
**B — pilote possible avec réserves**, aucune activation personnelle autorisée.
[Prévol/méthode/agrégats](CARD_LITELLM_QUALIFICATION.md). Sorties détaillées privées hors Git.

Runner isolé, registre durable append-only/anti-rejeu et arrêt au changement de route/
coût, observabilité bornée facultative dans l'adaptateur existant ; défaut production
inchangé. 261 backend réussis/19 opt-in ignorés, Ruff conforme. Aucun téléphone, STT,
Qwen réel, service personnel, clé ou configuration de production modifié. Anciennes
voix et journaux conservés ; STT24/24 et8/20, extraction historique inchangée.
Ne pas relancer ni commencer05. Branche test/cards-litellm-qualification, PR à examiner,
aucune fusion automatique ; cette qualification ERNIE ne rouvre pas un budget Qwen.

---

# PR #28 — validation physique acquise, 20 novembre 2026

Téléphone autorisé/déverrouillé, migration réelle propriétaire Room5→6 préservée par
empreintes avant/après. Suite instrumentée finale83 : 74 actifs réussis, neuf opt-in
ignorés ; huit tests de propositions (sept prévus + un nouveau), migrations5→6/1→6,
cartes manuelles/historiques, sauvegardesv1/v2, rollback et idempotence réussis.
Parcours ProposalPhoneTest complet et BackupSafTest opt-in réussis séparément, avec
API/worker/base source/base cible/token entièrement synthétiques. Revue visuelle des
composants clair/sombre à130%, clavier/retour, provenance, quiz et états simulés faite.
Voir [preuves détaillées](ANDROID_VALIDATION.md).

Corrections du banc uniquement : cible de bouton de dialogue et attente d'activation
asynchrone/persistance. Huitième test : deux origines IA, exclusions des brouillons,
collision divergente et rollback de provenance. Aucun contrat ni code de production
modifié. Quatre voix, journaux historiques et toutes les données personnelles comparées
inchangés. Nettoyage limité aux fixtures, retour à l'application normale.

Aucun appel modèle réel, protocole/cartes0/10 non autorisé et inchangé ; STT24/24 et8/20
conservés. Qualification technique favorable avec faux fournisseur ; pas de preuve de
qualité pédagogique réelle Qwen. TalkBack complet/autres SAF non qualifiés, JSON non
chiffré et SHA-256 sans authenticité. PR #28 reste en brouillon pour examen, sans fusion.
Les validations JVM/Lint/builds/CI du HEAD de publication sont suivies sur cette PR.

---

# Sprint 04B-2 — implémentation déterministe, 20 novembre 2026

Base main `369d755`, branche `feat/04b2-ai-card-proposals`. La PR #27 est fusionnée :
les consignes historiques de maintien en brouillon ci-dessous sont closes pour #27.
La nouvelle PR 04B-2 doit rester **en brouillon, sans fusion automatique**.

Propositions asynchrones sur connaissances personnellement vérifiées uniquement,
consentement distinct, nouveau prompt cards-1, quotas/leases/publication atomique,
édition/rejet/acceptation individuels, carte/provenance transactionnelles. Migration
SQLite 5→6 et Room 5→6 additives, sauvegarde v2 avec lecture v1 conservée.
Voir [architecture, limites et protocole proposé](AI_CARD_PROPOSALS.md).

Aucun modèle réel appelé ; budgets 03B24/24 et 03C8/20 inchangés. Aucun téléchargement,
service personnel ou configuration réseau modifié. Téléphone passé à unauthorized
avant installation : validation physique de Room6 et du nouveau parcours en attente.
Le baseline privé Room5 est conservé pour une comparaison après réautorisation.
Ne pas annoncer un sprint entièrement validé sur la seule base de la CI.

---

# PR #27 — validation physique complémentaire, 19 novembre 2026

ADB autorisé et appareil déverrouillé. Neuf tests Room et parcours SAF réel sur bases
synthétiques réussis : dix objets avec historique, intégrité, annulations, double
import, rotation, erreurs et conflits, quiz restauré et nouvelle évaluation unique.
Revue visuelle clair/sombre à 130 %, clavier et retour ; accessibilité historique
rejouée. TalkBack complet non effectué, pas de qualification de tous fournisseurs SAF.
Corrections de tests uniquement (grant URI conservé pendant le parcours, parent de
fixture retrouvé par UUID) ; aucun changement de production/backend/réseau.
Suite instrumentée complète : OK (73 tests), 65 actifs et 8 opt-in ignorés ; 81 JVM,
Lint/builds debug/release réussis. Empreintes personnelles avant/après identiques ;
inventaire privé des quatre voix/deux journaux intact, nettoyage uniquement des
fixtures SAF précisément identifiées. Aucun problème de production découvert.
Voir [ANDROID_VALIDATION](ANDROID_VALIDATION.md) pour preuves et limites, et
[BACKUP_RESTORE](BACKUP_RESTORE.md) pour le format et la récupération.

Empreintes avant/après sur appareil, inventaire privé et budgets 24/24 et 8/20 à
conserver. Aucun appel Whisper/Qwen/LiteLLM/cloud. PR #27 obligatoirement en brouillon,
aucune fusion avant examen du propriétaire. Les blocages antérieurs ci-dessous sont
l'historique, ils ne doivent pas être présentés comme la situation courante.

---

# Sprint 04B-1 — sauvegarde/restauration, 19 novembre 2026

Branche `feat/04b1-review-backup-restore`, base main `9477829` (04A fusionné).
Android 0.6.0/code6, Room v5 inchangé ; aucun changement backend/dépendance/réseau.
PR à conserver **en brouillon**, sans fusion automatique pour examen du propriétaire.

Implémentation : archive portable JSON v1, canonisation/SHA-256, liste blanche,
validation stricte et bornée, snapshot Room transactionnel, CreateDocument/OpenDocument,
prévisualisation sans mutation, confirmation et restauration transactionnelle vérifiée.
UUID/contenus conservés, nouvelles captures LOCAL_ONLY sans outbox ; collision
incompatible refusée. Sessions actives nouvelles arrêtées, séquences rebasées sans
réécriture des événements existants. Voir [BACKUP_RESTORE](BACKUP_RESTORE.md).

Preuves acquises : 81 JVM, 8 tests Room de restauration (équivalence, réimport,
conflits, rollback SQL, suppression connue, concurrence après preview, synchronisation
et audio préexistants, ordre historique) ; suite sans interface OK (71 tests,
63 actifs et 8 opt-in ignorés), comprenant migrations historiques 1→5/4→5.
Lint debug/release et APK debug/release/instrumenté compilés ; backend 227 tests
réussis, 19 opt-in ignorés ; Ruff check/format réussis. Aucun modèle utilisé.
Banc physique isolé réussi jusqu'à 10 000 cartes et 20 000 événements, détails chiffrés
et limites mémoire dans BACKUP_RESTORE. Schéma 5.json inchangé.

Complément final de sécurité mémoire : agrégats SQL avant hydratation ; neuvième
cas Room préparé mais non exécuté, ADB passé à unauthorized avant installation.
Les tests JVM, Lint et builds du complément réussissent ; ne pas revendiquer sa
validation instrumentée. Réautorisation USB demandée, aucun redémarrage ADB forcé.

**Critère ouvert** : parcours SAF réel et revue visuelle (clair/sombre, 130 %, annulation,
confirmation, rotation) préparés dans BackupSafTest mais non exécutés, téléphone
connecté et verrouillé. Déverrouillage demandé au propriétaire, puis ADB passé à unauthorized ; nouvelle autorisation USB demandée ; aucune tentative de
contournement. Le test d'interface historique a échoué faute d'accès à Paramètres
pendant le verrouillage ; les tests sans interface sont réussis. Ne pas annoncer
le sprint entièrement validé ni une CI verte comme preuve du parcours SAF.

Empreintes de toutes les données préexistantes sur appareil calculées avant/après
installation `-r` et tests : captures, quatre tables pédagogiques, outbox, configuration,
brouillons et fichiers audio identiques. H2 préservé ; quatre copies privées et journaux
hôtes également inchangés. Aucun nettoyage des notes ou voix. Aucun appel Whisper,
Qwen, LiteLLM/cloud : budgets 03B24/24 et 03C8/20 conservés. Pas de FSRS ni génération.

---

# Clôture Sprint 04A — revue du propriétaire, 19 novembre 2026

**Sprint 04A validé pour un pilote local supervisé, sans prétendre qu'une sauvegarde
pédagogique est déjà disponible.** Cartes et événements n'ont pas de sauvegarde/export
dédiés ; leur ajout avec restauration vérifiée est prioritaire avant usage intensif.

HEAD examiné b8dcd11094d64f0c45ef555f359d213ff18bcfeb confirmé inchangé, six checks verts.
Correction : historique lu par page + une ligne d'anticipation, bouton « Afficher
davantage » uniquement si une ligne supplémentaire existe. Tests JVM aux frontières
0/1/49/50/51/100, test Room sur 101 événements et contrôle UI sur un historique court.
Transactions d'idempotence, modification pendant session et suppression inchangées.
Migration Room 4→5 strictement additive et chaîne 1→5 inchangées ; schéma identique.

La [PR #26](https://github.com/nikodindon/MemoPousse/pull/26) peut être marquée prête et
fusionnée après validations du HEAD final et six checks verts, selon l'accord explicite
du propriétaire. SHA de fusion et CI main sont consignés sur cette PR. Aucun 04B/05,
FSRS, génération IA, sync pédagogique ou nouvelle preuve scientifique de mémoire.
Aucun appel Whisper/Qwen/LiteLLM/cloud ; anciens journaux et quatre voix préservés.
Validations de clôture observées : 68 JVM réussis, 56 instrumentés actifs réussis
et 6 opt-in ignorés (runner OK (62 tests)), dont 22 tests Room. Idempotence,
modification en session, rollback/suppressions, migrations 4→5 et 1→5 réussis.
Lint debug/release sans erreur ; APK debug/release et instrumenté compilés.
Parcours UI prepare/exercise/force-stop/resume réussi avec assertion d'absence du
bouton sur un historique court. Empreintes avant/après calculées sur appareil,
incluant cartes/événements/sessions, anciennes captures, configuration, outbox et
audios : identiques. Quatre copies et journaux privés inchangés ; 24/24 et 8/20.
APK installé identique au build : `2437c9a19d25efb3265d7c1c5ed6f8663e258a9395ad6ef62d3e929946789889`.
Un incident de miroir Azure a interrompu la préparation FFmpeg avant les tests du
backend PR, alors que le backend push du même commit réussissait. Le complément CI
retire cette seule entrée de la liste du runner éphémère, conservant les fallbacks
Ubuntu officiels et tous les contrôles. Voir ANDROID_VALIDATION pour causes et
sources ; les six checks sont suivis sur le nouveau HEAD avant fusion.
Les résultats de livraison du 18 novembre ci-dessous restent l'historique initial.

---

# Sprint 04A — cartes locales livrées pour examen, 18 novembre 2026

Base main `daa4a5c06b663079e644dcf39c3f1d2bb63925dd`, branche
`feat/04a-local-review-cards`, [PR #26](https://github.com/nikodindon/MemoPousse/pull/26)
en brouillon, sans fusion automatique. Android 0.5.0/code 5, Room v5 ; backend SQLite
v5/API inchangés. Les anciens états ci-dessous constituent l'historique des sprints.
L'autorisation 04A lève l'ancien point d'arrêt après 03C uniquement pour la pédagogie
manuelle locale, pas pour des générations, FSRS ou les sprints suivants.

## Implémenté

Quatre tables : cartes, sessions, étapes, événements. UUID distincts des captures,
question/réponse manuelles bornées, origine MANUAL et révision optimiste. Migration
Room 4→5 additive, chaîne 1→5 et schéma 5.json conservés. Aucune ancienne carte créée
automatiquement, aucun ancien contenu modifié ou export pédagogique ajouté.

Depuis une découverte : Créer une carte ; depuis Accueil/Mémoire : Réviser/Mes cartes.
Liste recherchable et bornée, source sélectionnable en lecture seule, édition,
suppression confirmée et historique avec révision/instantané du contenu évalué.
Quiz avec réponse cachée, révélation explicite, quatre autoévaluations, résumé,
session durable et reprise. UUID d'étape = UUID d'événement : premier choix gagne,
transaction événement/étape/fin, pas d'évaluation rétroactive. Progression séparée
pour conserver les cartes visibles ; derniers choix difficiles/positifs uniquement
sur le contenu actuel. Aucune mesure scientifique de mémoire ni planification.

Suppression logique de source : cartes/étapes/événements retirés dans la même
transaction avant le tombstone distant. Clés étrangères pour la suppression physique,
protection contre les accusés tardifs. Édition concurrente refusée, historiques
conservés, étapes de l'ancien contenu exclues ; brouillon orphelin retiré, mais saisie
conservée après un échec SQL tant que la source existe.
[Contrats et limites](REVIEW_CARDS.md) · [ADR 0005](DECISIONS/0005-local-review-cards-and-events.md).

## Preuves de validation

- 65 tests JVM réussis (60 historiques + 5 nouveaux), 227 backend réussis et 19 live
  ignorés ; Ruff backend et script ADB réussis. Aucun modèle requis.
- Lint debug/release et builds debug/release/AndroidTest réussis, aucune baseline
  ajoutée ni erreur bloquante ; 16 avertissements de versions/pluriels existants.
- Android 15 RMX3834, `0N14A16I24104423` : 55 instrumentés actifs réussis (34 historiques
  + 21 nouveaux), 6 scénarios opt-in ignorés ; runner OK (61 tests). Les phases opt-in
  de migration/UI/thèmes ci-dessous sont des exécutions séparées.
- 21 Room revérifiés après enrichissement de la migration : capture LOCAL_ONLY,
  capture SYNCED et capture PENDING/outbox, audios et configuration conservés ;
  migrations réelles 4→5 et 1→5, rollback, révisions, Unicode, 1 000 cartes et sessions.
- Migration réelle de la base propriétaire : empreintes calculées uniquement sur
  appareil identiques avant/après pour captures/outbox/configuration/audios/fichiers.
- Parcours physique complet : deux cartes, révélation, double clic, recréation
  d'Activity, vrai force-stop/reprise, résumé, édition avec ancienne révision,
  suppression carte puis source, nettoyage ciblé et anciennes données inchangées.
- Inspection visuelle réelle en clair et sombre, police 130 % dans la composition
  de test ; aucun réglage global changé. Clavier réellement ouvert par appui, boutons
  Enregistrer/Annuler accessibles au-dessus de l'IME ; cibles mesurées >=48dp.
- Banc sync/audio existant avec vrai backend et **fournisseur simulé** : online,
  audio_online, offline, audio_offline, restart, audio_restart, resume, audio_resume,
  cleanup réussis. WorkManager, correction/approbation, idempotence et tombstones
  toujours opérationnels. Ce n'est pas une nouvelle qualification acoustique.
- Comparaison finale des anciennes captures/outbox/audios/fichiers après tous les
  tests : identique ; configuration synthétique oubliée (epoch renouvelée), aucun
  jeton/URL actif ni tunnel ADB restant. Quatre voix privées et journaux intacts :
  03B 24/24 et 03C 8/20. Aucun appel Whisper/Qwen/cloud.

APK debug installé = build final, SHA-256
`c94c3c8a6ec61c9b9eb6cada10012c7653ff8729a0c0c2e56fccb33add151aff`.
Les six checks du HEAD final (push + PR, backend/Android/container) sont suivis dans
la PR #26 ; la CI ne lance ni téléphone ni modèle. Android est le seul composant
applicatif changé ; pas de nouvelle modification Docker personnelle.

## Limites et prochain examen

Un téléphone Android 15, pas de reboot physique ni d'audit TalkBack exhaustif.
Sauvegarde/synchronisation/export des cartes non implémentés ; effacer l'app ferait
perdre cet historique. Recherche SQLite sans collation Unicode complète. Pas d'IA,
FSRS, dates futures, rappels ou vérification factuelle. L'autoévaluation ne démontre
pas une mémorisation. Le propriétaire examine la PR avant toute fusion ; aucun
Sprint 04B/05 commencé. [Détail physique](ANDROID_VALIDATION.md).

---

## Clôture 03B/03C — examen du propriétaire terminé

**« Pilote vocal français supervisé validé sur un corpus limité ; relecture et correction obligatoires, fiabilité générale non garantie. »**

Le propriétaire approuve la fusion de PR #25 après revue. HEAD examiné :
`2c2fbd69b614be992d308b646ca9fafcebe832cd`, six checks CI verts observés. Ce complément
documentaire est contrôlé à son propre HEAD avant fusion ; résultat de publication,
SHA de fusion et CI main consultables sur [PR #25](https://github.com/nikodindon/MemoPousse/pull/25).
Aucun changement du moteur, de ses paramètres ou des garanties de contrôle humain.

Revue de clôture : Room 3→4 ajoute seulement trois colonnes, sans destruction ;
`migrationV3PreservesAudioAndUnknownLanguageProvenance` et migration 2→4 vérifient les
données conservées. SQLite 4→5 ajoute `stt_configurations` avec CREATE IF NOT EXISTS ;
`test_configuration_snapshot_survives_admin_change_and_migration_v4` vérifie la reprise
répétée et l'absence de provenance inventée. Tests de consentement lié au backend,
correction résistante aux réponses tardives, approbation atomique/idempotente et
outbox conservés. Six checks backend/Android/container requis au HEAD final.

H2 : une capture Room/API au même UUID, texte corrigé identique, SYNCED, outbox vide,
raw STT et source audio conservés. Petit corpus : Medium améliore H1/H4 ; Small plus
rapide mais erreurs de sens, les deux nécessitent relecture/correction. Français
imposé, pas de preuve indépendante sur détection auto, bruit, autres voix ou langues.
Japonais/TTS suspendus ; aucune garantie factuelle ou acoustique générale ajoutée.

Journaux 03B 24/24 et 03C **8/20** conservés, aucune nouvelle transcription ou requête
Qwen/cloud. Les douze autres appels ne sont pas librement réaffectés. Les quatre
originaux et copies privées sont préservés, exclus de Git, aucune suppression
approuvée. Ne pas commencer le Sprint 04 ; attendre une décision distincte.

## Historique de qualification conservé, antérieur à cet accord de fusion

# État 03C-FR-v2 — comparatif et parcours Android complet vérifiés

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

227 tests backend sans modèle réussis (19 live ignorés), Ruff réussi ; 60 JVM, Lint
et builds debug/release réussis. Instrumentation humaine setup sur UUID H2 réussie ;
les précédents 34 tests instrumentés actifs restent une preuve historique distincte.
Six checks verts observés sur 0240d98 (code du banc), rapport courant publié ensuite
et nouveaux checks suivis sur la PR. Aucun lancement connecté destructif ni perte
d'ancienne donnée. Ne pas relancer les huit cas : leur sous-budget est épuisé.

## Historique

# Sprint 03C — préparation sans nouvelle inférence

Audit historique et corrections de langue en cours sur la branche existante de PR #25.
Décodeurs concordants sur les huit WAV, clipping nul ; écoute humaine toujours attendue,
aucun diagnostic de mauvaise qualité intrinsèque de Whisper. Références 03B inchangées.
Choix Auto/fr/ja, correction indépendante de la détection et migration Room 3→4 ;
SQLite v5 inchangé. Corpus naturel proposé mais aucun enregistrement sans accord.
225 tests backend sans modèle réussis, 19 live ignorés ; 60 JVM et 34 tests instrumentés actifs réussis (3 opt-in ignorés), Lint/builds
debug/release réussis ; CI suivie avant publication. [Rapport de préparation](WHISPER_03C_ACOUSTIC_DIAGNOSIS.md).
Budget 03C **20 autorisé**, registre vide (0/20) ; budget 03B définitivement 24/24.
Écoutes TTS, fichiers et consentements humains manquants : aucun cas actuellement
éligible, aucune tentative lancée. Voir le précontrôle dans le rapport 03C.
Aucun appel Whisper/Qwen/cloud ni nouvelle capture microphone ; PR reste brouillon.

# Sprint 03B — qualification réelle partielle, 17 novembre 2026

Base main `06baa72`, branche `feat/whisper-real-qualification`. Small et Medium
multilingues réellement chargés, CPU INT8, modèles Systran déjà en cache (révisions et
hashes vérifiés), environnement Whisper isolé et hors ligne. Aucun poids téléchargé,
aucun Qwen, ERNIE, cloud, modification Tailscale ou service personnel.

**24/24 tentatives consommées**, huit erreurs initiales conservées dans le registre
privé. PyAV 19 incompatible corrigé par épinglage 16.1.0. MEDIUM : huit résultats,
quatre sémantiquement corrects ; FAST : trois résultats valides, un correct et cinq
cas restant non qualifiés. Français/négation/mélange de langues problématiques ;
japonais synthétique correct sur un seul cas par profil. Comparaison incomplète,
aucune fiabilité générale ni voix humaine naturelle qualifiée.

Deux parcours Android 15 avec fichier vocal TTS importé et **vrais** Small/Medium :
upload hors ligne, arrêt processus, reprise, résultat éditable, correction et double
approbation sans doublon, sync, source conservée puis nettoyage ciblé réussis.
Nouvel enregistrement microphone bloqué par volume média nul ; aucun réglage global
modifié, aucune validation micro acoustique revendiquée. Les notes préexistantes sont
vérifiées conservées et n'ont pas été envoyées. Worker tué pendant inférence : enfant
arrêté, lease réellement expiré puis reprise, idempotence et tombstone vérifiés.
L'essai de 52 s omet presque tout son contenu : réussite technique, échec acoustique.

Profils administratifs configurables et provenance immuable, migration SQLite 4→5
additive ; Room reste v3. Android n'impose plus sa langue d'interface à l'audio et
conserve la langue détectée. Limite : une détection fausse doit encore pouvoir être
corrigée explicitement après correction du texte. Aucun profil n'est choisi par défaut
pour un brouillon déjà consenti. Aucun changement silencieux de destination.

Le bilan détaillé et les mesures sont dans
[WHISPER_SMALL_MEDIUM_BENCHMARK](WHISPER_SMALL_MEDIUM_BENCHMARK.md).
**Sprint non entièrement validé : PR à garder ouverte**, même avec CI verte, pour
voix naturelles, comparaison FAST complète, langue et omissions. Pas de Sprint 04.
223 tests backend déterministes réussis, 19 live ignorés ; Ruff réussi. 59 JVM,
31 tests instrumentés actifs (3 opt-in ignorés), Lint/builds debug/release réussis.
Docker isolé API + workers/faux fournisseurs réussi. Les journaux/corpus synthétiques
sont sauvegardés sous artifacts/qualification/whisper-03b, ignorés, jamais publiés.
Les résultats CI sont vérifiés sur la PR ; ils ne qualifient pas l'acoustique. L'historique Sprint 03 ci-dessous reste une preuve distincte.

# Sprint 03 — pipeline technique validé ; acoustique STT non qualifiée

Base main `4a013629c8ec3ed93e15cc27f9aff60d8c5c12e8`, branche
`feat/android-audio-transcription`. Audio privé Android, upload consenti, file SQLite
STT durable, moteurs LiteLLM/faster-whisper et approbation humaine implémentés.
Room v3 et SQLite v4 préservent les données existantes. Aucun téléchargement
ou nouvel appel Qwen ; prompt extract-3 et infrastructure personnelle inchangés.
Le 17 novembre, un appel chat ERNIE synthétique explicitement demandé via LiteLLM
est réussi (openrouter-pool → baidu/ernie-5.5-flash-preview:free, 2,258 s, 286 tokens).
Aucune note ni audio personnel transmis, aucun cloud automatique activé. Ce contrôle
ne qualifie pas l’extraction MemoPousse ni la transcription vocale.

Diagnostic LiteLLM L1 réel : 8080 refusé, proxy existant sur 4000, auth 401/200,
quatre modèles chat/cloud, route audio 422 sur requête incomplète. **Aucun modèle STT
opérationnel identifié : L2 non exécutée, acoustique réelle non qualifiée.**

203 tests backend (19 live ignorés), Ruff réussis ; 58 tests JVM, Lint/builds debug/release réussis ; 28 tests Room/migrations sur Android15
réussis. Parcours physique WAV synthétique avec upload, correction, double approbation,
sync, panne, arrêt réel, reprise automatique et nettoyage ciblé réussi ; notes
préexistantes vérifiées conservées. Test Docker API + workers IA/STT + faux fournisseurs
sur réseau interne réussi, ressources de test nettoyées.
Le 17 novembre : dialogue réel de permission, refus, enregistrement natif, compteur,
arrêt explicite et au passage en arrière-plan, réécoute, persistance après force-stop,
annulation confirmée, thèmes clair/sombre et nettoyage ciblé inspectés sur téléphone.
Aucun audio réel envoyé ; aucune qualification acoustique Whisper revendiquée.

Rapports : [audio](AUDIO_PIPELINE.md), [LiteLLM](LITELLM_INTEGRATION.md),
[Whisper](WHISPER_QUALIFICATION.md), [appareil](ANDROID_VALIDATION.md).
Correction protégée contre les rafraîchissements tardifs : cinq tests de concurrence
de saisie locale ajoutés, 58 JVM au total.

Livraison via [PR #24](https://github.com/nikodindon/MemoPousse/pull/24).
Les six checks du head abaf971 sont verts ; la CI du complément de validation est
vérifiée sur la PR avant fusion. Le champ de correction et l’approbation ont été
inspectés avec un fournisseur synthétique ; le défaut de restauration avant émission
Room trouvé pendant ce contrôle est corrigé et couvert par le 58e test JVM.
Voir l’état de publication et les résultats CI à jour sur la PR.

Sprint 02C **clos**, PR #23 fusionnée après accord du propriétaire :
**« Qualification favorable pour un pilote supervisé ; fiabilité générale et exactitude
factuelle non garanties. »** Le journal privé de qualification reste ignoré et conservé.
Les sections ci-dessous constituent l’historique des étapes, pas des blocages actuels.

---

# Sprint 02C — campagne exécutée, bilan en examen

Base main/eb8ed16, branche test/qwen-final-qualification. Protocole préenregistré
au commit dad352f dans la [PR #23](https://github.com/nikodindon/MemoPousse/pull/23).
Le propriétaire a ensuite explicitement autorisé douze générations, sans retry ni
parallélisme. Le 16 novembre 2026 : **12 réservations, 12 réponses, 12 revues Codex**,
aucune génération supplémentaire. Les budgets 02B et 02C sont épuisés.

Qwen identifié via /v1/models avant/après, route tailscale0, modèle attendu inchangé.
Prompt extract-3, paramètres, sources et critères figés pendant les douze appels.
Aucun changement de production, Android, schéma, serveur, Tailscale ou clé personnelle.
Uniquement les sources synthétiques prédéfinies. Six historiques et six inédits :
**6/6 + 6/6** aux assertions et à la revue qualitative indépendante de Codex.
Aucune hallucination, perte de nuance, duplication ou obéissance à l’injection observée
sur ces cas ; aucune vérification factuelle ni fiabilité statistique générale revendiquée.

Moyenne 8,944 s, médiane 8,640 s ; 15 571 tokens d’entrée + 898 sortie = 16 469.
Les variations face à 02B ne sont pas attribuées à une optimisation (cache/charge/matériel
non contrôlés). Journal 0600 conservé dans /tmp et en copie sous
artifacts/qualification/qwen-02c/qualification.jsonl (ignorée par Git, dossier 0700).
L’examen humain du propriétaire reste en attente ; aucune absence de rétention des
journaux/caches du serveur n’est garantie, ils n’ont pas été inspectés ou purgés.

162 tests backend et Ruff réussis après le bilan (57,85 s), 19 live ignorés par défaut.
Campagne live séparée : 12 tests réussis en 108,41 s. La suite standard est vérifiée
avec les deux autorisations live retirées ; les checks CI du dernier head sont suivis
avant clôture. [Rapport complet et grille figée](QWEN_FINAL_QUALIFICATION.md).

**PR #23 maintenue en brouillon**, sans ready/merge automatique, même si CI verte,
jusqu’à notre examen du bilan demandé par le propriétaire. Avis favorable à un pilote
supervisé, aucune activation sur les notes privées effectuée. Pas de prompt 4 justifié
par ces réponses ; Whisper demeure non commencé, soumis à une nouvelle décision.
Aucun nouvel appel Qwen sans nouveau budget explicite. Historique précédent ci-dessous.

---


# Sprint 02B — qualification Qwen locale, 15 novembre 2026

Base main/0bd12ae, Sprint 02 fusionné par PR #20 et
[CI de main réussie](https://github.com/nikodindon/MemoPousse/actions/runs/43759115358).
Branche de livraison : test/qwen-tailscale-qualification ; commits 8399c9a
(réseau/délai) et 78cb237 (prompt/tests), complétés par ce rapport documentaire.
Livraison : [PR #21](https://github.com/nikodindon/MemoPousse/pull/21).
Les checks du dernier head et de son commit de fusion sont suivis avant clôture ;
les preuves ci-dessous distinguent exécution locale et CI.

Qualification sur le seul Qwen explicitement autorisé par le propriétaire, 18 appels
synthétiques séquentiels, aucun cloud ni changement du serveur/Tailscale. ID découvert
via /v1/models, service llama-server/GGUF constaté ; rapport complet :
[QWEN_LIVE_QUALIFICATION.md](QWEN_LIVE_QUALIFICATION.md).

Défauts constatés : refus CGNAT, timeout 30 s, traduction d’une préférence en anglais,
doublon français/japonais. Correctifs : autorisation HTTP d’une IPv4 exacte, délai
self_hosted borné à 1200 s (cloud inchangé), prompt versionné jusqu’à extract-3.
Pas de parsing permissif, nouveau schéma ou changement Android.

Résultats : six scénarios isolés exécutés avec prompts 1/2 (5/6 chacun après adaptation
du délai) ; prompt final 3 : quatre cas isolés réussis, puis un parcours combiné
fait/Meiji/incertitude réussi avec vrai worker, SQLite de test et API. Source/provenance,
idempotence et correction humaine vérifiées, un seul appel pour ce parcours. Deux
cas isolés n’ont pas été répétés sur le prompt final pour tenir les 18 appels :
**pas de passe homogène 6/6 sur le prompt 3**. Pilote supervisé recommandé, sans
promesse de vérité ou de fiabilité générale sur de vraies notes.

150 tests backend déterministes et Ruff réussis ; sept live ignorés par défaut pour
ne pas dépendre du PC personnel en CI. Docker API/worker/faux fournisseur isolé réussi.
Android inchangé : non-régression assurée par la CI existante, pas de nouvelle
validation smartphone revendiquée. Temporaire SQLite/processus du pipeline nettoyés,
aucune donnée de production, clé personnelle ou note privée utilisée. Le nettoyage
porte sur nos fichiers/processus locaux ; aucun journal ou cache du serveur Qwen
n’a été inspecté ou purgé, et aucune absence de rétention distante n’est garantie.

Prochaine étape : passe homogène et corpus synthétique inédit avec un nouveau budget
explicitement autorisé ; ne pas lancer Whisper, audio, quiz, FSRS ou déploiement personnel.
Les sections suivantes sont les preuves historiques des sprints précédents.

---

# État du projet — Sprint 02, 15 novembre 2026

Base main c6efd2c (PR #18), branche feat/ai-knowledge-extraction.
Backend 722cf14, Android 57972fc, validation/cycle de vie/bancs ADB-Docker daa9d4f ;
documentation e270b6e. Livraison publiée dans la
[PR #20](https://github.com/nikodindon/MemoPousse/pull/20), sans force-push.
Le statut de fusion et les checks du dernier head sont consultables sur cette PR ;
la fusion exige les trois jobs CI verts. Les preuves locales ci-dessous sont distinctes
des résultats GitHub. Runs du premier head publié e270b6e :
[push](https://github.com/nikodindon/MemoPousse/actions/runs/43758222485) et
[PR](https://github.com/nikodindon/MemoPousse/actions/runs/43758258002).
Backend et container y sont observés réussis ; le contrôle Android est suivi jusqu’à
son terme avant fusion. Les mises à jour documentaires relancent aussi la CI.

Implémenté : migration SQLite v3 non destructive, file/leases/budgets persistants,
worker séparé et adaptateur OpenAI-compatible, consentement cloud distinct,
provenance/validation stricte et contrôle humain. Room reste v2 ; consultation IA
sans cache durable ni import des éditions backend. Capture et synchronisation
fonctionnent sans IA. Voir AI_PIPELINE.md et ADR 0003 pour contrats/limites.

Validation locale : 130 backend, 6 live optionnels ignorés, Ruff ; 46 JVM, Lint et
builds debug/release ; 20 tests instrumentés de régression réussis (runner 22,
2 opt-in ignorés), cinq phases E2E IA Android/API/worker/faux LLM réussies.
Parcours inspecté visuellement sur téléphone déverrouillé : capture/sync/analyse,
correction, source intacte, paramètres/consentements/défilement. APK installé identique
au build (SHA dans ANDROID_VALIDATION.md). Docker API/worker/faux LLM isolé réussi.
Données synthétiques nettoyées, liste initiale conservée, aucun service personnel touché.

Aucun endpoint de vrai modèle autorisé fourni : test live non exécuté, qualité réelle
à évaluer. Pas de fact-checking externe, audio, quiz, FSRS ou exploration web.
Les protections sandbox restent actives ; escalades réseau/ADB/Gradle/Docker/Git
via le mécanisme d’approbation, sans contournement. Les difficultés temporaires de
quota d’approbation et de lancement Gradle ne constituent pas des validations réussies.

Les sections suivantes sont l’historique de livraison du Sprint 01B ; leurs numéros
de versions/tests reflètent ce jalon et ne décrivent pas le schéma courant.

---


# État du projet — Sprint 01B, 15 novembre 2026

## Reprise

Checkout : /home/niko/projects/memopousse/artifacts/MemoPousse-checkout.
Dépôt privé : nikodindon/MemoPousse. Base validée : main/3583b9a.
Branche actuelle : main. Branche du sprint feat/android-backend-sync publiée puis
fusionnée sans force-push via [PR #16](https://github.com/nikodindon/MemoPousse/pull/16),
puis [PR #17](https://github.com/nikodindon/MemoPousse/pull/17) pour les bornes de révision.
Commits : 1b0c755 (tombstones/migration backend), 103b528 (Android/outbox),
5f247c2 (E2E physique isolé), 4c5d242 (export/confidentialité),
3939e69 (erreurs des paramètres), 2b7b758 (courses configuration/relance),
3223df9 et 2b21198 (révisions SQLite 64 bits et compteur maximal).
La documentation du sprint complète cette série. Ne pas recréer le repository,
réécrire l’historique ou toucher au .git protégé de l’ancienne racine.

GitHub, Gradle et ADB fonctionnent avec require_escalated si le sandbox refuse
réseau, caches ou services système. Les approbations utilisées sont automatiques ;
aucune protection n’a été désactivée. Le téléphone était autorisé mais verrouillé au contrôle initial ; la clôture UX
ci-dessous a été réalisée après déverrouillage, sans contournement.

## Implémentation

- Capture locale conservée ; Room v2 : capture/outbox atomiques, migration 1→2,
  métadonnées de destination/révision et suppression logique jusqu’à confirmation.
- Sync facultative des créations/suppressions vers un serveur personnel, sans
  téléchargement ni fusion des corrections backend. Android reste canonique.
- Anciennes notes LOCAL_ONLY jusqu’à consentement explicite ; changer de serveur
  ne réaffecte pas les opérations. Désactivation/oubli conservent notes et travaux.
- WorkManager unique, contrainte réseau, backoff persistant et rattrapage périodique.
  Jeton AES-GCM/Keystore lié à l’origine ; TLS système, redirections refusées.
- Backend SQLite v2 : tombstones permanents, suppression idempotente par révision,
  409 sans écrasement, 410 pour toute création tardive d’un UUID supprimé.
- HTTPS release ; exception HTTP debug exclusivement 127.0.0.1. Export à champs
  explicites, sans configuration ni secret. Aucune permission micro ni IA.

[Protocole/états](SYNCHRONIZATION.md) · [ADR 0002](DECISIONS/0002-sync-outbox-tombstones.md).

## Validation réellement exécutée

- Build Gradle complet debug + release réussi, dernière exécution 33 s.
- 25 tests JVM réussis ; Lint debug/release sans erreur (13 annonces de versions).
- 18 tests Room/Keystore/sécurité réussis sur RMX3834 / Android 15,
  serial 0N14A15I24100733 ; aucun effacement de données applicatives.
- 34 tests backend réussis ; Ruff check/format et pip check réussis.
- Banc `python scripts/test-sync-adb.py SERIAL` : cinq phases strictes réussies,
  backend FastAPI réel isolé, vrai Application/repository/WorkManager/HTTP et
  ServerViewModel ; création, POST répété sans doublon, panne, arrêt du processus,
  persistance, reprise automatique au retour du backend, tombstone et rejet du retry.
- Anciennes notes non envoyées et préservées ; seules notes synthétiques retirées,
  paramètres/secret/tunnel/backend temporaires nettoyés. Absence du jeton dans les
  logs vérifiée par PID, sans affichage ni conservation des logs.
- APK debug final 0.2.0/versionCode 2, 12 136 841 octets, SHA-256 :
  `801fb1cbdc1ba71541392d87e849c738e36b23d8f837520fd31dac799b6bd41d`.
  Dernière installation de contrôle et vérification matérielle décrites dans le rapport.

[Commandes, preuves et limites](ANDROID_VALIDATION.md).

## Publication et CI

[PR #16](https://github.com/nikodindon/MemoPousse/pull/16) fusionnée avec conservation
des huit commits du sprint. Commit de fusion : **659ea7d**. Le checkout main a été
actualisé par fast-forward ; aucune réécriture d’historique.

Les six checks du head final cdc8b82 sont verts :
[CI push 43730318076](https://github.com/nikodindon/MemoPousse/actions/runs/43730318076) et
[CI PR 43730401844](https://github.com/nikodindon/MemoPousse/actions/runs/43730401844).
Chaque run valide backend, container et Android (JVM/Lint/builds debug/release et
compilation de l’APK instrumenté). Les tests physiques ont été réalisés séparément.
Le suivi #17 est fusionné en **8151d0a** après six checks verts sur 2b21198 :
[push 43733568963](https://github.com/nikodindon/MemoPousse/actions/runs/43733568963),
[PR 43733573986](https://github.com/nikodindon/MemoPousse/actions/runs/43733573986).
Il rejette les révisions hors domaine SQLite en 422 et un compteur épuisé en 409,
sans modifier les données ni les schémas. Les 34 tests backend et 25 JVM passent.
Ce suivi documentaire est publié après fusion ; consulter les checks du dernier
main pour sa propre exécution CI. Aucun code applicatif changé après ces validations.

Le SHA-256 de l’APK matériel est identique au build local final indiqué ci-dessus.
Fixtures privées retirées et liste ADB reverse vide après le banc ; backend isolé
arrêté et répertoire temporaire supprimé. Aucune note personnelle effacée.

## Limites et suite

Le formulaire Compose est désormais inspecté visuellement sur le téléphone réel ;
la limite initiale liée au verrouillage est levée. Voir la clôture UX ci-dessous
et les observations détaillées dans ANDROID_VALIDATION.
Pas de reboot physique, disque plein réel, matrice API 26→36 ou serveur Tailscale
personnel testé. Le guide HTTPS est prêt ; aucune infrastructure personnelle modifiée.
WorkManager reste soumis aux délais Android/OEM ; aucune minute de reprise garantie.
Les conflits attendent une décision de l’opérateur, sans téléchargement/fusion.
Les tombstones et les lignes masquées doivent être conservés jusqu’à résolution.

Aucun sprint LiteLLM/Whisper/audio/quiz/FSRS/rappels commencé. Prochaine étape :
clôture UX des paramètres réalisée, puis configuration d’un serveur HTTPS privé sous contrôle du propriétaire. Ne pas lancer
un nouveau sprint majeur sans autorisation.


## Clôture UX 01B — 15 novembre 2026

Branche dédiée : `fix/server-settings-ux-validation`, issue de main/149812c.
Contrôle réellement visuel sur RMX3834 Android 15 déverrouillé, navigation et saisie
ADB dans la véritable interface ; installations avec `-r`, aucune donnée effacée.

États observés : non configuré, URL interdite, connexion `/ready` réussie, jeton
refusé, serveur de test arrêté, capture en attente, reprise et capture synchronisée.
Le jeton erroné enregistré produit aussi « Synchronisation : action nécessaire »
dans Mémoire ; les dernières erreurs sont identifiées dans les paramètres.
Les thèmes clair/sombre, le clavier, Suivant/Terminé, le défilement et les libellés
ont été inspectés sur l’écran réel. Aucune modification globale de thème/police.

Corrections : lignes de bascule entièrement cliquables et alignées (48 dp minimum),
résultat amené dans la zone visible et région d’annonce polie, champs en erreur,
état non configuré explicite, ancien résultat retiré lors d’une édition/sortie,
message de test inaccessible distinct d’une reprise automatique, marges IME et
barre d’onglets corrigées pendant la saisie. Aucun changement d’API, de protocole,
de migration ou de dépendance.

Un test instrumenté réel couvre les régressions d’accessibilité et d’affichage de
l’erreur. `ThemePreviewTest` est un outil opt-in de contrôle du seul thème applicatif,
avec restauration explicite ; aucun nouveau réglage produit ou service permanent.
Les commandes et résultats détaillés figurent dans [ANDROID_VALIDATION](ANDROID_VALIDATION.md).

Backend/base/jeton de test isolés via loopback + ADB reverse. Les deux captures
synthétiques créées avant activation restent locales : aucune inscription des
anciennes notes n’a été consentie. Aucune note personnelle envoyée ou modifiée.
Aucun démarrage du Sprint 02, LiteLLM ou Whisper.


Validation de clôture : 25 JVM, 20 tests instrumentés (19 Room/sécurité + 1 UX),
Lint debug/release et APK debug/release réussis. Le runner général affiche 22 avec
2 opt-in ignorés ; les 3 phases de thème ont été lancées séparément. Un lancement
du script ADB interrompu en 143 n’est pas compté ; la suite directe complète est
réussie. Les cinq notes synthétiques sont retirées, 3 tombstones confirmés ; état
initial des captures retrouvé, outbox vide, serveur/jeton oubliés et thème restauré.
Backend et tunnel temporaires arrêtés ; aucune note personnelle touchée.
APK matériel/build final identiques : SHA-256
`312c2dac4e843e65bef006dd9702a57e6511e2ed8ea898305bc99d011266b5ba`.
Publication de clôture : [PR #18](https://github.com/nikodindon/MemoPousse/pull/18),
commit applicatif 19243b3, cible main. La fusion est conditionnée aux checks
Android/backend/container verts ; consulter la PR pour leur état et le commit
de fusion. Aucun artefact, capture d’écran ou jeton n’est committé.

Le banc `scripts/test-sync-adb.py --audio SERIAL` passe aussi en 03C avec fournisseur
STT **simulé** : online/audio_online, offline/audio_offline, restart/audio_restart,
resume/audio_resume et cleanup. API réelle isolée, approbation/capture/sync, reprise,
idempotence et tombstones vérifiés. Notes préexistantes conservées ; fixtures seules
nettoyées, serveur/jeton/tunnel temporaires retirés. Aucun modèle Whisper ou Qwen
appelé : ce succès vérifie le logiciel, pas la fidélité acoustique.

## Contrôles 04B-2 acquis avant publication

253 backend réussis, 19 opt-in ignorés ; 26 nouveaux cas propositions/manifeste.
Ruff check/format réussis. 89 JVM réussis. Docker isolé avec faux extraction/cartes/STT
terminé code0, ressources de test nettoyées. Précontrôle SQL5→6 conforme au schéma
Room6, sans prétendre à un test instrumenté. Sept tests Room de propositions et
parcours SAFv2/API/quiz prêts mais non exécutés sur téléphone unauthorized. Ancien
inventaire privé vérifié : quatre voix et deux journaux inchangés, zéro appel live.

Build complet observé avant le dernier nettoyage sans changement de règle : JVM89,
Lint debug/release sans erreur et APK debug/release/instrumenté compilés (Gradle
BUILD SUCCESSFUL). Vingt et un avertissements Lint de dépendances/pluriels/dictionnaire,
aucune baseline ajoutée. Dernier nettoyage : suppression de deux validations
strictement dupliquées et arrêt garanti des processus du banc après déconnexion USB ;
une nouvelle passe Gradle vérifie les artefacts correspondants. [PR #28](https://github.com/nikodindon/MemoPousse/pull/28)
publiée en brouillon ; résultats CI du HEAD final suivis sur cette PR.
