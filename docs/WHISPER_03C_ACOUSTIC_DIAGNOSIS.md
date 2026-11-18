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

## Historique des étapes précédentes

# Sprint 03C — diagnostic acoustique et préparation, 17 novembre 2026

## Autorisation 03C reçue — exécution conditionnelle en attente

Le propriétaire autorise explicitement **20 transcriptions locales maximum**, distinctes
et sans réinitialisation des 24 tentatives 03B : 5 compléments FAST, 8 voix humaines,
3 diagnostics préenregistrés, 4 réserves justifiées avant consommation. Small/Medium
CPU INT8 exclusivement ; aucun cloud, Qwen, ERNIE ou LiteLLM. Aucun retry ni parallélisme.

Le fichier privé approval.json est créé au format exact `{"campaign":"03C","budget":20}` ;
le drapeau MEMOPOUSSE_TEST_WHISPER_03C_CONFIRMED est validé au précontrôle et sera passé
explicitement à chaque invocation autorisée. Le plan porte authorized=true. Les références,
critères et flags de revue acoustique ne sont pas modifiés par l'accord budgétaire.
Une copie du plan antérieur est conservée ; les événements d'autorisation et l'éligibilité
sont consignés hors Git avec permissions 0600. Les journaux 03B sont comparés à leurs
copies conservées : aucune modification. **03C : 0/20 tentative, 20 disponibles.**

Précontrôle : aucun clip marqué human_listening_approved ; aucun fichier H1–H4,
aucun consentement de locuteur reçu. Les huit WAV historiques sont présents et intacts,
mais leur intelligibilité n'est pas certifiée à l'écoute. Une demande de revue du lecteur
privé a été adressée au propriétaire, sans présumer de sa réponse. A8 reste soumis au
contrôle de contenu bruit/silence prévu ; aucun flag d'écoute humaine fabriqué à partir
des seules mesures de signal. Les réserves n'ont ni justification ni déclenchement.

Par conséquent **aucune transcription lancée**, y compris les diagnostics TTS. Aucun
modèle chargé ni microphone activé. Les huit appels humains restent réservés sans
réaffectation. Pas de nouveaux WER/CER, temps ou gains de précision à rapporter ; les
mesures 03B restent historiques, sur corpus TTS non certifié par écoute humaine.
Recommandation inchangée : ne pas qualifier le pilote vocal tant que négation, récit
naturel long, japonais naturel et parcours microphone réel ne sont pas évalués.

Au précontrôle, environ 4,5 Gio de RAM disponible, swap 2 Gio saturée et 13 Go de disque
libre. Modèles Small/Medium locaux et CPU INT8 disponibles ; vérifier de nouveau la RAM
avant **chaque** Medium et différer si la marge devient insuffisante. Aucun changement
de service, GPU, modèle, paramètres ou infrastructure personnelle.

PR #25 reste ouverte en brouillon, sans fusion. Déblocage attendu : validation auditive
des clips TTS concernés, puis accords/fichiers humains et références approuvées. Ne pas
redemander le budget déjà accordé ; ne pas confondre celui-ci avec l'accord d'enregistrement.

## Historique — préparation avant autorisation

**Aucune transcription 03C exécutée. Budget proposé de 20 non encore autorisé.**
Suite de PR #25, branche feat/whisper-real-qualification, base 99ba019 ; main/06baa72.
La qualification 03B reste partielle. CI et pipeline fiables ne prouvent pas la
fidélité acoustique. Les 24 tentatives 03B restent consommées et les journaux intacts.

## Audit des sources historiques, sans modèle Whisper

`scripts/audit-whisper-audio.py` lit uniquement les WAV existants, vérifie les hashes,
compare PCM natif / PyAV 16.1.0 / FFmpeg puis mesure le signal. Aucun WhisperModel,
modèle VAD, génération, cloud ou enregistrement. Le module de décodage faster-whisper
est importé, pas son modèle chargé. Sur **les huit fichiers**, longueurs égales et
écart maximal **0** entre les trois chemins de décodage ; mono PCM16 16 kHz confirmé,
hashes historiques inchangés. Le moteur transmet ce tableau 16 kHz au modèle avant
son prétraitement/VAD interne ; aucune autre conversion applicative cachée.
Cela écarte une corruption de décodage pour les essais sous PyAV 16.1.0 ; cela ne
réhabilite pas PyAV 19 ni n'explique la sortie absente de la tentative 6.

