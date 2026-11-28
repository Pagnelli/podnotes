# Mode d'emploi de PodNotes

PodNotes sert à écouter des podcasts en prenant des notes, puis à retrouver qui disait quoi au moment de chaque
note. Toute l'application fonctionne **sur le téléphone, sans serveur** : séparation des voix, transcription,
mémoire des voix et notes. Le dossier partagé (dernier chapitre) est un complément facultatif.

## Avant de commencer

- **Android 8 ou plus récent.** Pour la transcription, un téléphone récent avec 6 Go de mémoire vive ou plus
  donne un temps de calcul confortable.
- **Place libre.** Les modèles de calcul se téléchargent une fois, à la demande :

  | Modèle | Sert à | Taille |
  |---|---|---|
  | pyannote 3.0 + TitaNet small | séparer les voix (diarisation) | environ 46 Mo |
  | Whisper turbo | transcrire (le plus fidèle en français) | environ 1 Go |
  | Whisper small | transcrire (trois fois plus léger, quelques fautes) | environ 375 Mo |
  | Gemma ou Qwen (facultatif) | IA sur le téléphone | 2,6 à 3,7 Go |

- **Attention aux données mobiles.** Installez les modèles **en Wi-Fi**. Avant chaque téléchargement de modèle,
  PodNotes affiche sa taille et vous prévient si vous n'êtes pas en Wi-Fi.

## Installer

