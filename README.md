# PodNotes

Application Android pour **écouter des podcasts en prenant des notes**, et retrouver ensuite qui disait quoi au
moment de chaque note. Tout le calcul se fait **sur le téléphone** : séparation des voix (diarisation),
transcription, reconnaissance des voix déjà connues et, si on le souhaite, une IA locale qui résume, répond aux
remarques ou propose le nom des intervenants.

L'application est en français et pensée d'abord pour les émissions de débat (plusieurs invités, un animateur).

**Pour l'utiliser : [mode d'emploi](MODE-D-EMPLOI.md).** Aucun serveur n'est nécessaire.

## Installer

1. Sur le téléphone, ouvrez la page des [Releases](https://github.com/Pagnelli/podnotes/releases) et téléchargez
   le fichier `.apk` de la dernière version.
2. Ouvrez le fichier. Android demande d'autoriser l'installation depuis le navigateur : acceptez pour cette fois.
3. Au premier lancement, un assistant en trois écrans vous fait choisir les fonctions voulues.

L'application vérifie ensuite elle-même, toutes les 6 heures au plus, si une nouvelle version est publiée.
Les changements de chaque version sont dans le [journal des versions](CHANGELOG.md).

## Ce qu'elle fait

- **Écoute** des podcasts par flux RSS, Radio France compris ; recherche dans un annuaire d'émissions,
  abonnements, reprise de lecture. Une clé personnelle de l'API ouverte de Radio France, facultative, ajoute les
  chaînes, les invités de chaque épisode et la recherche des personnes suivies.
- **Remarques horodatées** pendant l'écoute : écrites (dictée ou clavier) ou vocales (enregistrement conservé
  puis transcrit) ; recul possible (« ça portait sur ce qui a été dit il y a 15 s ») ; case « à retrouver sur
  YouTube » pour les séquences dont on veut la vidéo.
- **Diarisation sur le téléphone** : segmentation pyannote 3.0 et empreintes TitaNet small, via
  [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx). Chaque voix récurrente reçoit une couleur ; les
  publicités insérées sont repérées et écartées.
- **Transcription sur le téléphone** : Whisper large-v3-turbo (int8), tour de parole par tour de parole.
- **Mémoire des voix** : une voix nommée une fois est reconnue dans les épisodes suivants ; à l'ouverture d'un
  épisode, les voix encore anonymes sont comparées à la mémoire.
- **IA** (facultative) : sur le téléphone (Gemma ou Qwen via LiteRT-LM) ou chez un fournisseur en ligne avec
  votre propre clé. Résumé de l'épisode, réponse à une remarque, articles, questions sur l'épisode, et
  « Qui parle ? » : l'IA lit ce que dit l'animateur juste avant chaque prise de parole et **propose** un nom,
  affiché à part et jamais retenu sans validation.
- **Personnes suivies** : on s'abonne à une personne et l'application signale les émissions où elle apparaît.
- **Export** : un texte unique (transcription + intervenants + remarques à leur place) prêt à confier à une IA.

## Serveur facultatif : le dossier partagé

Sans serveur, tout fonctionne sur le téléphone. Avec un dossier partagé exposé en HTTPS (WebDAV, clé dans
l'en-tête `X-API-Key`), plusieurs machines travaillent ensemble :

- un PC ou un serveur calcule les épisodes avec **le même moteur** que l'application (`moteur/podnotes.py`),
  et le téléphone récupère le résultat au lieu de refaire une heure de calcul ;
- les voix nommées sur chaque machine sont mises en commun ;
- le téléphone y dépose ses remarques, les noms donnés aux voix et une sauvegarde de son état.

Le format du dossier est décrit dans [`docs/specification-dossier-partage.md`](docs/specification-dossier-partage.md).
Un épisode y est retrouvé par son **code** : les 10 premiers caractères hexadécimaux du SHA-1 de son GUID RSS.

## Compiler l'application

Il faut le SDK Android (compileSdk 34, Android 8 minimum), Gradle 8.7 et un JDK 17. Par exemple avec Docker :

```bash
docker run --rm -v "$ANDROID_HOME":/sdk -e ANDROID_HOME=/sdk -v "$PWD/app-android":/p -w /p \
  gradle:8.7-jdk17 gradle --no-daemon assembleDebug
```

Ce dépôt compile l'**édition publique** (`val editionPublique = true` dans `app-android/app/build.gradle.kts`) :
nom d'application `org.agnelli.podnotes.libre`, assistant au premier lancement, réglages prudents, mises à jour
lues dans les Releases de ce dépôt.

Un seul fichier facultatif, **jamais versionné**, est lu dans `/keystore/` au moment de la compilation :

| Fichier | Contenu | Sans lui |
|---|---|---|
| `keystore.properties` | `storeFile`, `storePassword`, `keyAlias`, `keyPassword` | APK « release » signé de la clé de débogage |

L'édition publique n'embarque aucune clé : chacun saisit les siennes dans l'application (fournisseur d'IA en
ligne, Radio France), où elles sont chiffrées dans le coffre d'Android.

Les modèles (diarisation, transcription, IA locale) ne sont pas dans le dépôt : l'application les télécharge à
la demande depuis Hugging Face (et depuis GitHub pour les empreintes TitaNet, publiées par sherpa-onnx).

## Moteur de calcul sur PC ou serveur

`moteur/podnotes.py` est la traduction, règle par règle, du calcul de l'application ; les deux doivent rester
d'accord, sinon un résultat calculé sur une machine ne vaut plus sur l'autre.

```bash
python -m venv .venv && .venv/bin/pip install sherpa-onnx==1.13.8 av==18.1.0 numpy
.venv/bin/python moteur/podnotes.py --racine /chemin/du/dossier/podnotes calculer "/chemin/du/dossier/podnotes/emissions"
```

Commandes : `calculer`, `nommer` (donner un nom à une voix), `etat`, `surveiller` (calcule ce qui arrive dans le
dossier). Les modèles attendus dans `moteur/modeles/` sont listés en tête du script.

## Vie privée

Sans serveur ni fournisseur d'IA en ligne, vos épisodes, vos notes et vos transcriptions restent sur le téléphone.
Seules exceptions : la dictée des notes écrites passe par la reconnaissance vocale du téléphone (souvent un service
en ligne), et l'option « Compléter avec Wikipédia » de l'IA, désactivée par défaut, envoie des mots-clés à
fr.wikipedia.org. Les clés d'API et la clé du dossier partagé sont chiffrées dans le coffre d'Android.

**Empreintes de voix.** Une empreinte de voix permet d'identifier une personne : c'est une donnée biométrique au
sens du RGPD. Les empreintes restent dans l'application et, si vous en avez un, dans votre dossier partagé. Ne les
publiez pas et ne les partagez pas sans l'accord des personnes concernées.

**Droits des émissions.** Les émissions appartiennent à leurs auteurs et diffuseurs. Les transcriptions, extraits
et exports sont destinés à votre usage privé ; leur diffusion publique peut exiger l'accord des ayants droit.

## Licence

Code sous licence [MIT](LICENSE). Composants et modèles tiers : voir [TIERS.md](TIERS.md).
