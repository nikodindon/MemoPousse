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

# Qualification 03C-FR-v2 — voix française du propriétaire

Protocole révisé explicitement par le propriétaire le 18 novembre 2026. Les essais
TTS/japonais sont suspendus, pas réaffectés. Huit tentatives principales seulement,
dans le plafond 03C de vingt ; 03B reste définitivement 24/24. Aucun retry/concurrence,
cloud/Qwen/LiteLLM, GPU ou modification des services personnels. PR #25 reste brouillon.

## Préenregistrement avant inférence

Références et critères : `backend/tests/fixtures/whisper_03c_french_v2.json`.
SHA-256 protocole : c3f285ca0234f587e933af6e46b3c363c6e9a8650f9e9521dc6e21cc5dbad417.
L'approbation privée de portée autorise les huit IDs FR2-H1-FAST à FR2-H4-MEDIUM.
Une approbation du corpus distincte est liée au protocole et au hash du corpus :
bc1bd50ffb539e8b9478229f07064d1c3df4e9d63e72990427a569a10d246b5c.
Anciennes approbations/plans/journaux conservés, jamais remplacés silencieusement.

Le propriétaire a démarré et arrêté chaque enregistrement dans MemoPousse debug,
puis confirmé séparément H1, H2, H3 et H4 écoutés et complets. Les références sont
fixées avant toute sortie ASR, sans déviation signalée. Revue auditive **du propriétaire**,
pas revendiquée comme une écoute de Codex. Consentement limité aux clips de test
français pour la qualification locale ; aucune autre voix/ancienne note réutilisée.

Téléphone confirmé : 0N14A16I24104423, RMX3834 Android 15 (remplace pour cette session
le serial historique 0N14A15I24100733). Debug initialement absent ; installation -r,
42 Go libres, aucune ancienne découverte ni brouillon dans cette application debug.
Paramètres inspectés : serveur non configuré, sync désactivée ; enregistrement local
seulement, micro jamais activé par l'agent. Chaque UUID nouveau est copié via run-as
vers le dossier privé ignoré `artifacts/qualification/whisper-03c-french-v2` (0700/0600).
Les originaux téléphoniques et copies ne seront pas supprimés sans accord du propriétaire.

| Clip | Durée réelle s | Écouté / référence confirmée | Format | Pic dBFS | Écrêtage détecté |
|---|---:|---|---|---:|---:|
| H1 | 9,497 | Oui / Oui | AAC mono 44,1 kHz | −10,36 | 0 |
| H2 | 9,009 | Oui / Oui | AAC mono 44,1 kHz | −10,68 | 0 |
| H3 | 11,378 | Oui / Oui | AAC mono 44,1 kHz | −11,30 | 0 |
| H4 | 43,050 | Oui / Oui | AAC mono 44,1 kHz | −10,15 | 0 |

H4 est conservé à sa durée réelle, sans répétition pour atteindre artificiellement
45–60 s. SHA-256, RMS et métadonnées détaillées sont figés dans le corpus privé.
Les décodages FFmpeg/PyAV vers 16 kHz ont le même nombre d'échantillons, différence
maximale 0,0000152587890625 (demi-LSB PCM16) : différence d'arrondi de décodage AAC,
pas identité bit-à-bit revendiquée pour ces sources compressées.

## Comparaison prévue

Ordre H1 Small, H1 Medium, H2 Small, H2 Medium, H3 Small, H3 Medium, H4 Small,
H4 Medium. Même fichier original par paire ; français explicite, CPU INT8, deux
threads, beams 1/5, VAD activé, contexte précédent désactivé, fallback 1.2.1 inchangé.
Réévaluation RAM avant chaque Medium, minimum de 4 Gio disponible pour le banc.
Le runner `scripts/whisper-human03c.py` contrôle les deux empreintes, les quatre
approbations d'écoute, l'ordre, le sous-plafond huit et le registre partagé 03C/20.
Il enregistre les erreurs comme tentatives dépensées, sans retry. Résultats à venir ;
ne pas interpréter une sortie techniquement reçue comme fidélité sémantique validée.

## Historique — premiers résultats et blocage réseau avant H2