| Cas | Durée s | RMS dBFS | Pic dBFS | Clipping | Zéro initial s | Zéro final s | Trames RMS < −40 dBFS % |
|---|---:|---:|---:|---:|---:|---:|---:|
| A1 | 4.344 | -23.55 | -3.03 | 0 | 0.500 | 0.866 | 47.7 |
| A2 | 5.070 | -23.03 | -4.68 | 0 | 0.512 | 0.866 | 37.0 |
| A3 | 3.079 | -24.46 | -4.99 | 0 | 0.500 | 0.867 | 47.4 |
| A4 | 6.883 | -23.35 | -5.08 | 0 | 0.500 | 0.867 | 36.5 |
| A5 | 6.040 | -23.07 | -2.63 | 0 | 0.512 | 0.867 | 36.8 |
| A6 | 3.980 | -25.09 | -9.88 | 0 | 0.500 | 0.500 | 55.3 |
| A7 | 6.141 | -24.00 | -4.88 | 0 | 0.512 | 0.500 | 43.5 |
| A8 | 8.000 | -37.61 | -22.74 | 0 | 2.000 | 2.000 | 50.0 |

RMS sur tout le fichier (silences compris), amplitude référencée à 32768, pics absolus ;
clipping compté à |PCM| ≥ 32767. Trames de 20 ms, seuil de faible énergie 0,01,
**pas classification parole/silence ni diagnostic VAD**. Les marges ajoutées de 0,5 s
et les queues TTS expliquent une part du zéro ; A3 n'a qu'environ 1,71 s entre ses
premier/dernier échantillons non nuls. Aucun changement de gain ou retrait de silence
n'a été appliqué. A8 est du souffle synthétique, pas une ambiance de microphone réel.

### Intelligibilité : contrôle humain encore absent

Les références écrites n'ont pas été modifiées. Le générateur utilise bien fr-fr,
155 mots/min, eSpeak NG 1.51 ; A7 concatène eSpeak français et Open JTalk japonais.
Un diagnostic phonémique eSpeak sans audio pour A3 retourne
`le- ʃˈovsuʁˈi nə- sɔ̃ paz avˈøɡl`, sans erreur : la négation existe dans la
phonémisation attendue. Ce n'est **pas une écoute de l'enregistrement**.
Aucun auditeur humain n'a confirmé l'intelligibilité de A1/A3/A5/A7.
Ils sont donc marqués **écoute humaine en attente**, pas certifiés bons ni déclarés
inintelligibles. Il serait injustifié d'en déduire que Whisper est intrinsèquement mauvais.
Les WAV et un lecteur HTML privé sont préparés hors Git sous
`artifacts/qualification/whisper-03c/listening.html`. Aucun audio publié dans la PR.

## Causes : preuves et hypothèses séparées

| Piste | Conclusion avant nouvelle inférence |
|---|---|
| Mauvaise langue automatique | **Observée** : cs sur A1 Small, la sur A3 Medium. Cause acoustique précise inconnue ; phrases courtes et TTS sont des hypothèses |
| Synthèse française difficile | Plausible, non démontrée sans écoute humaine ; niveaux valides ne prouvent pas les mots prononcés |
| Corruption de décodage | PyAV 19 défectueux en 03B, déjà corrigé ; sous 16.1.0 les huit chemins sont bit-à-bit cohérents |
| VAD supprime des passages | Non établi, pas de chronologie conservée en 03B. Aucune modification du VAD ni nouvel appel VAD ici |
| Paramètres inadéquats | Pas de défaut établi : CPU INT8, beam 1/5, VAD actif, contexte précédent désactivé ; conserver ces paramètres pour les comparaisons |
| Fallback de température | Liste 0/0,2/0,4/0,6/0,8/1 réellement héritée de 1.2.1 ; effets sur ces sorties non isolés, ne pas changer plusieurs paramètres |
| Seuils no-speech / log-prob / compression | 0,6 / −1 / 2,4 ; effets non isolés, aucun seuil modifié pour cacher un résultat |
| Omissions sur 52 s | Observées, mais fichier répétitif non représentatif d'un récit naturel ; cause non établie |
| Contention CPU/RAM | Machine chargée, swap saturée, pic Medium 3335 Mio ; aucune preuve de corruption de texte par manque mémoire |
| Code-switching | A7 français transcrit en katakana, partie japonaise conservée ; mécanisme exact non établi |

