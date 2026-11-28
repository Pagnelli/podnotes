# PodNotes

Application Android pour **écouter des podcasts en prenant des notes**, et retrouver ensuite qui disait quoi au
moment de chaque note. Tout le calcul se fait **sur le téléphone** : séparation des voix (diarisation),
transcription, reconnaissance des voix déjà connues et, si on le souhaite, une IA locale qui résume, répond aux
remarques ou propose le nom des intervenants.

L'application est en français et pensée d'abord pour les émissions de débat (plusieurs invités, un animateur).

**Pour l'utiliser : [mode d'emploi](MODE-D-EMPLOI.md).** Aucun serveur n'est nécessaire.

## Ce qu'elle fait

- **Écoute** des podcasts par flux RSS, et des émissions de Radio France par leur API ouverte (clé à demander
  à Radio France, facultative) ; recherche dans un annuaire d'émissions, abonnements, reprise de lecture.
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

Trois fichiers facultatifs, **jamais versionnés**, sont lus dans `/keystore/` au moment de la compilation :

| Fichier | Contenu | Sans lui |
|---|---|---|
| `keystore.properties` | `storeFile`, `storePassword`, `keyAlias`, `keyPassword` | pas de version signée « release » |
| `radiofrance.properties` | `radiofrance=<votre clé de l'API ouverte de Radio France>` | les émissions de Radio France sont absentes |
| `magasin.properties` | `magasin=<adresse d'un magasin d'applications privé>` | pas de vérification des mises à jour |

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
en ligne), et l'option « Compléter avec Wikipédia » de l'IA envoie des mots-clés à fr.wikipedia.org. Les clés
d'API saisies dans l'application sont chiffrées dans le coffre d'Android. Les empreintes de voix identifient des
personnes : elles restent dans l'application et dans votre dossier partagé.

## Licence

Code sous licence [MIT](LICENSE). Composants et modèles tiers : voir [TIERS.md](TIERS.md).