Deux tentatives dépensées sur huit, deux sur vingt au registre partagé 03C ; les
24 tentatives 03B sont inchangées. H1 Small : 16,737 s, WER 17,65 %, CER 11,63 %,
« les poules peuvent posséder trois coeurs » au lieu de « les poulpes possèdent trois
cœurs » : erreur de sens, pas de validation globale. H1 Medium : 50,490 s, WER/CER 0
après normalisation, espèce et trois cœurs conservés. Un seul clip ne qualifie pas
la voix quotidienne ni le récit long. Fichiers et sorties complètes gardés privés.

H2 Small est prévu comme troisième réservation via la vraie API/worker et l'upload
Android, pas comme appel E2E gratuit. Instrumentation opt-in `HumanVoiceE2eTest` :
configuration locale et consentement au seul UUID H2 réussis. Le téléphone ne déclare
aucun réseau actif : WorkManager n'a pas lancé l'upload. Après attente, le backend de
test et son ADB reverse ont été arrêtés ; aucun appel modèle H2, aucune tentative
consommée pour cette attente réseau. L'audio et le travail Android restent conservés.
La reprise `--resume` réutilise la même base, le même port/jeton et le même UUID, sans
recréer ni retranscrire. Une connexion réseau du téléphone est demandée au propriétaire,
sans changement global par l'agent. Les six autres essais restent à exécuter, dans
l'ordre figé ; aucun résultat final ni réussite du pilote vocal revendiqué.

## Bilan du comparatif — huit sorties réelles, 18 novembre 2026

**8/8 tentatives exécutées, 8 réponses, aucun retry ni appel supplémentaire.**
Le registre 03C est à 8/20 ; les douze autres appels ne sont pas réaffectés ni consommés.
03B reste à 24/24. Même corpus et français explicite pour les deux modèles, ordre
préenregistré respecté. Origines et copies des quatre M4A revérifiées par SHA-256 après
inférence : inchangées, non supprimées. Aucun service cloud/Qwen/LiteLLM appelé.

Machine confirmée : i5-8300H 2,30 GHz, 4 cœurs / 8 threads, 15 Gio RAM, swap 2 Gio
saturée. Aucun GPU utilisé. faster-whisper 1.2.1, CTranslate2 4.9.0, PyAV 16.1.0,
ONNX Runtime 1.32.0, mêmes révisions Systran que 03B. Processus neuf supervisé par
appel ; pas de cache de modèle résident. Charge système non isolée, temps observés
sur cette machine et non garanties pour d'autres PC.

### Mesures par clip

