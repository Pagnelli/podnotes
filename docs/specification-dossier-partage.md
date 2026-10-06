# PodNotes — dossier partagé du NAS : format et arborescence

*Projet v0 du 19/09/2026 — à valider avec l'auditeur avant toute mise en place.*

Un seul dossier sur le NAS (serveur), lu et écrit par trois programmes qui utilisent **le même moteur** que
l'application Android : sherpa-onnx, pyannote-segmentation 3.0 + TitaNet small (voix), Whisper
large-v3-turbo int8 (texte), mêmes règles d'analyse (voix récurrentes, publicités, tours de parole,
morceaux de 15 s + 1 s de silence, filtre anti-boucles).

| Machine | Rôle | Accès au dossier |
|---|---|---|
| serveur + le serveur | télécharge et calcule automatiquement (priorité : Les Experts, C dans l'air, C ce soir) | disque local ; conteneur le serveur par montage |
| PC du quotidien | calcule à la demande (un MP3 ou une liste) | partage réseau `\\serveur\podnotes` (LAN et Tailscale) |
| Téléphone | lit les résultats et les MP3, dépose ses propres calculs | API HTTPS à clé (podcast-web), Tailscale hors de la maison |
| Claude | lit et analyse | par le PC |

## Arborescence

```
podnotes/
  LISEZ-MOI.md                          ce document
  emissions.json                        liste des émissions suivies (nom, flux RSS, priorité)
  emissions/
    Les Experts/
      2026-09-18 · Partie 1 · Budget 2027 les 54 milliards · a3f9c21e07.mp3
      2026-09-18 · Partie 1 · Budget 2027 les 54 milliards · a3f9c21e07.podnotes.json
      2026-09-18 · Partie 1 · Budget 2027 les 54 milliards · a3f9c21e07.txt
    C dans l'air/
    C ce soir/
  voix/
    serveur.json                           empreintes apprises par chaque machine :
    pc.json                             chacune n'écrit QUE son fichier, tous lisent les trois
    telephone.json
  archives/
    whisperx/                           anciens résultats WhisperX, gardés tels quels
```

## Nom d'un épisode

`<AAAA-MM-JJ> · <repère> · <titre court> · <code>.<extension>`

- **date** : date de publication dans le flux RSS (fuseau de Paris) ;
- **repère** : « Partie 1 », « Partie 2 », « Intégrale »… quand l'émission en a, sinon absent ;
- **titre court** : titre nettoyé (sans le nom de l'émission ni la date), 70 caractères au plus, sans `/ \ : * ? " < > |` ;
- **code** : 10 premiers caractères hexadécimaux du SHA-1 du **GUID RSS** de l'épisode.
  C'est la seule partie qui sert à retrouver un fichier ; le reste sert à s'y retrouver à l'œil.
  Un titre corrigé par l'éditeur ne change pas le code : l'ancien fichier est renommé, pas dupliqué.

Extensions : `.mp3` (l'audio exact qui a servi au calcul), `.podnotes.json` (résultat complet),
`.txt` (transcription lisible, intervenants nommés, pour la lecture et pour Claude).

## Contenu de `.podnotes.json` (format `podnotes/1`)

```json
{
  "format": "podnotes/1",
  "episode": {
    "guid": "…", "code": "a3f9c21e07",
    "emission": "Les Experts", "flux": "https://feeds.simplecast.com/NBt25pxR",
    "titre": "…", "titre_rss": "…", "date": "2026-09-18", "partie": 1,
    "animateur": "…", "invites": [{"nom": "…", "fonction": "…"}], "resume_rss": "…",
    "url_mp3": "…"
  },
  "audio": { "fichier": "….mp3", "octets": 26512345, "sha256": "…", "duree_ms": 1623000 },
  "calcul": {
    "machine": "serveur", "outil": "podnotes-cli 1.0", "date": "2026-09-19T11:42:00+02:00",
    "segmentation": "pyannote-3.0", "empreintes": "titanet-small", "seuil": 0.80,
    "transcription": "whisper-turbo-int8", "duree_s": { "diarisation": 402, "transcription": 2290 }
  },
  "diarisation": {
    "segments": [[0, 5320, 3], [5320, 9100, 1]],
    "voix": [{ "loc": 1, "temps_s": 612.4, "minutes": 24, "recurrente": true, "empreinte": [0.012, "…192 valeurs"] }],
    "pubs": [[0, 58000]]
  },
  "noms": { "1": { "nom": "Prénom Nom", "origine": "memoire", "ressemblance": 0.91 } },
  "transcription": { "phrases": [[58000, 71500, 1, "Bonjour à tous…"]] }
}
```

Horodatages en millisecondes, dans la référence **du MP3 déposé à côté**.

## Règles d'écriture

1. **Écriture atomique** : écrire `….podnotes.json.tmp`, puis renommer. Un lecteur ne voit jamais un fichier à moitié écrit.
2. **Un calcul ne remplace pas un meilleur** : diarisé + transcrit > transcrit seul ; à qualité égale, le plus récent.
3. **Voix** : chaque machine n'écrit que `voix/<machine>.json` ; à la lecture, les trois sont fusionnés par nom.
   Le téléphone garde en plus sa copie locale, pour fonctionner serveur éteint.
4. **MP3** : toujours déposé avec son résultat, jamais effacé automatiquement (décision du 19/09).
5. Ces données identifient des personnes par leur voix : le dossier reste privé (l'auditeur, le serveur, PodNotes).
6. **Un seul MP3 de référence par épisode** : certains hébergeurs insèrent leurs publicités au moment du
   téléchargement, deux téléchargements du même épisode peuvent donc différer de plusieurs secondes.
   Les horodatages ne valent que pour le MP3 dont le `sha256` figure dans le résultat ; un appareil qui a
   un autre MP3 récupère celui du NAS avant d'utiliser le résultat.
