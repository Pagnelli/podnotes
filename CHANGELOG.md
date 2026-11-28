# Journal des versions

Les APK de l'édition publique sont publiés dans les [Releases](https://github.com/Pagnelli/podnotes/releases).
L'application vérifie elle-même, toutes les 6 heures au plus, si une version plus récente y est disponible.

## 1.8 — 28 novembre 2026 : première édition publique

- **Nom d'application distinct** (`org.agnelli.podnotes.libre`).
- **Assistant au premier lancement**, en trois écrans :
  - ce que fait PodNotes ;
  - « notes seules » ou « notes, voix et texte », puis les options ;
  - des émissions à cocher et les modèles à installer en Wi-Fi.
  Les autorisations (notifications, micro) sont demandées à la fin, une fois leur usage expliqué.
- **Fonctions à cocher** (Réglages › Écoute › Fonctions) : transcription, intelligence artificielle, personnes
  suivies, dossier partagé. Une fonction décochée disparaît des écrans ; rien n'est effacé.
- **Réglages prudents par défaut** :
  - touche des écouteurs désactivée ;
  - Wikipédia désactivé ;
  - aucune réponse automatique d'une IA en ligne ;
  - « Qui parle ? » lancé de lui-même seulement avec l'IA du téléphone ;
  - envoi des MP3 vers le dossier partagé désactivé.
- **Confirmation avant tout téléchargement de modèle**, avec sa taille et un avertissement en données mobiles. Une
  note vocale ne déclenche plus le téléchargement de Whisper : l'enregistrement est gardé.
- **Aucun abonnement imposé** : quelques suggestions à cocher.
- **Radio France** : les émissions se trouvent sans clé par la recherche ordinaire (flux RSS publics). Une clé
  personnelle, facultative, se saisit dans Réglages › Émissions › Radio France. Elle ajoute les chaînes, les
  invités de chaque épisode et la recherche des personnes suivies.
- **Mises à jour** : l'application lit les Releases de GitHub.
- **Sécurité** : la clé du dossier partagé est désormais chiffrée dans le coffre Android, comme les clés d'API.
  Elle est enregistrée au bouton « Vérifier », plus à chaque touche.

## 1.7 et avant

Versions de la maison, publiées en source seulement : écoute, notes horodatées, diarisation et transcription
sur le téléphone, mémoire des voix, IA locale ou en ligne, personnes suivies, dossier partagé.