WER/CER : normalisation 03B inchangée (NFKC, minuscules, œ→oe, ponctuation/espaces,
accents conservés, pas d'équivalence automatique chiffres/lettres). CER sans espaces.
Les références auditives sont celles confirmées par le propriétaire **avant** ASR.
Revue ci-dessous par Codex sur les textes, distincte de l'écoute humaine des sources.
Pas de référence réécrite après sortie. Le WER ne représente pas une probabilité de
fidélité : une substitution de mot peut changer une idée entière.

| Test | Small WER / CER | Medium WER / CER | Meilleur au sens |
|---|---:|---:|---|
| H1 | 17.65 % / 11.63 % | 0.00 % / 0.00 % | Medium : poulpes et trois cœurs fidèles |
| H2 | 9.09 % / 4.42 % | 4.55 % / 4.42 % | Égalité : négation correcte, terme écholocation à corriger dans les deux |
| H3 | 10.71 % / 2.01 % | 10.71 % / 2.01 % | Égalité : noms techniques corrects, pluriels changés dans les deux |
| H4 | 5.11 % / 1.41 % | 0.73 % / 0.14 % | Medium : souhait et sommeil préservés, corrections importantes pour Small |

| Test / profil | Audio s | Chargement s | Décodage s | Inférence s | Total moteur s | Processus s | RTF | Pic RSS Mio | Segments |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| FR2-H1-FAST | 9.497 | 4.463 | 0.078 | 11.614 | 16.737 | 20.290 | 1.762 | 762.4 | 2 |
| FR2-H1-MEDIUM | 9.497 | 13.425 | 0.081 | 36.410 | 50.490 | 52.032 | 5.316 | 1994.1 | 2 |
| FR2-H2-FAST | 9.009 | 4.967 | 0.077 | 11.789 | 17.374 | 19.260 | 1.928 | 763.3 | 2 |
| FR2-H2-MEDIUM | 9.009 | 14.243 | 0.117 | 39.898 | 54.820 | 56.445 | 6.085 | 2009.8 | 2 |
| FR2-H3-FAST | 11.378 | 4.688 | 0.091 | 11.855 | 17.283 | 18.552 | 1.519 | 762.8 | 2 |
| FR2-H3-MEDIUM | 11.378 | 13.018 | 0.091 | 39.287 | 52.944 | 54.544 | 4.653 | 2017.2 | 2 |
| FR2-H4-FAST | 43.050 | 4.435 | 0.203 | 26.627 | 31.849 | 33.858 | 0.740 | 826.6 | 9 |
| FR2-H4-MEDIUM | 43.050 | 12.688 | 0.203 | 97.978 | 111.405 | 113.816 | 2.588 | 2216.7 | 9 |

H2 FAST passe via la **vraie API/worker séparé**, avec le même fichier exact déjà
copié pour Medium ; les sept autres appels passent par le banc direct en enfant neuf.
Le total moteur est comparable ; le temps processus H2 inclut aussi supervision,
vérification du fichier et décodage de contrôle. RSS H2 mesuré sur les enfants du
worker lancé pour une seule tâche ; autres RSS sur le processus enfant direct.
Aucune concurrence d'inférence, aucun build lourd pendant les appels.

### Agrégats sur quatre fichiers identiques

| Mesure | Small FAST | Medium |
|---|---:|---:|
| Temps moyen s | 20.811 | 67.415 |
| Temps médian s | 17.328 | 53.882 |
| WER moyen par clip % | 10.640 | 3.997 |
| WER regroupé, pondéré par mots % | 7.353 | 2.451 |
| CER regroupé % | 2.652 | 0.852 |
| RTF moyen par clip | 1.487 | 4.661 |
| RTF regroupé, pondéré par durée | 1.141 | 3.697 |
| Pic RSS Mio | 826.590 | 2216.676 |

Éditions de mots regroupées : Small 15/204, Medium 5/204. Moyennes descriptives, pas de fiabilité statistique générale. Medium prend environ 3.24 fois le temps de Small sur cette session.

Le WER H2 inférieur de Medium tient en partie à « écolocalisation » en un mot plutôt
que « éco-localisation » en deux tokens : **ce n'est pas un gain de sens démontré**.
Les deux manquent le mot de référence écholocation. Sur H3, sorties strictement identiques.
Toutes les langues retournées sont fr ; avec language=fr, cette valeur n'est **pas une
mesure indépendante de détection automatique**. Pas de passe auto sur ces voix : on
ne peut attribuer le gain face à 03B à la seule langue forcée ou à la seule voix humaine.

### Couverture, VAD et H4

**H4 FAST** : 9 segments, 1.78–6.78, 6.78–11.78, 11.78–17.78, 17.78–23.78, 23.78–26.78, 26.78–32.02, 32.02–36.50, 36.50–41.02, 41.02–41.90 s. Union des segments 40.12 s (93.2 % des 43.050 s audio), durée conservée après VAD 41.274 s. Gaps hors segments : 0.00–1.78, 41.90–43.05 s.

**H4 MEDIUM** : 9 segments, 1.78–6.78, 6.78–11.78, 11.78–17.78, 17.78–23.78, 23.78–26.78, 26.78–31.18, 31.18–36.02, 36.02–40.30, 40.30–41.90 s. Union des segments 40.12 s (93.2 % des 43.050 s audio), durée conservée après VAD 41.274 s. Gaps hors segments : 0.00–1.78, 41.90–43.05 s.


Les deux couvrent le récit du premier au dernier thème, sans phrase entière manquante
ni répétition inventée repérée. Segments contigus ≠ preuve de présence de chaque mot :
les pauses et timestamps du modèle ne sont pas un alignement phonétique indépendant.
Le VAD écarte surtout les marges initiales/finales ; aucune modification de VAD faite.
Tous les segments des huit sorties indiquent température 0 : le fallback configuré
n'a pas utilisé de température supérieure sur ces cas. Cela ne garantit pas toutes
les prochaines générations ni n'explique rétrospectivement les échecs TTS.

**Small H4** : ne garantit pas forcément, sans vérifier, incertitude « apparemment »
et questionnement sont conservés ; mais « J'aimerais comprendre » devient « Je vais
me récomprendre », et « sommeil » devient « sommet ». Ces substitutions altèrent des
idées malgré WER 5,11 %. « des choses »→« les choses » et « revoirs » sont plus mineurs.
**Medium H4** : souhait de comprendre et sommeil corrects, tous les thèmes conservés ;
seul « des choses »→« les choses » dans les mots normalisés (WER 0,73 %). Pas d'omission
majeure repérée à la comparaison textuelle. Ce n'est pas une validation acoustique
indépendante de l'oreille du propriétaire, ni une garantie pour tout récit long.

### Références et transcriptions brutes

Les textes ci-dessous sont les seules phrases synthétiques de test dictées par le
propriétaire ; les fichiers de voix, bases, secrets et journaux bruts restent hors Git.

**H1 — référence figée avant ASR**

> Aujourd'hui, j'ai appris que les poulpes possèdent trois cœurs. Je trouve cet animal vraiment fascinant.

**FAST — sortie brute**

> Aujourd'hui, j'ai appris que les poules peuvent posséder trois coeurs. Je trouve cet animal vraiment fascinant.

**MEDIUM — sortie brute**

> Aujourd'hui, j'ai appris que les poulpes possèdent trois cœurs, je trouve cet animal vraiment fascinant.

**H2 — référence figée avant ASR**

> Contrairement à une idée reçue, les chauves-souris ne sont pas aveugles. Elles peuvent voir, même si elles utilisent aussi l'écholocation.

**FAST — sortie brute**

> Contrairement à une idée reçue, les chauves souris ne sont pas aveugles. Elles peuvent voir, même si elles utilisent aussi l'éco-localisation.

**MEDIUM — sortie brute**

> Contrairement à une idée reçue, les chauves-souris ne sont pas aveugles. Elles peuvent voir, même si elles utilisent aussi l'écolocalisation.

**H3 — référence figée avant ASR**

> Sur mon ordinateur Linux, j'utilise Docker pour faire tourner plusieurs services. Je m'intéresse aussi aux modèles de langage quantifiés, à Whisper et aux cartes graphiques Nvidia.

**FAST — sortie brute**

> Sur mon ordinateur Linux, j'utilise Docker pour faire tourner plusieurs services. Je m'intéresse aussi au modèle de langage quantifié, à Whisper et aux cartes graphiques Nvidia.

**MEDIUM — sortie brute**

> Sur mon ordinateur Linux, j'utilise Docker pour faire tourner plusieurs services. Je m'intéresse aussi au modèle de langage quantifié, à Whisper et aux cartes graphiques Nvidia.

**H4 — référence figée avant ASR**

> Aujourd'hui, je me suis intéressé à la façon dont notre cerveau mémorise les nouvelles informations. J'ai découvert que répéter quelque chose plusieurs fois ne garantit pas forcément qu'on va le retenir longtemps. Apparemment, il est aussi important de laisser du temps entre les révisions et d'essayer de retrouver soi-même les informations. Je trouve cette idée intéressante, parce que j'ai souvent tendance à relire des choses sans vérifier si je les ai vraiment comprises. J'aimerais comprendre comment fonctionne la mémoire à long terme, et pourquoi certains souvenirs restent très précis pendant des années alors que d'autres disparaissent rapidement. Je me demande également si le sommeil joue un rôle important dans ce processus. Ce serait intéressant de pouvoir utiliser une application pour organiser ces découvertes et les revoir au bon moment.

**FAST — sortie brute**

> Aujourd'hui, je me suis intéressé à la façon dont notre cerveau mémorise les nouvelles informations. J'ai découvert que répéter quelque chose plusieurs fois ne garantit pas forcément qu'on va le retenir longtemps. Apparemment, il est aussi important de laisser du temps entre les révisions et d'essayer de retrouver soi-même les informations. Je trouve cette idée intéressante, parce que j'ai souvent tendance à relire les choses sans vérifier si je les ai vraiment comprises. Je vais me récomprendre comment fonctionne la mémoire à long terme, et pourquoi certains souvenirs restent très précis pendant des années alors que d'autres disparaissent rapidement. Je me demande également si le sommet joue un rôle important dans ce processus. Ce serait intéressant de pouvoir utiliser une application pour organiser ces découvertes et les revoirs au bon moment.

**MEDIUM — sortie brute**

> Aujourd'hui, je me suis intéressé à la façon dont notre cerveau mémorise les nouvelles informations. J'ai découvert que répéter quelque chose plusieurs fois ne garantit pas forcément qu'on va le retenir longtemps. Apparemment, il est aussi important de laisser du temps entre les révisions et d'essayer de retrouver soi-même les informations. Je trouve cette idée intéressante parce que j'ai souvent tendance à relire les choses sans vérifier si je les ai vraiment comprises. J'aimerais comprendre comment fonctionne la mémoire à long terme et pourquoi certains souvenirs restent très précis pendant des années alors que d'autres disparaissent rapidement. Je me demande également si le sommeil joue un rôle important dans ce processus. Ce serait intéressant de pouvoir utiliser une application pour organiser ces découvertes et les revoir au bon moment.

### Parcours Android et état de clôture

Reprise après connexion réseau du téléphone : l'original H2 a réellement été uploadé
par WorkManager vers l'API loopback isolée, avec UUID/SHA/consentement. Worker Small
réel, une seule réservation (troisième des huit), résultat READY durable puis reçu
dans Room et affiché dans le champ éditable H2. ADB reverse, aucun cloud. Les trois
autres brouillons restent locaux sans autorisation d'envoi.

**Correction et approbation humaines H2 désormais vérifiées.** Le propriétaire a
corrigé puis approuvé sur le téléphone. L'API temporaire avait expiré : redémarrage
**HTTP seulement**, même port/base/jeton, sans worker ni chargement Whisper, puis
vérification ciblée Room/API/SQLite. Les preuves ci-dessous clôturent le parcours
technique ; elles ne transforment pas huit exemples en fiabilité générale. Aucun
nettoyage de voix autorisé ni effectué, aucun nouvel appel ASR.

### Recommandation, limites et réponses

1. **Small comprend-il cette voix ?** Oui, globalement exploitable comme brouillon,
   négation et noms techniques conservés, mais erreurs de sens sur H1/H4. Il ne suffit
   pas pour une sauvegarde fidèle sans relecture/écoute et correction obligatoire.
2. **Medium améliore-t-il ?** Oui sur H1 et surtout H4 ; aucun gain de sens sur H2/H3.
   WER regroupé plus bas, coût environ trois fois supérieur et mémoire supérieure.
3. **Français forcé ?** Il empêche la sélection d'une autre langue dans cette campagne,
   mais aucune comparaison auto/fr sur ces fichiers : pas de preuve causale isolée.
4. **H4 sans omissions majeures ?** Medium conserve les thèmes et phrases repérés ;
   Small aussi sur la structure, avec deux substitutions de sens importantes. La
   vitesse seule ou les neuf segments ne prouvent jamais une transcription fidèle.
5. **Pilote vocal ?** Résultats acoustiques favorables à un **pilote français supervisé**,
   sans fiabilité générale garantie ; correction/approbation/sync H2 et capture unique
   désormais vérifiées. PR maintenue brouillon jusqu'à l'examen du propriétaire.

Pour les notes rapides : Small avec écoute et correction systématiques ; pour priorité
fidélité et récit long : Medium, en acceptant environ 111 s pour le récit de 43 s sur
ce CPU. Pas d'avantage automatique de Medium sur tous les mots spécialisés. Aucun
profil recommandé pour import sans contrôle humain. Un seul locuteur, quatre clips,
pièce calme ; pas de bruit, autres accents, deux minutes, japonais ou multi-appareils
qualifiés. Le silence 03B n'est pas requalifié par cette campagne. Pas de nouveaux
appels pour optimiser temps/lexique sans affectation autorisée ; pas de Sprint 04.

## Preuves du parcours Android complet après approbation humaine

Contrôle effectué le 2026-11-18T13:21:49.141625+00:00 (UTC). Téléphone 0N14A16I24104423,
application debug de la session. Aucune réinstallation destructive ni lecture d'une
ancienne note : initialement zéro découverte et zéro audio dans cette application.
Les contrôles lisent l'UUID H2 explicitement autorisé et des comptes SQL, pas le contenu
d'autres notes. Les autres applications et le téléphone historique ne sont pas touchés.

| Preuve | Valeur observée |
|---|---|
| UUID audio H2 | `9267d6ae-ae68-4f7b-9eab-965ab832448c` |
| UUID capture | `052c3c0d-0d0a-4861-b94d-7f24c8d80b89` |
| Room capture active / ligne au même UUID | 1 / 1 |
| Association audio→capture | 1 |
| Room brouillons audio conservés | 4 |
| État audio / synchronisation | APPROVED / SYNCED |
| Outbox pour cette capture | absente, envoi acquitté |
| Backend captures / audios / exécutions STT H2 | 1 / 1 / 1 |
| Révision distante et locale connue | 1 / 1 |
| Approbation répétée | même UUID, même texte, aucun doublon |
| Modèle / moteur | Systran/faster-whisper-small / faster_whisper |
| Révision du modèle | `536b0662742c02347bc0e980a01041f333bce120` |
| Paramètres | FAST, CPU INT8, threads 2, beam 1, VAD actif, tâche transcribe, contexte précédent désactivé |
| Empreinte fournisseur Room/API | `284d528a362e46221295acc803cc5927e3dfc5718946f993f3c83accf2a71a86` |
| SHA-256 texte corrigé UTF-8 | `4636cba148fbc7244ff5b8511b452d59e60928a88dd138f3eb4cbd182b175044` |

Texte approuvé, strictement identique dans `editedText`, `RawCapture.originalText`
et les champs API `original_text` / `text` (accents et ponctuation préservés) :

> Contrairement à une idée reçue, les chauves souris ne sont pas aveugles. Elles peuvent voir, même si elles utilisent aussi l'écholocation.

Le texte STT initial contenant « éco-localisation » est toujours conservé séparément
dans Room et sur l'audio backend ; la correction ne l'a pas remplacé. Langue demandée,
langue retournée et langue de la capture : fr. La valeur retournée n'est toujours pas
revendiquée comme détection indépendante sous langue forcée.

| Clip | UUID audio inchangé | SHA-256 original téléphone = copie = empreinte figée |
|---|---|---|
| H1 | `31f63258-7a0d-4a8f-b7a1-834f2107760e` | `2db359f83466a2d1e7e39885adebc581db70c6f8b7fd9dfebe3e55dc04d2ac1a` |
| H2 | `9267d6ae-ae68-4f7b-9eab-965ab832448c` | `d6f94fbcaa8ee32664c19bdf8f60bb05949692501c3d5560af49a65d9a4cb158` |
| H3 | `f2d43d66-4f81-4f4c-9c12-676dbc73d275` | `63f7037732024b2b49a0e8625936fd9ad6e9dc90f64e19e3ea5b0729f892a240` |
| H4 | `d76b129b-98bb-4e25-aafc-3376b2b85f24` | `5674a1a2b67f3ff5e7e83e7d49db62b9abab20f9f5d0d1089b1832721df6be68` |

Les quatre fichiers sont présents après les contrôles. L'empreinte du corpus figé
reste identique à l'approbation ; ni référence ni fichier source modifié après sortie
Whisper. H1/H3/H4 n'ont pas été envoyés par Android ; seules leurs copies explicitement
approuvées ont servi aux comparaisons locales déjà comptées. H2 seul a traversé l'API.

Budget : **8/20 inchangé**, sous-plafond français **8/8 épuisé**. SHA-256 du journal
avant et après toute cette vérification : `1afeb6f7c2c728ca3fe8d890a68c2a70b78378de9055e5f6bd724fc5d5a49a88`.
Le registre 03B demeure à 24/24 et identique à sa copie conservée. Une seule exécution
STT backend pour H2, aucune nouvelle réservation ni reprise d'inférence. L'environnement
HTTP de contrôle ne possède pas faster-whisper ; aucune commande worker exécutée.

Instrumentation ciblée : phase status réussie, retrait des seuls paramètres du serveur
de test puis nouvelle phase status réussie. Les deux snapshots Room sont identiques,
confirmant capture unique, texte, provenance et quatre audios inchangés après répétition
idempotente et restauration des paramètres initiaux. Tunnel retiré et API de contrôle
arrêtée après état SYNCED ; base/backend audio conservés privés pour examen. Aucun audio,
aucune capture approuvée supprimés. Preuves JSON/logs 0600 sous le dossier ignoré de
qualification ; aucun secret ni binaire voix publié. PR #25 reste brouillon, sans fusion.