## Corrections déterministes et instrumentation

Android : choix **Auto / Français / Japonais** sur un brouillon LOCAL avant envoi.
Auto reste le défaut, indépendamment de la langue de l'interface. X-Audio-Language
n'est envoyé que sur choix explicite. Après envoi, langue demandée verrouillée :
aucune relance silencieuse ni changement d'une requête idempotente déjà inscrite.
Après réception : langue détectée affichée séparément, correction fr/ja de la langue
du texte à approuver. Cette correction ne consomme aucun traitement ; ni audio ni
texte STT brut effacés. Un rafraîchissement tardif ne remplace pas la correction.
L'approbation utilise cette langue corrigée ; une capture APPROVED reste inchangée.
Une nouvelle transcription avec une autre langue n'est pas déclenchée par ce contrôle.

Room **3→4** additive : requestedLanguage, detectedLanguage, languageCorrected.
Anciennes captures/outbox/brouillons préservés, provenance inconnue laissée vide,
pas reconstruite depuis la locale. SQLite serveur reste v5, tombstones inchangés.

Le moteur ajoute aux métriques privées : nombre de segments, start/end, température,
avg_logprob, no_speech_prob, compression_ratio, durée audio et durée après VAD si fournie.
Aucun texte de segment dans ces métriques, aucun nouveau log de contenu. Les valeurs
inconnues sont null, jamais inventées. Le banc enregistre aussi charge système avant/après.
Cela permettra de mesurer couverture temporelle, trous, fallback et omissions sur H4.
**Un trou temporel n'est pas à lui seul une omission** : il peut être une pause légitime.
Pas d'indicateur fiable de complétude démontré : aucune promesse automatique de texte
complet ajoutée ; écoute et correction restent obligatoires. Aucun changement du modèle,
des températures, du beam, du VAD, des seuils ou de la supervision pour gagner en vitesse.

## Corpus naturel préparé, non enregistré

Propositions versionnées dans `backend/tests/fixtures/whisper_03c_human.json` :
H1 phrase informative ; H2 négation ; H3 japonais ; H4 récit cohérent d'environ
130 mots, avec question, négations et conclusion, cible 45–60 s. **Ces textes sont
des propositions, pas des références humaines déjà validées ni des fichiers existants.**

Accord explicite d'enregistrement demandé, non reçu à cette préparation. Aucun micro
activé pour constituer le corpus ; aucune ancienne note vocale utilisée. H3 exige un
locuteur compétent qui approuve prononciation et référence. Sinon non exécuté.
H4 doit être lu naturellement ; la durée et le contenu réellement prononcé seront
confirmés à l'écoute **avant** toute inférence. Un nouveau clip ambigu reçoit son
propre identifiant et sa référence ; aucune correction rétrospective des textes 03B.

Le volume média nul ne bloque que la boucle haut-parleur/microphone. Pour une voix
humaine directe, ne pas imposer ce garde-fou : attendre le signal de la personne,
démarrer/arrêter explicitement, conserver le fichier, réécouter lorsque possible et
demander l'accord d'envoi. Sans personne disponible, garder ce critère ouvert.
Le banc 03B de boucle synthétique garde son contrôle de volume, pas un test de voix humaine.

## Budget proposé, activation bloquée

| Groupe | Appels maximum | Paramètres et conditions prévus |
|---|---:|---|
| Complément TTS FAST | 5 | A2/A4/A5/A7/A8 identiques à 03B, auto ; seulement après audit/écoute acceptés. Comparaison aux Medium anciens non simultanée, charge différente possible |
| Voix naturelles | 8 | H1/H2/H4 en fr et H3 en ja, une fois Small puis Medium par fichier identique, CPU INT8, threads 2, beams 1/5, VAD inchangé |
| Diagnostic | 3 | A1 Small fr et A3 Small fr (seule langue change face à 03B auto) ; H2 Medium auto face à son essai fr (négation naturelle) |
| Réserve | 4 | Aucune exécution automatique ; raison, fichier, paramètres et attendu inscrits avant consommation |