1. Sur le téléphone, ouvrez la page des [Releases](https://github.com/Pagnelli/podnotes/releases).
2. Téléchargez le fichier `.apk` de la dernière version.
3. Ouvrez le fichier. Android demande d'autoriser l'installation depuis le navigateur : acceptez pour cette fois.

Quand une nouvelle version est publiée, PodNotes la propose de lui-même. Vos données sont conservées.

## 1. Premier lancement

Un assistant de trois écrans s'ouvre.

1. **Présentation** : ce que fait PodNotes, et ce qui reste sur le téléphone.
2. **Fonctions** : choisissez **Prendre des notes seulement** ou **Notes, voix et texte de l'émission**. Cochez
   ensuite les options voulues : personnes suivies, intelligence artificielle, dossier partagé.
3. **Émissions et modèles** : cochez des émissions suggérées, ou passez. Si vous avez choisi la transcription,
   choisissez Whisper turbo ou Whisper small, puis installez les modèles maintenant (en Wi-Fi) ou plus tard.
4. Touchez **Commencer**. Android demande alors l'autorisation des **notifications**, puis du **micro**.
   - Le micro sert aux notes vocales.
   - Les notifications montrent l'avancement des calculs.

L'accueil affiche ensuite ses onglets : **Abonnements**, **Personnes suivies** (si cochée), **Historique**.

**Changer d'avis :** ouvrez **Réglages › Écoute › Fonctions**. Une fonction décochée disparaît des écrans ; vos
notes, textes et voix sont conservés.

## 2. Ajouter un podcast

**Par la recherche :**

1. Sur l'accueil, touchez **Trouver d'autres podcasts**.
2. Tapez le nom d'une émission, d'un animateur ou d'un diffuseur. La recherche démarre après trois caractères.
   Vous pouvez aussi parcourir les **Thématiques** ou les **Diffuseurs**.
3. Touchez une émission pour voir ses derniers épisodes.
4. Touchez **Ajouter à mes abonnements**.

**Par l'adresse du flux RSS :**

1. Ouvrez **Réglages** (la roue), puis **Émissions**.
2. Touchez **Ajouter une émission**.
3. Collez l'adresse du flux RSS, puis touchez **Ajouter**.

**Ranger les abonnements :** appuyez longuement sur une carte de l'accueil, puis faites-la glisser.
Une émission retirée se retrouve dans **Émissions retirées**, avec le bouton **Réactiver**.

**Radio France :** ses émissions se trouvent par la recherche, comme les autres podcasts, sans rien régler.
Une clé personnelle de l'API ouverte de Radio France, gratuite et facultative, ajoute les chaînes, les invités de
chaque épisode (utile pour nommer les voix) et la recherche des personnes suivies sur Radio France :

1. Ouvrez **Réglages › Émissions › Radio France**.
2. Touchez **Demander une clé** et suivez la procédure de Radio France.
3. Collez la clé, puis touchez **Enregistrer**. Elle est chiffrée dans le coffre d'Android.

## 3. Écouter

1. Ouvrez une émission, puis un épisode. L'épisode se télécharge à l'ouverture.
2. Commandes du lecteur :
   - **−30**, **−15**, lecture ou pause, **+15**, **+30** ;
   - la vitesse change à chaque toucher : 1×, 1,25×, 1,5×, 1,75×, 2×, 0,75×.
3. La frise sous le titre montre vos notes (traits ambrés). Après la diarisation, elle montre aussi les voix en
   couleurs et les publicités.

Après la diarisation, PodNotes peut sauter la publicité ou le générique du début et s'arrêter avant ceux de la
fin. Ces deux options sont dans **Réglages › Écoute › Lecture**.

## 4. Prendre des notes

**Note écrite (crayon) :**

1. Touchez le **crayon**. La dictée du téléphone s'ouvre. Si vous l'annulez, le clavier prend le relais.
2. Choisissez sur quel moment porte la note : **à l'instant**, **−15 s**, **−30 s** ou **−45 s**.
3. Cochez **À retrouver sur YouTube pour la vidéo** si vous voudrez revoir la séquence en vidéo.

**Note vocale (micro) :**

1. Touchez le **micro**. La lecture se met en pause.
2. Parlez, puis touchez **Enregistrer**. L'enregistrement est conservé, puis transcrit sur le téléphone.

La transcription d'une note vocale demande Whisper. S'il n'est pas installé, l'enregistrement est gardé et la note
vous l'indique. Installez Whisper dans **Réglages › Calcul › Transcription**, en Wi-Fi, puis faites un appui long
sur la note pour la transcrire.

**Avec des écouteurs :**

1. Ouvrez **Réglages › Écoute › Écouteurs**.
2. Choisissez la **Touche qui lance la remarque** : Piste suivante, Piste précédente ou Désactivé.
3. Pendant l'écoute, appuyez sur cette touche. Une voix dit « J'écoute ta remarque », puis « C'est noté ».
4. Utilisez **Essayer maintenant** pour vérifier le réglage.

Par défaut, la fonction est **désactivée** : les touches des écouteurs gardent leur rôle habituel.

**Retrouver ses notes :** la liste **Mes remarques** est sous le lecteur. Touchez une note pour la modifier, la
réécouter, la transcrire à nouveau ou la supprimer.

## 5. Séparer les voix et transcrire

La **diarisation** sépare les voix : qui parle, et quand. La **transcription** écrit le texte.

1. Dans l'écran d'écoute, ouvrez la tuile **Diarisation**.
2. Touchez **Diariser et transcrire**. La première fois, le bouton indique **Installer 1,1 Go puis diariser et
   transcrire** ; PodNotes demande confirmation avant de télécharger.
3. Suivez l'avancement : décodage du MP3, chargement des modèles, diarisation, empreintes vocales, transcription.
   Le temps restant est affiché.
4. Pour économiser l'écran pendant un long calcul, touchez **Écran de calcul**. Un appui long le quitte ; le
   calcul continue.

**Durée :** comptez à peu près la durée de l'émission pour la transcription. Branchez le téléphone pour une
émission longue.

**Si le calcul s'arrête en arrière-plan :** ouvrez **Réglages › Calcul › Économie d'énergie** et autorisez le
fonctionnement en arrière-plan. Sur certains téléphones (Xiaomi par exemple), il faut aussi régler
l'économiseur de batterie de l'application et le démarrage automatique.

**Lire le texte :** touchez **Voir le texte**. Vous pouvez y chercher un mot, copier, exporter, ou suivre la
lecture. Un appui sur un passage propose **Lire à partir d'ici**, **Copier ce passage** et **Remarquer ce
passage**.

**Réglages utiles (Réglages › Calcul) :**

- **Diarisation** : Léger, Équilibré (recommandé), Précis (cinq fois plus lent) ;
- **Transcription** : Whisper turbo (fidèle) ou Whisper small (plus léger) ;
- **Réglages avancés** : seuil de regroupement des voix (0,80 par défaut) et nombre de cœurs de calcul.

## 6. Nommer les voix

1. Après la diarisation, ouvrez la tuile des **locuteurs**.
2. Touchez une voix anonyme (« LOCUTEUR_2 », par exemple).
3. Choisissez un nom parmi l'animateur et les invités annoncés par le flux, ou touchez **Autre nom…**.

Une voix nommée est **mémorisée** : PodNotes la reconnaît dans les épisodes suivants et affiche « voix
reconnue » avec le taux de ressemblance.
Pour oublier une voix, ouvrez **Réglages › Calcul › Voix connues**, puis faites un appui long sur la voix.

Les empreintes de voix identifient des personnes : ce sont des données biométriques au sens du RGPD. Elles
restent sur votre téléphone. Ne les partagez pas sans l'accord des personnes concernées.

## 7. Intelligence artificielle (facultatif)

L'IA est **désactivée** à l'installation : rien n'est téléchargé ni envoyé.

1. Ouvrez **Réglages › IA**, puis activez **Activer l'intelligence artificielle**.
2. Choisissez le moteur :
   - **Sur le téléphone** : Gemma 4 E2B, Gemma 4 E4B (au-delà de 8 Go de mémoire vive) ou Qwen3 4B. Touchez
     **Installer**, en Wi-Fi.
   - **En ligne** : Claude, Gemini, Mistral ou ChatGPT, avec **votre propre clé d'API**. La clé est chiffrée dans
     le coffre d'Android. Le fournisseur reçoit le texte des épisodes et vous facture.

Ce que l'IA fait, dans la tuile **Intelligence artificielle** de l'écran d'écoute (il faut la transcription) :

- **Résumer** l'épisode ;
- **Générer un article** : notes personnelles, billet de blog, publication LinkedIn ;
- **Poser une question à l'IA** sur l'épisode ;
- proposer une réponse à chaque nouvelle remarque ;
- **Qui parle ?** : l'IA lit ce que dit l'animateur avant chaque prise de parole et propose un nom. La
  proposition reste « à valider » : rien n'est mémorisé sans votre accord.

**Avec un fournisseur en ligne**, rien n'est envoyé sans action de votre part :

- **Proposer une réponse à chaque nouvelle remarque** est désactivé par défaut. Si vous l'activez dans
  **Réglages › IA**, chaque nouvelle remarque envoie du texte au fournisseur.
- **Qui parle ?** se lance de lui-même seulement avec l'IA du téléphone. Avec un fournisseur en ligne, touchez le
  bouton.
- **Compléter avec Wikipédia** est désactivé par défaut. Activé, il envoie des mots-clés à fr.wikipedia.org.

## 8. Suivre une personne

1. Ouvrez l'onglet **Personnes suivies**.
2. Tapez un prénom et un nom, puis touchez l'icône pour suivre la personne.
3. Touchez **Chercher maintenant**, ou laissez PodNotes chercher tout seul (toutes les 6 heures au plus).

PodNotes cherche dans vos émissions et dans le catalogue des podcasts des 7 derniers jours. Une carte « Une
nouvelle apparition » signale chaque émission trouvée.

## 9. Exporter

1. Touchez **Exporter** (écran d'écoute ou écran du texte).
2. Cochez ce que vous voulez : la transcription, le résumé, vos remarques, l'article, la conversation avec l'IA.
3. Partagez le fichier, ou retrouvez-le dans **Téléchargements/PodNotes**.

La transcription et les remarques cochées ensemble donnent un seul texte, avec chaque remarque à sa place. Ce
texte est prêt à être confié à une IA.

**Usage privé :** les émissions appartiennent à leurs auteurs et diffuseurs. Les transcriptions, extraits et
exports sont destinés à votre usage personnel ; leur diffusion publique peut exiger l'accord des ayants droit.

## 10. Place sur le téléphone

Ouvrez **Réglages › Stockage** :

- **MP3 des épisodes terminés** : PodNotes propose de les supprimer après 30 jours (réglable : jamais, 30, 60 ou
  90 jours) ;
- **modèles installés** : un appui long en supprime un.

## 11. Dossier partagé (facultatif, pour plusieurs machines)

Sans dossier partagé, tout reste sur le téléphone : ce chapitre ne vous concerne pas.

Avec un serveur à vous (un NAS, un PC toujours allumé), un dossier partagé en HTTPS permet :

- de faire calculer les épisodes par un PC, avec le même moteur (`moteur/podnotes.py`), et de récupérer le
  résultat sur le téléphone ;
- de mettre en commun les voix nommées sur chaque machine ;
- de sauvegarder l'état du téléphone.

Réglage :

1. Cochez **Dossier partagé** dans **Réglages › Écoute › Fonctions**.
2. Ouvrez **Réglages › Stockage**, section **Dossier partagé**.
3. Saisissez l'**Adresse du serveur** et la **Clé d'accès**.
4. Touchez **Vérifier**. La clé est alors enregistrée, chiffrée dans le coffre d'Android.

L'envoi des MP3 vers le dossier partagé est désactivé par défaut ; activez **Envoyer aussi les MP3** si vous le
voulez (en Wi-Fi seulement).

Une fois le dossier réglé, une case **Télécharger et transcrire sur le serveur** apparaît sur chaque émission,
et un bouton **Transcrire sur le serveur** dans l'écran d'écoute. Le format du dossier est décrit dans
[`docs/specification-dossier-partage.md`](docs/specification-dossier-partage.md).

## En cas de problème

| Symptôme | Que faire |
|---|---|
| Le calcul s'arrête quand l'écran s'éteint | Autoriser le fonctionnement en arrière-plan (chapitre 5). |
| Une carte « Calcul interrompu » apparaît | Touchez **Reprendre**. |
| Deux personnes ont la même couleur, ou une personne en a deux | Réglez le seuil de regroupement des voix (Réglages › Calcul › Réglages avancés), puis relancez. |
| Le texte contient des fautes | Utilisez Whisper turbo plutôt que Whisper small. |
| Une carte « PodNotes s'est arrêté la dernière fois » apparaît | Touchez **Copier**, puis ouvrez un ticket (*issue*) sur le dépôt GitHub en y collant le rapport. |
