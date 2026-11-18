# Whisper Small / Medium — qualification 03B du 17 novembre 2026

**Verdict : qualification acoustique partielle et défavorable à une validation quotidienne
à ce stade. PR à conserver ouverte.** Les deux modèles fonctionnent réellement et
le pipeline conserve les sources, mais les erreurs sémantiques sont importantes.
La comparaison équilibrée et le parcours avec une nouvelle voix humaine restent à faire.
Aucune généralisation statistique n'est permise par ce petit corpus.

## Machine et installation

Linux Mint 22.3, Intel i5-8300H 2,30 GHz, 4 cœurs / 8 threads, AVX2 ; RAM 15 Gio,
initialement environ 4,3 Gio disponibles, swap 2 Gio déjà saturée. Disque 468 Go,
environ 15 Go disponibles au départ. La charge des autres applications n'est pas contrôlée.
NVIDIA GTX 1050 4 Gio, pilote 580.178.04, environ 658 Mio déjà occupés : GPU non utilisé.
libcublas 12 présent, cuDNN non détecté ; aucune installation CUDA ni modification de pilote.
On ne conclut rien sur la capacité de Medium à tenir en VRAM.

Python 3.12.3 ; faster-whisper 1.2.1 ; CTranslate2 4.9.0 ; PyAV **16.1.0** ;
ONNX Runtime 1.32.0 ; FFmpeg/FFprobe 6.1.1-3ubuntu5. Environnement isolé sous
`/tmp/memopousse-whisper-03b/venv`, jamais installé dans Python système.
Les deux modèles existaient déjà dans le cache Hugging Face : aucun poids téléchargé,
aucun modèle préexistant supprimé. Liens dédiés sous `/tmp/memopousse-whisper-03b/models`.
Révisions et SHA-256 comparés aux métadonnées LFS de la source officielle Systran.

| Profil | Identifiant CTranslate2 | Révision | Taille model.bin | SHA-256 model.bin |
|---|---|---|---:|---|
| FAST | Systran/faster-whisper-small | 536b0662742c02347bc0e980a01041f333bce120 | 483546902 octets | 3e305921506d8872816023e4c273e75d2419fb89b24da97b4fe7bce14170d671 |
| MEDIUM | Systran/faster-whisper-medium | 08e178d48790749d25932bbc082711ddcfdfbc4f | 1527906378 octets | 9b45e1009dcc4ab601eff815b61d80e60ce3fd8c74c1a14f4a282258286b51ae |

