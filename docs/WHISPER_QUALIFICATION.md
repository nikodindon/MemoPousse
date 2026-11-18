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

# Qualification Whisper — état Sprint 03B

17 novembre 2026 : **inférence locale réelle démontrée, qualification acoustique
incomplète et défavorable à une validation quotidienne générale**.

Small et Medium multilingues Systran effectivement chargés en CPU INT8 dans un
venv isolé. Corpus vocal TTS local français/japonais fixé avant essai, sans voix
privée ni cloud. Budget 24/24 consommé, erreurs comprises. MEDIUM produit huit
résultats (quatre fidèles au sens), FAST seulement trois résultats valides (un fidèle).
Il manque cinq résultats FAST : aucune comparaison globale équilibrée revendiquée.

Les deux réussissent l'unique japonais synthétique, mais échouent sur une négation
française et altèrent plusieurs mots/sens. MEDIUM ne démontre aucun gain sur les
trois cas communs ; plus lent et jusqu'à 3335 Mio RSS. Silence/bruit synthétique
sans parole sur MEDIUM : texte vide. Ambiance réelle, faible voix et notes naturelles
longues restent non qualifiées. WER/CER et revue sémantique détaillés dans le
[rapport reproductible](WHISPER_SMALL_MEDIUM_BENCHMARK.md).

API/file/worker Small réels : interruption en pleine génération, expiration réelle
du lease et reprise réussies. Deux parcours sur Android 15 avec audio TTS importé,
vrais modèles, correction, approbation atomique, sync et nettoyage ciblé réussis.
Ce n'est pas un nouvel enregistrement microphone ni une qualification de voix humaine :
le banc haut-parleur/micro est bloqué par volume média nul, sans modifier le téléphone.
La fidélité brute de ces deux transcriptions échoue malgré le succès technique.

## Installation et protections

`pip install './backend[whisper]'` installe les versions qualifiées : faster-whisper
1.2.1, CTranslate2 4.9.0, **PyAV 16.1.0**. PyAV 19 a provoqué des erreurs de décodage ;
les tentatives échouées restent comptées. FFmpeg/FFprobe sont nécessaires.
Le runtime requiert un répertoire local complet (model.bin, config.json, tokenizer.json),
`local_files_only=True`, aucun téléchargement implicite. Ne jamais committer les poids.
Le label de profil ne télécharge ni ne sélectionne un modèle automatiquement.
Voir [configuration](AUDIO_PIPELINE.md#profils-administratifs-03b).

Le budget initial est épuisé. Ne pas relancer les bancs réels sans nouveau budget,
ni Qwen/ERNIE/cloud. Les tests standard utilisent des doubles sans modèle installé.
Une transcription reste un brouillon jusqu'à approbation, source toujours conservée.
PR ouverte tant que les défauts/limites majeurs ne sont pas qualifiés. Aucun modèle
STT LiteLLM n'a été identifié, les alias chat/cloud ne sont pas des moteurs Whisper.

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
