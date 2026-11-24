## Revue06B — correction WorkManager

- Préserve le RUNNING compatible au démarrage froid ; avance les candidats compatibles
  par updateWork sans annuler une exécution devenue RUNNING entre-temps.
- Garde le remplacement des configurations obsolètes, l'annulation utilisateur et le
  registre durable ; ajoute une vérification de cancellation avant publication.
- Banc WorkManager réel et protocole futur de qualification Android strictement isolée.

## Sprint06B — en revue

- Room8 additive : activation réelle distincte, registre durable et exclusion transactionnelle.
- Consommation avant appel système, résultats incertains sans rejeu ; pertes possibles explicites.
- Worker unique, anticipation FSRS future, consentement/permission séparés, notification générique.
- Navigation vers le tableau quotidien sans créer de session, tests synthétiques de panne/concurrence.
- Aucun essai de notification réelle autorisé, aucun changement FSRS/quiz/backend ou sauvegardesv1/v2.

## Sprint06A — préférences et politique des rappels

- Accord local distinct, désactivé par défaut, révocable ; horaires/jours/silence,
  report24h et vacances civiles inclusives. FR/EN et écran Paramètres dédié.
- Domaine Kotlin déterministe, fenêtres locales, permission simulée en entrée,
  calendrier canonique, carte échue requise, fréquence conservatrice et refus explicites.
- Préférences atomiques bornées hors sauvegarde, IO et sérialisation des mutations ;
  aucun changement Room7/FSRS/quiz/sauvegardesv1/v2 ou backend.
- Aucun worker de rappel, notification réelle, permission demandée ou alarme exacte.
  Délivrance/idempotence durable et intégration Android reportées explicitement à06B.

## Sprint 05B — révisions quotidiennes locales, 23 novembre 2026

- Tableau quotidien : échéances présentes/futures, retard inclus dans les échues,
  nouvelles et phases d'apprentissage ; fuseau local uniquement pour la présentation.
- Sessions transactionnelles et déterministes : 30 échues ou 5 nouvelles, reprise
  ACTIVE, révision libre historique et grade FSRS atomique conservés.
- Reconstruction explicite, compteurs partiels masqués, reprise après erreur ;
  rafraîchissement Room, premier plan, horloge/fuseau et frontières temporelles.
- Détail de carte enrichi, français/anglais, tailles de texte et navigation accessibles.
- Room7, FSRS6 et formats de sauvegardev1/v2 inchangés ; aucun appel IA/STT.
- Tests numériques de calendrier, sélection Room, parcours physique et banc synthétique ;
  preuves et limites dans DAILY_REVIEW et ANDROID_VALIDATION.

## Qualification cartes via LiteLLM — 20 novembre2026

- Runner opt-in isolé, journal durable anti-rejeu et tentative unique ; transport
  supervisé existant avec métadonnées bornées et en-tête zéro retry facultatifs.
- Campagne ERNIE/OpenRouter/Baidu gratuite identifiée : dix tentatives synthétiques,
  neuf réponses et un429, budget épuisé. Prompt, schéma et attentes inchangés.
- Revue indépendante : pilote possible avec réserves ; sorties/journaux réels hors Git.
  Aucune activation sur données personnelles, aucun STT/Qwen ni service reconfiguré.
- Huit tests déterministes supplémentaires ; 261 backend réussis, 19 live ignorés.

## Validation physique Sprint 04B-2 — PR #28, 20 novembre 2026

- Android15 : migrations5→6/1→6, propositions simulées vers carte acceptée, quiz et
  restauration SAFv2 réussis ; 74 instrumentés actifs/neuf opt-in ignorés, deux parcours
  opt-in réussis séparément. Anciennes données/voix/journaux préservés par empreintes.
- Banc corrigé : bouton de dialogue et attente asynchrone ; tests enrichis pour
  AI_ACCEPTED/AI_EDITED, rollback provenance, clair/sombre130%, clavier et états UI.
- Aucun changement de production ni appel modèle réel. PR en brouillon ; budget cartes
  non autorisé, zéro génération. TalkBack complet et autres SAF non qualifiés.

## Sprint 04B-2 — propositions de cartes IA, en examen

- Prompt distinct memopousse-cards-1 et schéma JSON strict, sources knowledge vérifiées,
  consentement séparé et génération asynchrone durable réutilisant le transport IA.
