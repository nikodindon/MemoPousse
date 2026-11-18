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
