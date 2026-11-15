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
aucune protection n’a été désactivée. Le téléphone est autorisé mais verrouillé.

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
- 19 tests Room/Keystore/sécurité réussis sur RMX3834 / Android 15,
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

Le nouveau formulaire Compose n’a pas été piloté visuellement car le téléphone
reste verrouillé. Son vrai ViewModel (validation, chiffrement, test et oubli) et le
chemin réseau ont été exercés par instrumentation, sans contourner le verrouillage.
Pas de reboot physique, disque plein réel, matrice API 26→36 ou serveur Tailscale
personnel testé. Le guide HTTPS est prêt ; aucune infrastructure personnelle modifiée.
WorkManager reste soumis aux délais Android/OEM ; aucune minute de reprise garantie.
Les conflits attendent une décision de l’opérateur, sans téléchargement/fusion.
Les tombstones et les lignes masquées doivent être conservés jusqu’à résolution.

Aucun sprint LiteLLM/Whisper/audio/quiz/FSRS/rappels commencé. Prochaine étape :
validation visuelle facultative des paramètres sur téléphone déverrouillé, puis
configuration d’un serveur HTTPS privé sous contrôle du propriétaire. Ne pas lancer
un nouveau sprint majeur sans autorisation.