- Quotas persistants, idempotence, leases et invalidation par révision/fournisseur.
- Android : propositions éditables, rejet/acceptation individuels, provenance durable,
  aucune carte créée automatiquement ; quiz local inchangé.
- Migrations additives SQLite5→6/Room5→6 ; archive v2 acceptant les cartes IA/provenance,
  restauration v1 toujours supportée. Aucun audio/secret/cache de propositions exporté.
- Tests avec faux fournisseurs ; qualification Qwen proposée mais non autorisée.
  Validation physique du nouveau parcours en attente de réautorisation ADB.

---

## Sprint 04B-1 — sauvegarde et restauration locales

- Format pédagogique JSON v1 distinct de CaptureExport, payload canonique SHA-256,
  validation stricte UTF-8/schéma/liens/limites et instantané cohérent Room.
- SAF explicite, résumé avant export, prévisualisation sans mutation, confirmation,
  conflits refusés et import transactionnel vérifié ; réimport sans doublon.
- UUID et historiques conservés, séquences locales rebasées sans réécriture ;
  nouvelles captures LOCAL_ONLY sans outbox, sessions actives importées arrêtées.
- Fichier non chiffré ; médias, secrets, configuration réseau et jobs exclus.
- Room v5/backend inchangés ; aucun appel IA. Voir BACKUP_RESTORE et validation.

## Clôture Sprint 04A — 19 novembre 2026

- CI FFmpeg : retirer le seul miroir Azure lent du runner éphémère et conserver
  les miroirs Ubuntu officiels signés, sans supprimer de contrôle ni modifier de
  machine personnelle. Incident de préparation documenté avant nouvelle CI.

- Historique : « Afficher davantage » seulement si des événements supplémentaires
  existent ; anticipation d'une ligne, sans requête chargeant l'historique complet.
- Régressions de pagination testées en JVM, Room et interface instrumentée.
- Sauvegarde/export dédiés des cartes/événements explicitement non disponibles,
  prioritaires avant usage intensif avec restauration vérifiée à prévoir.
- Fusion de PR #26 autorisée par le propriétaire après validations du HEAD final.
  Pilote local supervisé ; aucune preuve scientifique de mémorisation ni FSRS/IA.

## Sprint 04A — cartes locales, proposées en PR #26

- Room v5 : cartes manuelles, sessions/étapes persistantes, événements d'autoévaluation
  avec révision et instantané du contenu. Migration additive 4→5 et chemin 1→5.
- Création/édition depuis une découverte, recherche, source, historique et suppression
  confirmée. Réponses masquées, révélation explicite, quatre niveaux déclaratifs,
  résumé, reprise et idempotence des évaluations.
- Suppression transactionnelle des cartes/historiques avec une source tombstonée ;
  protection des éditions concurrentes et des anciennes évaluations.
- Indicateurs locaux sans IA, réseau, FSRS ou planification. Backend/exports inchangés.
- Validation et limitations matérielles détaillées dans ANDROID_VALIDATION/PROGRESS.

## Clôture 03B/03C — accord du propriétaire

- « Pilote vocal français supervisé validé sur un corpus limité ; relecture et correction obligatoires, fiabilité générale non garantie. »
- Fusion de PR #25 autorisée après examen et vérification du HEAD final, migrations additives et six checks CI.
- Journaux 24 tentatives 03B et 8/20 03C conservés ; quatre audios privés préservés, aucun nouvel appel modèle.
- Aucun démarrage du Sprint 04 ; limites de voix/langue/bruit et correction humaine maintenues.

## Vérification finale Android 03C-FR — 18 novembre 2026

- Approbation humaine H2 vérifiée : une capture Room et backend, texte corrigé identique et UUID stable.
- État SYNCED, outbox vide, deuxième approbation idempotente ; brut STT, provenance et quatre audios préservés.
- Aucun nouvel appel Whisper : 8/20, empreinte du journal inchangée. API de contrôle seule, sans worker.
- Paramètres/tunnel/API temporaires retirés sans suppression de voix ni capture ; PR #25 reste brouillon, sans fusion.

## Fiabilité CI — qualification française

- Vérifier FFmpeg/FFprobe préinstallés avant apt ; conserver installation conditionnelle et vérification des versions.
- Borner retries/timeouts réseau apt, sans retirer Ruff, pytest, Lint ou builds. Deux jobs précédents bloqués à apt, pas à un test applicatif.