Sources : [Small](https://huggingface.co/Systran/faster-whisper-small/tree/536b0662742c02347bc0e980a01041f333bce120),
[Medium](https://huggingface.co/Systran/faster-whisper-medium/tree/08e178d48790749d25932bbc082711ddcfdfbc4f),
[code faster-whisper 1.2.1](https://github.com/SYSTRAN/faster-whisper/tree/v1.2.1).

## Protocole, corpus et budget

CPU INT8, deux threads, un worker, VAD actif, tâche `transcribe`, contexte précédent
désactivé ; beam 1 FAST, beam 5 MEDIUM. Détection automatique sauf diagnostic 20
et reprise 21/22 explicitement en français. Timeout du banc 300 s, garde RSS 3600 Mio ;
production supervisée par enfant borné, timeout 180 s pour la reprise, 300 s pour les parcours Android isolés.
Chargement hors ligne, `local_files_only=True`, variables HF_HUB_OFFLINE et
TRANSFORMERS_OFFLINE. Le chargement exige model.bin, config.json et tokenizer.json
pour éviter le fallback tokenizer réseau. Aucun réseau modèle durant l'inférence.

Les autres valeurs sont celles de faster-whisper 1.2.1 : fallback interne de température
0 / 0,2 / 0,4 / 0,6 / 0,8 / 1, seuil compression 2,4, log-probabilité −1,
no-speech 0,6. Beam seul ne garantit donc pas un décodage déterministe. Ces valeurs
n'ont pas été modifiées entre les essais ; une invocation peut effectuer des décodages
internes de secours, sans nouvel appel API. Les versions du runtime sont consignées.

Les références ont été fixées **avant** la transcription dans
`backend/tests/fixtures/whisper_03b.json`. Audio réellement vocal mais **TTS local**,
non voix humaine naturelle : eSpeak NG 1.51 fr-fr à 155 mots/min et Open JTalk 1.11,
NAIST et voix Nitech HTS 1.05. Paquets Ubuntu extraits dans le temporaire, sans
installation système ni TTS cloud. WAV PCM16 mono 16 kHz, marges de 0,5 s.
A7 juxtapose les deux synthèses. A8 combine pause numérique et bruit de souffle
synthétique filtré, graine 3026 ; ce n'est pas un silence acoustique de microphone.
Aucune référence modifiée après observation. Aucune voix/audio binaire publié dans Git.

| Cas | Référence figée | Durée s | SHA-256 WAV |
|---|---|---:|---|
| A1 | Aujourd'hui, j'ai appris que les poulpes possèdent trois cœurs. | 4.344 | 1a6b9961d34801042b079d9ba69a930569c656fe8ab3705a64cc16afdfdd68b3 |
| A2 | J'aimerais comprendre pourquoi certaines étoiles deviennent des supernovas. | 5.070 | 2b2d6206f07fc8c748f806bafa19d4bbe93d8ee9cd9010585f5c9d0f33438157 |
| A3 | Les chauves-souris ne sont pas aveugles. | 3.079 | 03ff097dc012729bfa3ceaca3edd73ab919a705dc315063adac64beda2a21e95 |
| A4 | Le Japon compte quarante-sept préfectures et le mont Fuji culmine à trois mille sept cent soixante-seize mètres. | 6.883 | a5a2960ccf5f0c0441801454f837473a667aca08053531d73be425be7dedfdc8 |
| A5 | Je veux mieux comprendre Kubernetes, les conteneurs Docker et les modèles de langage quantifiés. | 6.040 | 74e7885b7195b28b6e8ca87c0e5a9a205cb5c01bdebf93ab5951ca840ff8d311 |
| A6 | 今日は新しいことを学びました。 | 3.980 | 2568226c5ab22cc8bce2513320a5645e28d0b4d9c4b5d3a7ebd4a99b65c04135 |
| A7 | J'apprends une expression japonaise : 今日は新しいことを学びました。 | 6.141 | ccb49ed92b3a52bf2622c8f6cbff9ae732f05b346e5daf69c6ffb1394edab18f |
| A8 | (aucune parole) | 8.000 | e7cc5b842eb47a233f5b6398f4a96b1318aa8f92cff2cefaeb0dc99ab7c269c1 |

Le registre indépendant `attempts.jsonl` (0600, répertoire 0700 hors Git) réserve
chaque tentative sous verrou et fsync, refuse les doublons et plafonne à **24**.
**24/24 consommées**, y compris erreurs et interruption ; aucune remise à zéro.
Les huit premières tentatives FAST ont échoué : sept incompatibilités PyAV 19.0.2
(`av.open(metadata_errors=...)`), et une sortie enfant absente pour A6 dont la cause
exacte n'est pas établie. Le banc initial a poursuivi après ces erreurs ; il s'arrête
désormais au premier échec. PyAV 16.1.0 est épinglé et le décodage fonctionne.
Ces huit échecs restent comptés. Il n'y a eu ni retry caché ni génération LLM.

Répartition : 1–8 FAST échouées ; 9–16 MEDIUM huit cas ; 17–19 FAST A1/A3/A6 ;
20 diagnostic MEDIUM A3 langue fr ; 21 interruption FAST ; 22 reprise FAST ;
23 Android FAST ; 24 Android MEDIUM. Aucun nouvel essai sans budget supplémentaire.
Les cinq autres cas FAST n'ont donc **aucun résultat valide** : comparaison complète impossible.

## Résultats acoustiques directs

WER : NFKC, minuscules, œ→oe, ponctuation séparée, espaces regroupés, accents conservés.
Levenshtein par mots ; CER sur caractères normalisés sans espaces, utile pour le japonais.
**Les nombres en lettres ne sont pas convertis en chiffres** : A4 reste fidèle au sens
malgré un WER élevé. Un WER peut dépasser 100 % en cas d'ajouts. Japonais WER peu
interprétable sans segmentation ; utiliser CER. Les pourcentages ne remplacent pas
la revue sémantique de Codex ci-dessous, qui n'est pas une revue auditive humaine.
`OK` du moteur signifie sortie reçue, jamais fidélité certifiée.

Temps total = chargement + décodage + inférence dans le processus ; le temps enveloppe
comprend aussi le démarrage Python. RTF = total / durée audio. RSS = maximum du
processus enfant (ru_maxrss), pas allocation du seul modèle ni consommation système totale.

| Cas | Profil | Langue détectée | Chargement s | Décodage s | Inférence s | Total s | Processus s | RTF | RSS Mio | WER % | CER % |
|---|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| A1 | MEDIUM | fr | 3.574 | 0.035 | 16.924 | 20.643 | 21.031 | 4.752 | 1983.0 | 27.3 | 17.3 |
| A2 | MEDIUM | fr | 3.487 | 0.017 | 17.796 | 21.436 | 21.838 | 4.228 | 1975.4 | 0.0 | 0.0 |
| A3 | MEDIUM | la | 3.749 | 0.015 | 102.408 | 106.287 | 106.772 | 34.523 | 3335.3 | 500.0 | 151.5 |
| A4 | MEDIUM | fr | 3.739 | 0.017 | 17.645 | 21.566 | 22.034 | 3.133 | 1981.3 | 42.1 | 46.2 |
| A5 | MEDIUM | fr | 3.364 | 0.016 | 19.127 | 22.610 | 23.038 | 3.743 | 1986.8 | 21.4 | 14.8 |
| A6 | MEDIUM | ja | 3.984 | 0.018 | 18.162 | 22.304 | 22.835 | 5.604 | 1973.5 | 0.0 | 0.0 |
| A7 | MEDIUM | ja | 3.655 | 0.016 | 19.051 | 22.831 | 23.236 | 3.718 | 1993.8 | 83.3 | 68.9 |
| A8 | MEDIUM | en | 4.169 | 0.020 | 8.263 | 12.570 | 13.020 | 1.571 | 1961.7 | 0.0 | 0.0 |
| A1 | FAST | cs | 1.210 | 0.014 | 11.770 | 13.099 | 13.419 | 3.015 | 1243.7 | 100.0 | 71.2 |
| A3 | FAST | fr | 1.030 | 0.015 | 4.986 | 6.135 | 6.410 | 1.993 | 763.9 | 85.7 | 33.3 |
| A6 | FAST | ja | 0.951 | 0.015 | 5.035 | 6.107 | 6.410 | 1.534 | 764.6 | 0.0 | 0.0 |

| Cas | FAST Small : texte / revue | MEDIUM : texte / revue |
|---|---|---|
| A1 | « Ožliže apryk nebo poslednou akoru. » ; **échec**, mauvaise langue cs et sens perdu | « Aujourd'hui, j'ai appris que les poules possèdent un wacker. » ; **échec**, espèce et trois cœurs perdus |
| A2 | Non qualifié (premier essai en erreur) | Référence exacte ; **réussi**, intention préservée |
| A3 | « Les chums sourirent sur pas à meugles. » ; **échec**, négation et sens perdus | Sortie majoritairement en caractères khmers, fragments « vocal / lol / Cultural », langue détectée **la** (latin) ; **échec**, hallucination et négation perdue |
| A4 | Non qualifié | « Le Japon compte 47 préfectures et le Mont Fuji culmine à 3776 mètres. » ; **réussi sémantiquement**, nombres exacts |
| A5 | Non qualifié | « Je veux mieux coupant Kubernetes, l'écouteur Docker et les modèles de langage quantifiés. » ; **échec**, comprendre/conteneurs altérés malgré noms Docker/Kubernetes présents |
| A6 | 「今日は新しいことを学びました。」 ; **réussi** | Même phrase sans ponctuation finale ; **réussi**, CER 0 après normalisation |
| A7 | Non qualifié | « ジャパーズ・エクスペーション・ジャポネーズ 今日は新しいことを学びました » ; **échec**, français remplacé par katakana, japonais conservé |
| A8 | Non qualifié | Texte vide ; **réussi sur ce bruit synthétique seulement**, langue en sans signification sur silence |

Bilan sémantique : FAST **1/3** résultats exploitables, MEDIUM **4/8**. Il ne s'agit
pas de taux de précision généraux ; les cinq cas FAST absents ne sont pas des succès.
Sur les trois cas communs A1/A3/A6, **1/3 chacun**, sans gain démontré de Medium.
Les deux ratent le français synthétique court/négation et réussissent ce seul japonais.

| Agrégat descriptif (échantillons différents) | FAST (3) | MEDIUM (8) |
|---|---:|---:|
| Total moyen s | 8.447 | 31.281 |
| Total médian s | 6.135 | 21.935 |
| RTF moyen | 2.181 | 7.659 |
| Chargement médian s | 1.030 | 3.697 |
| Pic RSS Mio | 1243.723 | 3335.262 |

Ces moyennes **ne constituent pas une comparaison à corpus égal**. Medium A3 a pris
106,29 s pour 3,08 s audio et atteint 3335 Mio RSS. Aucune mesure VRAM d'inférence.
La contrainte CPU/RAM est réelle sur cette machine chargée, sans isoler sa causalité.

## Diagnostics, silence et chargement

Tentative 20 : A3 MEDIUM explicitement `fr`, modèle préchargé dans un banc isolé.
Chargement 3,432 s, appel chaud 10,187 s, processus total 14,825 s, RSS 1970 Mio.
« Les chums ont une soupe à la meugle. » : langue correcte mais négation/sens toujours
perdus (WER 100 %, CER 45,5 %). Impossible d'attribuer l'écart de temps au seul cache :
la langue et le chemin de décodage ont également changé. Pas de test forcé ja restant.
Le chargement Small est environ 1 s, Medium 3–4 s ; l'inférence est prépondérante.
Le cache est limité à une instance du moteur pour ce banc ; **la production conserve
un processus neuf supervisé par travail**, pas de service modèle résident ajouté.

Le préfiltre ne déclare silencieux que le PCM exactement nul ; un signal faible non nul
n'est plus arbitrairement éliminé au seuil historique de 128. Un test déterministe de
faible amplitude protège cette règle, mais ne qualifie pas une vraie voix faible.
VAD peut encore omettre la parole, le fichier original reste disponible. Silence numérique
couvert par les tests standard ; A8 passe sur MEDIUM avec souffle synthétique et pauses.
Silence ambiant réel, souffle réel, faible voix, longues pauses naturelles et FAST A8
restent non qualifiés. Une sortie vide devient NO_SPEECH, aucune capture automatique.

## Pipeline API et interruption réelle

Base SQLite et stockage isolés ; IA désactivée, aucun ancien brouillon/serveur utilisé.
Tentative 21 : upload A1 répété douze fois (52,130 s), travail RUNNING, worker SIGKILL
pendant generate_segments, enfant arrêté par PDEATHSIG, source intacte. Attente réelle
d'expiration du lease (environ 195 s), sans changer horloge ou base pour accélérer.
Tentative 22 : nouveau worker récupère la même tâche, Small réel, résultat READY
persisté avec modèle/révision/paramètres. Deux runs, un seul audio, deux tentatives.
POST répété 200, suppression 204, lecture 404, ancien upload 410. Injection d'un
ancien acquittement après suppression ignorée, sans nouvel appel au modèle.

Temps reprise 17,431 s (dont charge 0,936, décodage 0,019, inférence 16,312).
**Échec acoustique** : une seule phrase « au jubli j'ai appris que les poupes sont
au hacker » sur douze attendues (WER 96,2 %, CER 93,9 %). RTF 0,334 ne prouve donc
pas un débit utile : le modèle a omis presque tout. L'essai caractérise reprise et
absence de résurrection, **pas la fidélité d'une note d'une minute**. Fichiers/processus
isolés supprimés après vérification ; corpus/modèles et journal privé conservés.

## Android 15 : vraie inférence, audio importé

RMX3834, serial 0N14A15I24100733 ; APK debug installé avec -r, sans effacement.
Le volume média est nul : le banc refuse de lancer une boucle haut-parleur/microphone
inaudible, sans modifier les réglages globaux. Aucune intervention physique reçue.
**Pas de nouvel enregistrement microphone qualifié en 03B**, ni voix humaine naturelle.
Les contrôles micro du Sprint 03 restent des preuves distinctes.

Tentatives 23 FAST et 24 MEDIUM : fichier vocal TTS A1 importé dans le stockage privé
et Room, consentement de test, upload initial hors ligne, arrêt réel du processus,
persistance du fichier/file, backend rétabli, vrai worker Whisper, texte affiché dans
le champ éditable. Correction par ACTION_SET_TEXT, clic Approver, double approbation,
exactement une capture et synchronisation vérifiées. Source SHA-256, transcription
initiale et texte corrigé restent associés jusqu'à suppression ciblée des fixtures.
Les listes d'UUID préexistants sont vérifiées intactes ; seules fixtures supprimées,
configuration/jeton et ADB reverse de test retirés. Aucune ancienne note envoyée.

| Profil | Total moteur s | Charge s | Inférence s | Résultat acoustique brut |
|---|---:|---:|---:|---|
| FAST | 13,010 | 1,171 | 11,673 | Langue cs, « Ožliže apryk nebo poslednou akor. » : incorrect |
| MEDIUM | 20,141 | 3,722 | 16,256 | Langue fr, « les poules possèdent un wacker » : incorrect |

Les assertions du parcours technique passent, **la fidélité acoustique échoue**.
Correction humaine indispensable. Android utilise désormais la langue détectée, sans
imposer la langue de l'interface à l'upload. Limite : si la détection est erronée
(cs ici), corriger le texte en français ne corrige pas encore automatiquement sa
métadonnée de langue ; prévoir une confirmation manuelle avant usage multilingue régulier.

## Décision et suite

- Notes de 10–30 s : FAST est le candidat économique pour la prochaine qualification,
  **pas une recommandation de fidélité française validée**. Tester voix humaine naturelle,
  français explicite et auto avec de nouveaux consentements/budget ; confirmer la langue.
- Notes de 1–2 min : aucun profil recommandé sur ces preuves ; l'essai répété a omis
  l'essentiel. Faire un récit naturel fixé et vérifier les omissions avant usage quotidien.
- Japonais : FAST suffit sur l'unique phrase TTS correcte, Medium n'apporte aucun gain
  démontré ; ne pas extrapoler aux accents, à la parole naturelle ou au mélange fr/ja.
- Machines disponibles : CPU INT8 effectivement utilisable sur ce i5, Small plus économe ;
  Medium possible mais plus lent et pic 3,3 Gio. Les autres PC/GPU 4 Go ne sont pas testés.
- **Pilote vocal complet non qualifié** : pipeline réel fiable sur les scénarios testés,
  moteur acoustique trop variable et voix naturelle non évaluée. Conserver approbation
  et fichiers sources ; ne pas démarrer Sprint 04 sur une promesse de fidélité acquise.

Avant Sprint 04 : comparaison FAST complète, voix humaines fr/ja autorisées, microphone
réel audible, faible voix/bruit/pause, choix/confirmation de langue et contrôle des
omissions. Aucun nouveau modèle, cloud ou budget LLM suggéré implicitement. Nouvelle
campagne locale requiert un budget explicite ; les 24 tentatives restent définitivement comptées.
Le registre, les sorties détaillées et fichiers restent hors Git sous /tmp et sont
copiés en sauvegarde privée 0600 dans `artifacts/qualification/whisper-03b` (ignoré).
Cette copie n’est pas un nouveau budget ni un registre à réinitialiser. Le rapport publie les références,
hashes, paramètres et résultats synthétiques nécessaires sans audio ni secret.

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