Total **20 maximum**, zéro actuellement réservé/exécuté. Les appels humains indisponibles
ne sont pas réaffectés implicitement. Le passage H1 FAST par API/worker/Android peut
utiliser la même réservation prévue, pas huit appels directs plus un appel caché.
`scripts/whisper_pipeline.py --campaign-03c-case ...` partage le registre 03C, vérifie
hash/langue/profil/révision/paramètres et utilise un verrou d'exécution commun au banc.
Ce parcours reste à exécuter après accord ; aucun faux fournisseur n'est déclaré Whisper réel.

`/tmp/memopousse-whisper-03c/plan.json` fige les vingt emplacements ; attempts.jsonl et
results.jsonl sont vides et 0600, dossier 0700. Réservations fsync sous verrou, refus
d'un second passage et plafond 20 ; timeout 300 s, une invocation à la fois, aucune
relance cachée. Les erreurs tentées restent consommées. Réserve avec justification
obligatoire, sortie reçue séparée de validation sémantique. Le runner exige **à la fois**
un fichier d'approbation explicite 03C/20 et MEMOPOUSSE_TEST_WHISPER_03C_CONFIRMED=true.
Ni l'un ni l'autre n'est activé pour cette préparation. Ne jamais créer un nouveau
registre pour contourner un budget épuisé.

Avant chaque série : accord d'envoi local, hash, référence entendue, langue, durée,
profil/révision et critères figés. Grille : WER français / CER japonais (normalisation
03B inchangée), négation/scope, nombres/noms, ajouts/omissions/répétitions, langues,
chronologie segments, temps charge/décodage/inférence/total, RTF, RSS et charge CPU.
Revue **auditive humaine** distincte de revue textuelle Codex ; absence de revue
humaine marquée explicitement. Pas de seuil révisé après résultats.

## Ressources et validations avant budget

Modèles Small/Medium et venv 03B toujours présents, révisions/empreintes inchangées.
CPU i5-8300H, 15 Gio ; au relevé : environ 2,1 Gio de RAM disponible, swap 2 Gio saturée,
14 Go de disque libre. Aucun GPU, pilote, CUDA, Tailscale ou autre PC modifié.
Attendre une marge mémoire suffisante avant Medium ; aucune inférence parallèle aux builds.
Pas de nouvel essai de modèle préchargé, aucun gain de vitesse revendiqué.

Tests sans modèle : 225 backend réussis, 19 live ignorés ; tests de budget/provenance,
metrics simulées, langues et migrations Android. 60 JVM et 34 tests instrumentés actifs réussis (3 opt-in ignorés), Lint/builds
debug/release réussis. Les résultats CI définitifs sont suivis dans la PR #25 ; aucun test acoustique nouveau ne peut être déclaré réussi.
Les premiers builds ont exposé une lecture JSON KSP vide pendant génération de schéma,
une erreur de parenthèse corrigée, puis un fichier de test sous le minimum d'upload
corrigé ; contrôles conservés, aucun Lint masqué. Vérifier les résultats finaux de la PR.

**Point d'arrêt : attendre confirmation explicite du nouveau budget de vingt appels
et accords/fixtures humaines manquants. PR reste brouillon, pas de fusion ni Sprint 04.**

Correction de décompte 03B : relecture des statuts bruts du runner, 34 tests totaux
= **31 actifs + 3 opt-in ignorés**, dont 30 Room/sécurité et un UX. Le compte rendu
initial « 30 actifs / 4 ignorés » était inexact ; les journaux n'ont pas été modifiés.
En 03C, 37 totaux = 34 actifs + ces mêmes 3 opt-in ignorés.

Le banc `scripts/test-sync-adb.py --audio SERIAL` passe aussi en 03C avec fournisseur
STT **simulé** : online/audio_online, offline/audio_offline, restart/audio_restart,
resume/audio_resume et cleanup. API réelle isolée, approbation/capture/sync, reprise,
idempotence et tombstones vérifiés. Notes préexistantes conservées ; fixtures seules
nettoyées, serveur/jeton/tunnel temporaires retirés. Aucun modèle Whisper ou Qwen
appelé : ce succès vérifie le logiciel, pas la fidélité acoustique.