## 03C-FR-v2 — 18 novembre 2026, PR #25 non fusionnée

- Protocole révisé et empreintes d'approbation liés au corpus français du propriétaire ; anciens journaux conservés.
- Huit transcriptions locales réelles sur quatre enregistrements microphone ; aucune réserve consommée ni cloud.
- WER regroupé Small 7,35 % / Medium 2,45 % ; temps moyens 20,8 / 67,4 s ; erreurs de sens documentées.
- Upload Android H2, API/worker Small réel et réception Room réussis ; correction/approbation humaines encore attendues.
- Aucun audio supprimé ou publié ; sous-budget français épuisé, PR maintenue brouillon pour examen final.

## Suivi 03C — budget accordé, aucun appel exécuté

- Autorisation distincte de 20 appels locaux enregistrée hors Git, sans modifier les journaux 03B.
- Aucun clip éligible faute de revue auditive ; voix et consentements humains absents.
- 0/20 consommé, aucune nouvelle mesure acoustique ; PR #25 reste brouillon.

## En cours — Sprint 03B, 17 novembre 2026 (PR ouverte)

- Profils administratifs Whisper, beam/threads/VAD bornés et provenance par révision ; SQLite 4→5 additive.
- Runtime offline strict avec tokenizer local obligatoire ; dépendances Whisper/PyAV/CTranslate2 qualifiées épinglées.
- Parole faible non nulle conservée par le préfiltre ; aucun changement des consentements ou de l'approbation humaine.
- Langue Android découplée de la locale UI, détection STT conservée ; confirmation manuelle de langue restant à améliorer.
- Banc TTS vocal local, registre 24 tentatives erreurs comprises, métriques WER/CER/temps/RSS ; aucune voix privée publiée.
- Small et Medium réels, interruption/reprise du worker et deux parcours Android importés réussis techniquement.
- Qualification acoustique **incomplète et non validée pour usage quotidien** : erreurs de négation/sens, FAST incomplet, voix naturelle/micro à qualifier. Aucun nouvel appel Qwen/cloud.

# Changements

## Sprint 03 — complément de validation, 17 novembre 2026

- Permission réelle, enregistrement, compteur, arrêt, réécoute, persistance, annulation et thèmes inspectés sur Android 15 ; nettoyage des seuls clips de test.
- Correction du champ vide après restauration avant chargement Room, avec test de régression ; 58 JVM réussis.
- Pause facultative du banc audio pour inspection du champ de correction, sans fournisseur externe.
- Un contrôle chat ERNIE 5.5 via LiteLLM/OpenRouter explicitement autorisé : réponse correcte, 2,258 s, 286 tokens ; aucune note/audio personnel transmis. Aucune qualification acoustique STT implicite.

## 0.4.0 — Sprint 03, 16 novembre 2026

- Brouillons vocaux privés Android, micro explicite, arrêt en arrière-plan, réécoute et récupération après interruption.
- Room 2→3 : audio séparé, correction et approbation atomique/idempotente avec capture et outbox existantes.
- SQLite 3→4 : uploads authentifiés bornés, UUID/SHA-256, file STT durable, leases, budgets et tombstones.
- Moteurs LiteLLM multipart et faster-whisper facultatif sans téléchargement implicite ; secrets backend uniquement.
- Tests déterministes, parcours physique synthétique avec panne/reprise et conteneurs isolés ; acoustique réelle non qualifiée.
- Diagnostic LiteLLM réel : port 4000, quatre alias chat/cloud, aucune route STT démontrée opérationnelle.
- Sprint 02C clos via PR #23, prompt 3 inchangé ; aucun nouvel appel Qwen.

## Sprint 02C — bilan de qualification en examen, 16 novembre 2026

- Douze générations explicitement autorisées : 6/6 historiques et 6/6 inédits réussis, prompt 3 et critères inchangés.
- Revue qualitative Codex indépendante, métriques et journal conservé ; aucun résultat ne constitue une vérification factuelle.
- Avis favorable à un pilote supervisé ; PR #23 conservée en brouillon jusqu’à l’examen du propriétaire. Aucun prompt 4 ou Whisper.
- Moyenne 8,944 s, médiane 8,640 s, 16 469 tokens rapportés. Aucun changement de production, Android ou infrastructure.

## Sprint 02C — préparation sans génération, 16 novembre 2026

