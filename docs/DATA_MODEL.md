# Modèle de données

## Persisté maintenant

Android RawCapture : id UUID (clé primaire), originalText exact, createdAt epoch ms,
language fr/en, processingStatus=saved. Un statut saved signifie uniquement sauvegarde
locale, jamais extraction IA terminée. Base Room version 1. Le schéma KSP réellement généré est
versionné dans `android/app/schemas/com.nikodindon.memopousse.data.CaptureDatabase/1.json`.

Serveur captures : id UUID, original_text immutable, text modifiable, language,
created_at et updated_at UTC ISO 8601, revision entière commençant à 1. Les mises
à jour et suppressions exigent la révision courante. L'heure serveur décrit son
insertion ; la date de capture appareil devra être ajoutée au futur protocole.
Le propriétaire est implicite (un déploiement mono-utilisateur). Aucun champ owner
fourni par le client n'est accepté.

Export commun version 1 : objet schema_version=1 et tableau captures avec id,
original_text, text, language, created_at, updated_at, revision. Android exporte
text=original_text et revision=1, car il ne propose pas encore d'édition. Le format
est portable ; aucun import n'est actuellement disponible. Les exports restent privés.

## Évolution prévue, pas de tables vides

RawCapture pourra recevoir type, référence audio, état transcription/extraction,
versions et erreurs structurées. KnowledgeItem, ExplorationTopic et PersonalNote
pointeront tous vers la source. Les suppressions doivent respecter la provenance
et permettre une suppression complète explicitement choisie.

ReviewCard pointe vers KnowledgeItem. ReviewState stocke l'état local du planificateur,
ReviewEvent son historique immutable, sa version, le rappel autodéclaré et les
corrections d'évaluation. KnowledgeRelation relie les éléments ; Recommendation
stocke seulement des ressources vérifiées. Aucune donnée LLM n'écrase la source.

Ajouter les migrations explicites à chaque évolution. Pas de destructiveMigration.
Ne pas confondre une modification du texte canonique avec la correction d'un original.