- Douze scénarios optionnels, dont six inédits, critères préétablis et prompt 3 figé.
- Journal indépendant, budget 12, verrou de confirmation distinct et protections anti-rejeu/concurrence.
- Résultats et décision de pilote en attente d’autorisation explicite du nouveau budget ; aucun changement de production.

## Sprint 02B — qualification Qwen, 15 novembre 2026

- Autorisation HTTP Python pour une IPv4 Tailscale/CGNAT explicitement configurée, vide par défaut ; cloud/métadonnées toujours protégés.
- Délai local configurable jusqu’à 1200 s, défaut 30 s et borne cloud 120 s conservés ; leases et arrêt worker cohérents.
- Prompt memopousse-extract-3 : langue source, exemples courts et fusion des répétitions traduites ; versions historiques conservées.
- Qualification réelle Qwen : 18 appels synthétiques, quatre cas isolés et un pipeline combiné réussis sur le prompt final ; limites du petit corpus documentées.
- 150 tests backend et sept tests live opt-in ; journal de budget privé et mesures par scénario. Aucun changement Android, API ou schéma.

## 0.3.0 — Sprint 02, 15 novembre 2026

- Extraction facultative en trois catégories, provenance et JSON strict, prompt versionné.
- Worker séparé, file SQLite v3 non destructive, leases, budgets/retries persistants.
- Adaptateur OpenAI-compatible, consentement distinct cloud/historique, destinations protégées.
- Consultation Android, corrections/rejets/suppression et vérification personnelle explicites.
- Source conservée ; révisions/tombstones empêchent la publication tardive.
- Tests déterministes HTTP, Docker et smartphone ; vrai modèle non exécuté faute d’endpoint autorisé.
- Aucun audio, quiz, FSRS ou accès web autonome.

## Clôture UX 01B — 15 novembre 2026

- Paramètres serveur inspectés visuellement sur Android 15 réel : non configuré,
  connexion, refus d’authentification, panne, attente/reprise, thèmes clair/sombre et clavier.
- Libellés de bascule cliquables, cibles de 48 dp, résultats amenés dans la zone
  visible et annoncés poliment ; distinction test de connexion / erreur de synchronisation.
- Actions clavier Suivant/Terminé et marges IME/navigation corrigées ; consentement
  aux anciennes notes toujours décoché par défaut, aucun changement du protocole.
- Test instrumenté de non-régression UX et outil opt-in de prévisualisation du thème
  limité à l’application. Voir ANDROID_VALIDATION pour preuves et limites.

## 0.2.0 — Sprint 01B, 15 novembre 2026

- Publié et fusionné via PR #16 et #17 après CI push/PR verte ; merges 659ea7d et 8151d0a.

- Synchronisation opt-in des créations/suppressions Android vers un backend personnel ; aucune importation distante.
- Room v2 : capture/outbox atomiques, états visibles, destination persistante et anciennes notes locales sans accord explicite.
- WorkManager unique, backoff/reprises, configuration HTTPS et jeton AES-GCM/Keystore ; HTTP limité au loopback debug.
- SQLite backend v2 : tombstones durables, suppression idempotente, conflits de révision et refus des créations tardives.
- Révisions bornées au domaine SQLite : les dépassements sont rejetés en 422 ; accusés entiers 64 bits validés côté Android.
- Export à champs explicites sans configuration ni jeton ; aucune permission micro ou fonction IA ajoutée.
- 25 tests JVM, 19 instrumentés Room/sécurité, 34 backend et cinq phases E2E réseau sur Android 15 réussis ; debug/release compilés et Lint sans erreur.
- Guide Tailscale HTTPS fourni sans déploiement ; nouveaux champs Compose initialement non vérifiés (limite levée par la clôture UX ci-dessus).


## Validation de l’autonomie — 15 novembre 2026

- Build Gradle complet du correctif e393ba6 réussi : 6 tests JVM, Lint sans erreur et nouvel APK.
- Installation et test Room réussis sur Android 15 ; SHA-256 compilé/installé identique.
- Script ADB corrigé : instrumentation directe sans désinstallation ni effacement des notes.
- 13 tests backend, Ruff et pip check réussis avec les commandes standard.
- Accès GitHub/Gradle/Docker rétablis via approbation automatique.
- Parcours UI validés sur Android 15 après déverrouillage : capture, persistance après arrêt réel, recherche, navigation, export SAF fidèle et suppression annulée/confirmée.
- Script ADB revérifié avec une découverte existante conservée ; données et export synthétiques nettoyés.
- Push de e393ba6 et 147d2b5 réussi ; CI Android corrigée pour ne plus demander le paquet SDK `tools` introuvable.
- CI verte observée sur 5c91282 (run 43709700219) : Android, backend et conteneur ; APK CI publié en artefact.
- Voir PROGRESS et ANDROID_VALIDATION pour les preuves et les limites de validation UI.

## Correctif Android — 15 novembre 2026

- Corrige les ressources Compose des snackbars et la consommation de l'événement de sauvegarde.
- Corrige les pluriels FR/EN et explicite les exclusions de sauvegarde/transfert Android.
- Versionne le schéma Room réellement généré ; conserve toutes les versions de dépendances.
- 6 tests JVM et 13 tests backend réussis ; Lint CLI hors ligne propre.
- À cette étape historique, build Gradle/APK et tests physiques étaient bloqués ; voir la validation ci-dessus.
- Dépôt GitHub privé désormais créé et confirmé ; la publication n'est plus à initialiser.

## 0.1.0 — livraison initiale, avant publication GitHub

- Application Kotlin/Compose : capture texte Room, liste, recherche, détail,
  suppression confirmée, export JSON via sélecteur de documents.
- API FastAPI/SQLite : création idempotente, liste, lecture, correction avec révision,
  suppression, export ; authentification obligatoire, source originale conservée.
- Tests Python, JUnit et instrumentés Room ; CI, Docker et documentation.
- Compilation APK et publication GitHub bloquées dans l'environnement initial.
- IA, audio, révisions, notifications et synchronisation restent à développer.

## Préparation 03C — 17 novembre 2026, aucune nouvelle inférence

Voir [diagnostic acoustique 03C](docs/WHISPER_03C_ACOUSTIC_DIAGNOSIS.md).
Huit WAV historiques intacts et décodages PCM/PyAV/FFmpeg identiques ; pas de clipping.
Intelligibilité TTS non certifiée sans écoute humaine ; aucune conclusion générale sur
Whisper. Auto/fr/ja explicites avant envoi, langue détectée séparée de la correction
et capture approuvée protégée. Migration Room 3→4 additive, backend SQLite v5 inchangé.
Chronologie et métriques de segments préparées sans changer les paramètres d'inférence.
Corpus humain seulement proposé : consentement, voix japonaise et fichiers manquants.
Nouveau budget **20 proposé, non autorisé, zéro appel exécuté** ; ancien 24/24 inchangé.
Aucun Qwen/cloud ni activation du microphone. Volume média nul ne bloque pas la parole
humaine directe. PR #25 reste brouillon ; ne pas fusionner sur la seule CI ni lancer 04.

## État actuel — Sprint 05A (21 novembre 2026)

PR#27/#28/#29 fusionnées ; les anciens comptes rendus de brouillon ci-dessus sont
historiques. Sauvegardev2/lecturev1 et provenance durables conservées. Qualification
ERNIE via LiteLLM : dix tentatives10/10 consommées, recommandation B, injection
non qualifiée ; aucune qualification Qwen déduite.

FSRS-6 local est ajouté au Sprint05A : moteur Kotlin pur py-fsrs6.3.3/e40a5a7 MIT,
Room7 additive et chaîne1→7. Historique append-only canonique par séquence/révision ;
projection reconstruisible par lots, temps effectif monotone et grade atomique.
Cartes manuelles/IA acceptées utilisent le même moteur. Modification effective =NEW,
ancienne révision exclue, suppression en cascade. Les sauvegardesv1/v2 n’exportent
pas le cache : reconstruction depuis les dates historiques, jamais la date d’import.
Un réimport identique ne décale pas les échéances. Une future version pourra recalculer
les estimations différemment.

Aucun appel IA/STT, changement backend ou service personnel. Budgets ERNIE10/10,
Whisper03B24/24 et03C8/20 intacts. H2/quatre voix/journaux préservés. Pas de fuzz,
optimisation personnelle, notification, nouvelle sélection quotidienne ou écran
d’échéances. 05B/06 exclus ; PR05A en brouillon sans fusion automatique. Les états
sont des estimations statistiques, pas des preuves de mémorisation.

[Référence, licence, équations, politique, tests et limites](docs/FSRS_SCHEDULER.md).
