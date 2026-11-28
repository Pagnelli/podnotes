#!/usr/bin/env python3
"""
PodNotes — calcul des épisodes (voix + texte) sur le PC et sur le serveur.

Même moteur et mêmes règles que l'application Android PodNotes : sherpa-onnx 1.13.8,
pyannote-segmentation 3.0 + TitaNet small (seuil 0,80), Whisper turbo int8 en français,
analyse des voix récurrentes et des publicités, tours de parole, morceaux de 15 s au plus
coupés dans un silence + 1 s de silence ajoutée, filtre des boucles et des hallucinations.
Chaque règle porte le nom de la fonction Kotlin dont elle est la traduction.

Les résultats sont écrits à côté du MP3, au format décrit dans docs/specification-dossier-partage.md :
  <nom>.podnotes.json   résultat complet (format podnotes/1)
  <nom>.txt             transcription lisible, intervenants nommés

Commandes :
  podnotes.py calculer <mp3 ou dossier>...      calcule (un dossier : tous ses MP3, par priorité)
  podnotes.py nommer <fichier> <n> "Nom"         nomme LOCUTEUR_n et apprend sa voix
  podnotes.py surveiller                         calcule en continu ce qui arrive dans podnotes/emissions
  podnotes.py etat [dossier]                     liste les épisodes et leur état
"""
import argparse
import datetime as dt
import hashlib
import json
import math
import os
import re
import socket
import sys
import threading
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor

import av
import numpy as np
import sherpa_onnx

VERSION = '1.0'
CADENCE = 16_000
SEG_ID, EMB_ID, ASR_ID = 'seg-pyannote', 'emb-titanet-s', 'asr-whisper-turbo'
SEUIL = 0.80                            # Reglages.seuil, profil « Équilibré »
SEUIL_ANNONCE, SEUIL_AUTRE = 0.80, 0.85  # VoixConnues
ICI = os.path.dirname(os.path.abspath(__file__))
MODELES = os.environ.get('PODNOTES_MODELES', os.path.join(ICI, 'modeles'))
TRAVAIL = os.environ.get('PODNOTES_TRAVAIL', os.path.join(ICI, 'travail'))
RACINE = os.environ.get('PODNOTES_RACINE',
                        r'\\mon-nas\podnotes' if os.name == 'nt'
                        else '/srv/podnotes')
MACHINE = os.environ.get('PODNOTES_MACHINE', 'pc' if os.name == 'nt' else socket.gethostname().split('.')[0])

F_SEG = os.path.join(MODELES, 'sherpa-onnx-pyannote-segmentation-3-0', 'model.onnx')
F_EMB = os.path.join(MODELES, 'nemo_en_titanet_small.onnx')
D_ASR = os.path.join(MODELES, 'whisper-turbo')

# Transcriptions.HALLUCINATIONS : silences et musique, Whisper invente parfois ces formules.
HALLUCINATIONS = re.compile(r"^(sous-titr|merci d'avoir regardé|abonnez-vous|amara\.org|\.+$|…$)", re.I)


# ---------------------------------------------------------------- utilitaires

def maintenant_iso():
    return dt.datetime.now().astimezone().isoformat(timespec='seconds')


def hms(ms):
    s = ms // 1000
    return f'{s // 3600:02d}:{s % 3600 // 60:02d}:{s % 60:02d}'


def court(s):
    s = int(max(0, s))
    return f'{s // 3600} h {s // 60 % 60:02d}' if s >= 3600 else f'{s // 60} min {s % 60:02d} s'


def ecrire_atomique(chemin, texte):
    tmp = chemin + '.tmp'
    with open(tmp, 'w', encoding='utf-8', newline='\n') as f:
        f.write(texte)
    os.replace(tmp, chemin)


def lire_json(chemin, defaut=None):
    try:
        with open(chemin, encoding='utf-8') as f:
            return json.load(f)
    except (OSError, ValueError):
        return defaut


def normaliser(v):
    v = np.asarray(v, dtype=np.float32)
    n = float(np.sqrt(np.sum(v.astype(np.float64) ** 2)))
    return v / n if n > 0 else v


def cosinus(a, b):
    a = np.asarray(a, dtype=np.float64)
    b = np.asarray(b, dtype=np.float64)
    if a.shape != b.shape:
        return 0.0
    na, nb = np.linalg.norm(a), np.linalg.norm(b)
    return float(a @ b / (na * nb)) if na > 0 and nb > 0 else 0.0


class Afficheur:
    """Une ligne d'état réécrite sur place : étape, pourcentage, temps restant estimé."""

    def __init__(self, titre):
        self.titre = titre
        self.debut = time.monotonic()

    def etape(self, nom):
        self.nom = nom
        self.t0 = time.monotonic()
        self.dernier = 0

    def progres(self, p, force=False):
        t = time.monotonic()
        if not force and t - self.dernier < 1:
            return
        self.dernier = t
        ecoule = t - self.t0
        reste = f' · reste {court(ecoule * (1 - p) / p)}' if p >= 0.03 and p < 1 else ''
        print(f'\r  {self.nom} {p * 100:5.1f} %{reste}          ', end='', flush=True)

    def fin_etape(self, detail=''):
        print(f'\r  {self.nom} : {court(time.monotonic() - self.t0)}{detail}                    ', flush=True)


# ---------------------------------------------------------------- audio

def decoder16k(chemin):
    """Audio.decoder16k : mono, 16 kHz, flottants.

    Une trame illisible est sautée au lieu de faire échouer tout l'épisode : les « Billets
    politiques » arrivent depuis le 03/11/2026 avec une trame abîmée vers 30 s, que ffmpeg tolère
    mais qui arrêtait net le décodage. Au-delà de 2 % de trames perdues, le fichier est jugé
    mauvais et on abandonne, comme avant."""
    morceaux = []
    lues = perdues = 0
    with av.open(chemin) as f:
        flux = f.streams.audio[0]
        rs = av.AudioResampler(format='flt', layout='mono', rate=CADENCE)
        for paquet in f.demux(flux):
            try:
                trames = paquet.decode()
            except av.error.InvalidDataError:
                perdues += 1
                continue
            for trame in trames:
                lues += 1
                for t in rs.resample(trame):
                    morceaux.append(t.to_ndarray().reshape(-1))
        for t in rs.resample(None):
            morceaux.append(t.to_ndarray().reshape(-1))
    if perdues:
        if perdues > max(5, 0.02 * (lues + perdues)):
            raise ValueError(f'{perdues} trames illisibles sur {lues + perdues} : MP3 trop abîmé')
        print(f'  {perdues} trame(s) illisible(s) sautée(s)', flush=True)
    return np.concatenate(morceaux).astype(np.float32) if morceaux else np.zeros(0, np.float32)


def sha256(chemin):
    h = hashlib.sha256()
    with open(chemin, 'rb') as f:
        for bloc in iter(lambda: f.read(1 << 20), b''):
            h.update(bloc)
    return h.hexdigest()


# ---------------------------------------------------------------- analyse (Diarisation.kt, objet Analyse)

def analyse_voix(segs, duree_ms, conference=False):
    """Analyse.voix : une voix est récurrente si elle se fait entendre dans assez de minutes distinctes.

    En conférence (débat, vidéo de la mémoire), chaque orateur parle en un bloc puis s'en va : il suffit alors qu'une
    voix parle une minute en tout pour compter, et pouvoir être nommée."""
    nb_minutes = max(1, duree_ms // 60_000)
    temps, nb, minutes = {}, {}, {}
    for d, f, loc in segs:
        temps[loc] = temps.get(loc, 0.0) + (f - d) / 1000
        nb[loc] = nb.get(loc, 0) + 1
        ens = minutes.setdefault(loc, set())
        x = d
        while x < f:
            ens.add(min(nb_minutes - 1, x // 60_000))
            x += 1000
    min_minutes = min(nb_minutes, min(6, max(2, math.ceil(nb_minutes * 0.3))))
    min_temps = min(30.0, duree_ms / 1000 * 0.1)
    out = []
    for loc, t in temps.items():
        m = len(minutes.get(loc, ()))
        out.append({'loc': loc, 'temps_s': round(t, 2), 'nb': nb[loc], 'minutes': m,
                    'recurrente': t >= 60 if conference else (t >= min_temps and m >= min_minutes and m / nb_minutes >= 0.15)})
    return sorted(out, key=lambda v: -v['temps_s'])


def analyse_pubs(segs, voix, duree_ms):
    """Analyse.pubs : voix inconnues en ouverture, en clôture, ou plus de 45 s d'affilée."""
    rec = {v['loc'] for v in voix if v['recurrente']}
    out = []
    etat = {'debut': -1, 'fin': -1, 'ens': set()}

    def clore():
        debut, fin = etat['debut'], etat['fin']
        duree = fin - debut
        aux_bords = debut <= 120_000 or fin >= duree_ms - 120_000
        if debut >= 0 and duree >= 15_000 and (aux_bords or duree >= 45_000):
            out.append([debut, fin, len(etat['ens'])])
        etat.update(debut=-1, fin=-1, ens=set())

    for d, f, loc in sorted(segs, key=lambda s: s[0]):
        if loc not in rec:
            if etat['debut'] >= 0 and d - etat['fin'] <= 5_000:
                etat['fin'] = max(etat['fin'], f)
            else:
                clore()
                etat['debut'], etat['fin'] = d, f
            etat['ens'].add(loc)
        elif etat['debut'] >= 0 and d > etat['fin']:
            clore()
    clore()
    return out


def est_conference(ep, racine):
    """Vidéos de la mémoire, ou émission marquée "pubs": false dans emissions.json : pas de publicité insérée.

    La détection de publicité (voix non récurrente plus de 45 s d'affilée) prenait les candidats des Assises de
    l'Afer pour de la pub et sautait leurs interventions (07/10/2026) : elle n'a de sens que pour les émissions
    quotidiennes, où présentateurs et invités parlent du début à la fin."""
    if ep.get('emission') == 'Mémoire' or ep.get('emission_id') == 'memoire':
        return True
    em = (lire_json(os.path.join(racine, 'emissions.json'), {}) or {}).get('emissions', [])
    return any(e.get('nom') == ep.get('emission') and e.get('pubs') is False for e in em)


def recurrentes(voix):
    return [v for v in voix if v['recurrente']]  # déjà triées par temps de parole


# ---------------------------------------------------------------- mémoire des voix (VoixConnues.kt)

def calculer_empreintes(pcm, segs, voix, coeurs):
    """VoixConnues.calculer : tours les plus longs (≥ 2 s, 12 s au plus chacun), jusqu'à 60 s cumulées."""
    ex = sherpa_onnx.SpeakerEmbeddingExtractor(
        sherpa_onnx.SpeakerEmbeddingExtractorConfig(model=F_EMB, num_threads=coeurs))
    out = {}
    for v in recurrentes(voix):
        tours = sorted((s for s in segs if s[2] == v['loc'] and s[1] - s[0] >= 2000), key=lambda s: -(s[1] - s[0]))
        cumul, somme = 0, None
        for d, f, _ in tours:
            if cumul >= 60_000:
                break
            fin = min(f, d + 12_000)
            a = min(max(d * CADENCE // 1000, 0), len(pcm))
            b = min(max(fin * CADENCE // 1000, a), len(pcm))
            if b - a < CADENCE:
                continue
            st = ex.create_stream()
            st.accept_waveform(CADENCE, pcm[a:b])
            st.input_finished()
            if ex.is_ready(st):
                e = normaliser(ex.compute(st))
                somme = e.copy() if somme is None else somme + e
                cumul += fin - d
        if somme is not None:
            out[v['loc']] = normaliser(somme)
    return out


def bibliotheque(racine):
    """Voix connues de toutes les machines (voix/*.json), fusionnées par nom : moyenne pondérée par épisodes."""
    fusion = {}
    dossier = os.path.join(racine, 'voix')
    fichiers = [os.path.join(dossier, f) for f in sorted(os.listdir(dossier)) if f.endswith('.json')] \
        if os.path.isdir(dossier) else []
    cache = os.path.join(TRAVAIL, 'voix-connues-cache.json')
    lues = []
    for f in fichiers:
        d = lire_json(f, {})
        lues.extend(d.get('voix', []) if isinstance(d, dict) else d)
    if not fichiers:
        lues = lire_json(cache, [])   # NAS injoignable : dernière bibliothèque connue
    for v in lues:
        if v.get('emb') != EMB_ID:
            continue
        n = max(1, int(v.get('episodes', 1)))
        vec = normaliser(v['vecteur']) * n
        if v['nom'] in fusion:
            fusion[v['nom']]['somme'] += vec
            fusion[v['nom']]['episodes'] += n
        else:
            fusion[v['nom']] = {'somme': vec, 'episodes': n}
    out = [{'nom': k, 'emb': EMB_ID, 'vecteur': normaliser(x['somme']), 'episodes': x['episodes']}
           for k, x in fusion.items()]
    if fichiers:
        os.makedirs(TRAVAIL, exist_ok=True)
        ecrire_atomique(cache, json.dumps([{**v, 'vecteur': [float(x) for x in v['vecteur']]} for v in out]))
    return out


def reconnaitre(empreintes, bib, annonces_texte):
    """VoixConnues.reconnaitre : 0,80 pour un nom cité dans le flux, 0,85 sinon ; un nom va à une seule voix."""
    texte = annonces_texte.lower()
    paires = []
    for loc, v in empreintes.items():
        for vc in bib:
            s = cosinus(v, vc['vecteur'])
            if s >= (SEUIL_ANNONCE if vc['nom'].lower() in texte else SEUIL_AUTRE):
                paires.append((loc, vc['nom'], s))
    out, pris = {}, set()
    for loc, nom, s in sorted(paires, key=lambda p: -p[2]):
        if loc in out or nom in pris:
            continue
        out[loc] = (nom, s)
        pris.add(nom)
    return out


def apprendre(racine, nom, vecteur):
    """VoixConnues.apprendre, dans le fichier de CETTE machine : moyenne des épisodes nommés."""
    chemin = os.path.join(racine, 'voix', f'{MACHINE}.json')
    d = lire_json(chemin, {}) or {}
    liste = d.get('voix', [])
    neuf = normaliser(vecteur)
    deja = next((v for v in liste if v['nom'] == nom and v.get('emb') == EMB_ID), None)
    if deja is None:
        liste.append({'nom': nom, 'emb': EMB_ID, 'vecteur': [round(float(x), 6) for x in neuf],
                      'episodes': 1, 'maj': int(time.time() * 1000)})
    else:
        n = deja['episodes']
        ancien = np.asarray(deja['vecteur'], dtype=np.float32)
        deja['vecteur'] = [round(float(x), 6) for x in normaliser(ancien * n + neuf)]
        deja['episodes'] = n + 1
        deja['maj'] = int(time.time() * 1000)
    os.makedirs(os.path.dirname(chemin), exist_ok=True)
    ecrire_atomique(chemin, json.dumps({'format': 'podnotes-voix/1', 'machine': MACHINE, 'voix': liste},
                                       ensure_ascii=False))


# ---------------------------------------------------------------- transcription (Transcription.kt, Voix.kt)

def tours_de_parole(segs, voix, pubs):
    """Transcriptions.tours : segments d'une même voix réunis, pubs sautées, chevauchements rognés."""
    rec = {v['loc'] for v in recurrentes(voix)}
    out = []
    for d, f, loc in sorted(segs, key=lambda s: s[0]):
        if any(d < p[1] and f > p[0] for p in pubs):
            continue
        prec = out[-1] if out else None
        debut = max(d, prec[1]) if prec else d
        if f - debut < 300:
            continue
        l = loc if (loc in rec or f - debut >= 3000) else (prec[2] if prec else loc)
        if prec and prec[2] == l and debut - prec[1] <= 1500:
            prec[1] = f
        else:
            out.append([debut, f, l])
    return out


def bornes(pcm, debut_total, fin_total):
    """NotesVocales.bornes : au-delà de 15 s, coupe dans la fenêtre de 0,3 s la plus silencieuse entre 8 et 15 s."""
    maxi = 15 * CADENCE
    fenetre = CADENCE * 3 // 10
    out = []
    debut = debut_total
    while fin_total - debut > maxi:
        a, b = debut + 8 * CADENCE, debut + maxi
        carres = pcm[a:b] * pcm[a:b]
        cs = np.concatenate(([0.0], np.cumsum(carres.astype(np.float64))))
        coupe, mini = b, math.inf
        i = a
        while i + fenetre <= b:
            e = cs[i - a + fenetre] - cs[i - a]
            if e < mini:
                mini = e
                coupe = i + fenetre // 2
            i += CADENCE // 10
        out.append((debut, coupe))
        debut = coupe
    if fin_total > debut:
        out.append((debut, fin_total))
    return out


def pour_whisper(pcm, a, b):
    """NotesVocales.pourWhisper : le morceau suivi d'une seconde de silence."""
    return np.concatenate((pcm[a:b], np.zeros(CADENCE, np.float32)))


def cle_mot(m):
    return m.lower().strip(',.;!?…')


def sans_boucles(texte):
    """Transcriptions.sansBoucles : une suite de 1 à 8 mots répétée 3 fois ou plus est ramenée à une occurrence."""
    mots = [m for m in texte.split(' ') if m]
    change = True
    while change:
        change = False
        for n in range(1, 9):
            i = 0
            trouve = False
            while i + 3 * n <= len(mots):
                motif = [cle_mot(mots[i + k]) for k in range(n)]
                fin, reps = i + n, 1
                while fin + n <= len(mots) and all(cle_mot(mots[fin + k]) == motif[k] for k in range(n)):
                    fin += n
                    reps += 1
                if reps >= 3:
                    reste = 0
                    while fin + reste < len(mots) and reste < n and cle_mot(mots[fin + reste]) == motif[reste]:
                        reste += 1
                    if reste > 0 and fin + reste == len(mots):
                        del mots[fin:fin + reste]
                    del mots[i:fin - n]
                    change = trouve = True
                    break
                i += 1
            if trouve:
                break
    return ' '.join(mots)


def reconnaisseur(fils):
    """Transcripteur.creer : Whisper turbo int8, français imposé."""
    return sherpa_onnx.OfflineRecognizer.from_whisper(
        encoder=os.path.join(D_ASR, 'turbo-encoder.int8.onnx'),
        decoder=os.path.join(D_ASR, 'turbo-decoder.int8.onnx'),
        tokens=os.path.join(D_ASR, 'turbo-tokens.txt'),
        language='fr', task='transcribe', num_threads=fils, tail_paddings=1000)


def transcrire(pcm, segs, voix, pubs, coeurs, ecrivains, partiel_chemin, cle, aff):
    """Transcriptions.calculer : morceau par morceau, reprise possible après interruption."""
    morceaux = []
    for d, f, loc in tours_de_parole(segs, voix, pubs):
        a = min(max(d * CADENCE // 1000, 0), len(pcm))
        b = min(max(f * CADENCE // 1000, a), len(pcm))
        for x, y in bornes(pcm, a, b):
            morceaux.append((loc, x, y))
    faits = {}
    p = lire_json(partiel_chemin, {}) or {}
    if p.get('cle') == cle:
        faits = {int(k): v for k, v in p.get('faits', {}).items()}
    total = max(1, sum(y - x for _, x, y in morceaux))
    verrou = threading.Lock()
    etat = {'fait': sum(morceaux[i][2] - morceaux[i][1] for i in faits), 'sauve': time.monotonic()}
    local = threading.local()
    fils = max(1, coeurs // ecrivains)
    # créé tout de suite : un modèle absent ou abîmé doit arrêter le calcul, pas donner un texte vide
    premier = reconnaisseur(fils)
    local.rec = premier
    echecs = []

    def un(i):
        loc, a, b = morceaux[i]
        texte = ''
        if b - a >= CADENCE // 2:
            rec = getattr(local, 'rec', None)
            if rec is None:
                rec = local.rec = reconnaisseur(fils)
            try:
                st = rec.create_stream()
                st.accept_waveform(CADENCE, pour_whisper(pcm, a, b))
                rec.decode_stream(st)
                texte = sans_boucles(re.sub(r'\s+', ' ', st.result.text).strip())
            except Exception as ex:
                with verrou:
                    echecs.append(f'{i} : {ex}')
        with verrou:
            faits[i] = texte
            etat['fait'] += b - a
            if time.monotonic() - etat['sauve'] > 10:
                sauver()
                etat['sauve'] = time.monotonic()
            aff.progres(etat['fait'] / total)

    def sauver():
        ecrire_atomique(partiel_chemin, json.dumps({'cle': cle, 'faits': faits}, ensure_ascii=False))

    restants = [i for i in range(len(morceaux)) if i not in faits]
    with ThreadPoolExecutor(max_workers=ecrivains) as pool:
        list(pool.map(un, restants))
    with verrou:
        sauver()
    if echecs:
        print(f'\n  ⚠ {len(echecs)} morceau(x) non transcrit(s), le premier : {echecs[0]}')
    if morceaux and not any(faits.values()):
        raise RuntimeError(f'transcription vide sur {len(morceaux)} morceaux '
                           f'({echecs[0] if echecs else "aucun texte rendu par le modèle"})')
    phrases = []
    for i, (loc, a, b) in enumerate(morceaux):
        t = faits.get(i, '')
        if t and not HALLUCINATIONS.search(t):
            phrases.append([a * 1000 // CADENCE, b * 1000 // CADENCE, loc, t])
    return phrases


# ---------------------------------------------------------------- épisode

def base_de(mp3):
    return mp3[:-4] if mp3.lower().endswith('.mp3') else mp3


def episode_de(mp3):
    """Données RSS posées par le serveur (.episode.json), sinon déduites du nom du fichier."""
    base = base_de(mp3)
    e = lire_json(base + '.episode.json')
    if e:
        return {k: v for k, v in e.items() if k != 'format'}
    nom = os.path.basename(base)
    m = re.match(r'(\d{4}-\d{2}-\d{2})', nom)
    date = m.group(1) if m else dt.date.fromtimestamp(os.path.getmtime(mp3)).isoformat()
    guid = 'fichier:' + nom
    return {'guid': guid, 'code': hashlib.sha1(guid.encode()).hexdigest()[:10],
            'emission': os.path.basename(os.path.dirname(os.path.abspath(mp3))),
            'titre': nom, 'titre_rss': nom, 'date': date, 'partie': 0, 'repere': None,
            'resume_rss': '', 'fichier': os.path.basename(mp3)}


def complet(base):
    r = lire_json(base + '.podnotes.json')
    return bool(r and r.get('format') == 'podnotes/1' and r.get('transcription', {}).get('phrases'))


def demarrage_machine():
    """Heure du dernier démarrage de cette machine, en minutes : un verrou d'avant un redémarrage est mort."""
    try:
        if os.name == 'nt':
            import ctypes
            f = ctypes.windll.kernel32.GetTickCount64
            f.restype = ctypes.c_ulonglong
            return int((time.time() - f() / 1000) // 60)
        with open('/proc/stat') as f:
            for ligne in f:
                if ligne.startswith('btime'):
                    return int(ligne.split()[1]) // 60
    except Exception:
        pass
    return 0


def verrou_vivant(info):
    """
    Un verrou compte tant que son calcul peut encore tourner. Sur cette machine, il meurt avec son
    processus ou au redémarrage (le 21/09/2026, un redémarrage du serveur a bloqué une intégrale pour de bon :
    le numéro de processus peut même être réattribué après coup). Venu d'une autre machine, on ne peut
    que se fier à son âge : 6 heures au plus.
    """
    if not info:
        return False
    if info.get('machine') == MACHINE:
        meme_demarrage = abs(info.get('demarrage', 0) - demarrage_machine()) <= 2
        return meme_demarrage and pid_vivant(info.get('pid', 0))
    age = time.time() - info.get('t', 0)
    return 0 <= age < 6 * 3600


class Verrou:
    """<nom>.calcul : une seule machine calcule un épisode à la fois (PC et serveur partagent le dossier)."""

    def __init__(self, base):
        self.chemin = base + '.calcul'

    def prendre(self):
        info = lire_json(self.chemin)
        if info:
            if verrou_vivant(info):
                return info
            try:
                os.remove(self.chemin)
            except OSError:
                pass
        try:
            fd = os.open(self.chemin, os.O_CREAT | os.O_EXCL | os.O_WRONLY)
        except FileExistsError:
            return lire_json(self.chemin) or {'machine': '?'}
        with os.fdopen(fd, 'w', encoding='utf-8') as f:
            json.dump({'machine': MACHINE, 'pid': os.getpid(), 'demarrage': demarrage_machine(),
                       't': time.time(), 'debut': maintenant_iso()}, f)
        return None

    def rendre(self):
        try:
            os.remove(self.chemin)
        except OSError:
            pass


def pid_vivant(pid):
    if not pid:
        return False
    if os.name == 'nt':
        import ctypes
        h = ctypes.windll.kernel32.OpenProcess(0x1000, False, pid)
        if h:
            ctypes.windll.kernel32.CloseHandle(h)
            return True
        return False
    try:
        os.kill(pid, 0)
        return True
    except OSError:
        return False


def calculer(mp3, coeurs, ecrivains, forcer=False, sans_texte=False, racine=RACINE):
    base = base_de(mp3)
    nom = os.path.basename(base)
    if not forcer and complet(base):
        print(f'= déjà calculé : {nom}')
        return 'deja'
    verrou = Verrou(base)
    autre = verrou.prendre()
    if autre:
        print(f"= en cours sur {autre.get('machine', '?')} depuis {autre.get('debut', '?')} : {nom}")
        return 'occupe'
    try:
        return _calculer(mp3, base, nom, coeurs, ecrivains, sans_texte, racine)
    finally:
        verrou.rendre()


def _calculer(mp3, base, nom, coeurs, ecrivains, sans_texte, racine):
    ep = episode_de(mp3)
    print(f'▶ {nom}')
    aff = Afficheur(nom)
    duree = {}

    aff.etape('Décodage du MP3')
    t = time.monotonic()
    empreinte_fichier = sha256(mp3)
    octets = os.path.getsize(mp3)
    pcm = decoder16k(mp3)
    duree_ms = len(pcm) * 1000 // CADENCE
    duree['decodage'] = round(time.monotonic() - t, 1)
    aff.fin_etape(f' · {hms(duree_ms)} d\'audio')

    aff.etape('Diarisation')
    t = time.monotonic()
    cfg = sherpa_onnx.OfflineSpeakerDiarizationConfig(
        segmentation=sherpa_onnx.OfflineSpeakerSegmentationModelConfig(
            pyannote=sherpa_onnx.OfflineSpeakerSegmentationPyannoteModelConfig(model=F_SEG), num_threads=coeurs),
        embedding=sherpa_onnx.SpeakerEmbeddingExtractorConfig(model=F_EMB, num_threads=coeurs),
        clustering=sherpa_onnx.FastClusteringConfig(num_clusters=-1, threshold=SEUIL),
        min_duration_on=0.3, min_duration_off=0.5)
    sd = sherpa_onnx.OfflineSpeakerDiarization(cfg)

    def suivi(fait, total):
        aff.progres(fait / max(1, total))
        return 0

    bruts = sd.process(pcm, callback=suivi).sort_by_start_time()
    segs = sorted(([int(s.start * 1000), int(s.end * 1000), int(s.speaker)] for s in bruts), key=lambda s: s[0])
    conference = est_conference(ep, racine)
    voix = analyse_voix(segs, duree_ms, conference)
    pubs = [] if conference else analyse_pubs(segs, voix, duree_ms)
    duree['diarisation'] = round(time.monotonic() - t, 1)
    aff.fin_etape(f' · {len(recurrentes(voix))} voix · {len(pubs)} pub(s)')

    aff.etape('Empreintes vocales')
    t = time.monotonic()
    empreintes = calculer_empreintes(pcm, segs, voix, coeurs)
    # noms annoncés : flux RSS, et pour Radio France les personnes de l'API avec leur rôle (invité, animateur…)
    annonces = ' '.join(str(ep.get(k) or '') for k in ('titre_rss', 'resume_rss', 'animateur')) + ' ' + \
        ' '.join(i.get('nom', '') for i in ep.get('invites', []) + ep.get('personnes', []) if isinstance(i, dict))
    reconnus = reconnaitre(empreintes, bibliotheque(racine), annonces)
    duree['empreintes'] = round(time.monotonic() - t, 1)
    aff.fin_etape(' · reconnu : ' + ', '.join(n for n, _ in reconnus.values()) if reconnus else '')

    phrases = []
    if not sans_texte:
        aff.etape('Transcription')
        t = time.monotonic()
        os.makedirs(os.path.join(TRAVAIL, 'partiel'), exist_ok=True)
        partiel = os.path.join(TRAVAIL, 'partiel', f"{ep['code']}.json")
        cle = hashlib.sha1(json.dumps([empreinte_fichier, ASR_ID, segs, pubs]).encode()).hexdigest()
        phrases = transcrire(pcm, segs, voix, pubs, coeurs, ecrivains, partiel, cle, aff)
        duree['transcription'] = round(time.monotonic() - t, 1)
        aff.fin_etape(f' · {len(phrases)} morceaux de texte')
        try:
            os.remove(partiel)
        except OSError:
            pass

    for v in voix:
        if v['loc'] in empreintes:
            v['empreinte'] = [round(float(x), 6) for x in empreintes[v['loc']]]
    resultat = {
        'format': 'podnotes/1',
        'episode': ep,
        'audio': {'fichier': os.path.basename(mp3), 'octets': octets, 'sha256': empreinte_fichier, 'duree_ms': duree_ms},
        'calcul': {'machine': MACHINE, 'outil': f'podnotes {VERSION}', 'date': maintenant_iso(),
                   'segmentation': SEG_ID, 'empreintes': EMB_ID, 'seuil': SEUIL,
                   'transcription': None if sans_texte else ASR_ID, 'coeurs': coeurs, 'duree_s': duree,
                   'profil': 'conference' if conference else 'emission'},
        'diarisation': {'segments': segs, 'voix': voix, 'pubs': pubs},
        'noms': {str(loc): {'nom': n, 'origine': 'memoire', 'ressemblance': round(s, 3)} for loc, (n, s) in reconnus.items()},
        'transcription': {'modele': None if sans_texte else ASR_ID, 'phrases': phrases},
    }
    ecrire_atomique(base + '.podnotes.json', json.dumps(resultat, ensure_ascii=False))
    ecrire_atomique(base + '.txt', texte_lisible(resultat))
    total = sum(duree.values())
    print(f'✔ {nom} · {court(total)} pour {hms(duree_ms)} d\'audio ({duree_ms / 1000 / max(total, 1):.1f}× le temps réel)')
    return 'fait'


# ---------------------------------------------------------------- texte lisible (Transcriptions.texteExport)

def nom_voix(r, loc):
    n = r.get('noms', {}).get(str(loc))
    if n:
        return n['nom']
    rec = [v['loc'] for v in recurrentes(r['diarisation']['voix'])]
    return f'LOCUTEUR_{rec.index(loc) + 1}' if loc in rec else 'AUTRE_VOIX'


def texte_lisible(r):
    ep, L = r['episode'], []
    repere = f" · {ep['repere']}" if ep.get('repere') else ''
    L.append(f"{ep.get('emission', '')}{repere} · {ep.get('titre', '')}")
    L.append(f"Date : {ep.get('date', '')} · durée {hms(r['audio']['duree_ms'])}")
    c = r['calcul']
    L.append(f"Calcul : {c['machine']}, {c['outil']}, {c['date'][:16].replace('T', ' ')} · diarisation pyannote 3.0 + "
             f"TitaNet small · transcription {'Whisper turbo' if c.get('transcription') else 'aucune'}")
    if ep.get('resume_rss'):
        L.append(f"Résumé : {ep['resume_rss']}")
    L.append('')
    L.append('Intervenants :')
    rec = recurrentes(r['diarisation']['voix'])
    total = max(1.0, sum(v['temps_s'] for v in rec))
    for i, v in enumerate(rec):
        n = r['noms'].get(str(v['loc']))
        if n is None:
            etiquette = f'LOCUTEUR_{i + 1} (à identifier)'
        elif n.get('origine') == 'memoire':
            etiquette = f"{n['nom']} (voix reconnue, {int(n['ressemblance'] * 100)} %)"
        else:
            etiquette = f"{n['nom']} (nommé par l'auditeur)"
        L.append(f"  - {etiquette} : {int(100 * v['temps_s'] / total)} % du temps de parole")
    L.append('')
    L.append('Transcription :')
    evts = [(p[0], 1, p) for p in r['transcription']['phrases']] + [(p[0], 0, p) for p in r['diarisation']['pubs']]
    dernier_loc, dernier_horo = None, -10 ** 9
    for t, genre, x in sorted(evts, key=lambda e: (e[0], e[1])):
        if genre == 0:
            L.append('')
            L.append(f'[{hms(x[0])} → {hms(x[1])}] PUBLICITÉ (non transcrite)')
            dernier_loc = None
            continue
        if x[2] != dernier_loc:
            L.append('')
            L.append(f'[{hms(x[0])}] {nom_voix(r, x[2])}')
            dernier_loc, dernier_horo = x[2], x[0]
        elif x[0] - dernier_horo >= 30_000:
            L.append(f'[{hms(x[0])}]')
            dernier_horo = x[0]
        L.append(x[3])
    L.append('')
    return '\n'.join(L)


# ---------------------------------------------------------------- commandes

def priorites(racine):
    em = (lire_json(os.path.join(racine, 'emissions.json'), {}) or {}).get('emissions', [])
    return {e['nom']: e.get('priorite', 99) for e in em}


def mp3_de(chemins, racine):
    """Les MP3 désignés ; un dossier donne tous ses MP3 (sauf archives), par priorité puis du plus récent."""
    out = []
    for c in chemins:
        if os.path.isdir(c):
            for d, sous, fichiers in os.walk(c):
                sous[:] = [s for s in sous if s != 'archives' and not s.startswith('.')]
                out += [os.path.join(d, f) for f in fichiers if f.lower().endswith('.mp3') and not f.startswith('.')]
        elif c.lower().endswith('.mp3') and os.path.isfile(c):
            out.append(c)
        else:
            print(f'? ignoré (ni MP3 ni dossier) : {c}')
    prio = priorites(racine)
    out = sorted(dict.fromkeys(out), key=lambda m: os.path.basename(m), reverse=True)   # plus récent d'abord
    # un épisode demandé depuis le téléphone (« transcrire sur le serveur ») passe avant tout le reste
    return sorted(out, key=lambda m: -1 if demande(m) else
                  prio.get(os.path.basename(os.path.dirname(os.path.abspath(m))), 99))


def demande(mp3):
    return bool((lire_json(base_de(mp3) + '.episode.json') or {}).get('demande'))


def demandes_sans_mp3(racine):
    """Fiches déposées par le téléphone dont le MP3 n'est pas encore sur le NAS : le serveur va le chercher."""
    out = []
    for d, sous, fichiers in os.walk(os.path.join(racine, 'emissions')):
        for f in fichiers:
            if f.endswith('.episode.json') and not f.startswith('.'):
                base = os.path.join(d, f[:-len('.episode.json')])
                if not os.path.exists(base + '.mp3'):
                    e = lire_json(base + '.episode.json') or {}
                    if e.get('demande') and e.get('url_mp3'):
                        out.append((base, e))
    return out


def telecharger_mp3(url, dest):
    """Téléchargement atomique : un .part caché, renommé seulement une fois complet."""
    tmp = os.path.join(os.path.dirname(dest), '.' + os.path.basename(dest) + '.part')
    req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0 (X11; Linux x86_64) PodNotes'})
    try:
        with urllib.request.urlopen(req, timeout=180) as r, open(tmp, 'wb') as f:
            for bloc in iter(lambda: r.read(1 << 16), b''):
                f.write(bloc)
        taille = os.path.getsize(tmp)
        if taille < 100_000:
            raise IOError(f'fichier trop petit ({taille} octets)')
        os.replace(tmp, dest)
        return taille
    finally:
        if os.path.exists(tmp):
            os.remove(tmp)


def cmd_calculer(a):
    liste = mp3_de(a.chemins, a.racine)
    print(f'{len(liste)} MP3 · machine {MACHINE} · {a.coeurs} cœurs · {a.ecrivains} transcripteurs en parallèle')
    for i, m in enumerate(liste, 1):
        print(f'[{i}/{len(liste)}]', end=' ')
        try:
            calculer(m, a.coeurs, a.ecrivains, a.forcer, a.sans_texte, a.racine)
        except Exception as ex:
            print(f'\n✘ {os.path.basename(m)} : {ex}')


def cmd_nommer(a):
    chemin = a.fichier
    if chemin.lower().endswith('.mp3') or chemin.lower().endswith('.txt'):
        chemin = chemin[:-4] + '.podnotes.json'
    r = lire_json(chemin)
    if not r:
        sys.exit(f'résultat introuvable : {chemin}')
    rec = recurrentes(r['diarisation']['voix'])
    if not 1 <= a.numero <= len(rec):
        sys.exit(f'LOCUTEUR_{a.numero} inexistant : {len(rec)} voix dans cet épisode')
    v = rec[a.numero - 1]
    r['noms'][str(v['loc'])] = {'nom': a.nom, 'origine': 'auditeur', 'ressemblance': 1.0}
    if v.get('empreinte'):
        apprendre(a.racine, a.nom, v['empreinte'])
    ecrire_atomique(chemin, json.dumps(r, ensure_ascii=False))
    ecrire_atomique(chemin[:-len('.podnotes.json')] + '.txt', texte_lisible(r))
    print(f"LOCUTEUR_{a.numero} = {a.nom} ; voix apprise dans voix/{MACHINE}.json" if v.get('empreinte')
          else f"LOCUTEUR_{a.numero} = {a.nom}")


def cmd_etat(a):
    for m in mp3_de(a.chemins or [os.path.join(a.racine, 'emissions')], a.racine):
        base = base_de(m)
        r = lire_json(base + '.podnotes.json')
        if verrou_vivant(lire_json(base + '.calcul')):
            s = f"en cours ({(lire_json(base + '.calcul') or {}).get('machine', '?')})"
        elif not r:
            s = 'à calculer'
        else:
            s = f"{'voix + texte' if r['transcription']['phrases'] else 'voix seules'} ({r['calcul']['machine']})"
        print(f'{s:22} {os.path.relpath(m, a.racine) if m.startswith(a.racine) else m}')


def cmd_surveiller(a):
    print(f'Surveillance de {a.racine}/emissions · machine {MACHINE} · toutes les {a.intervalle} s')
    echecs = {}
    while True:
        faits = 0
        for base, e in demandes_sans_mp3(a.racine):
            if echecs.get(base, 0) >= 3:
                continue
            try:
                taille = telecharger_mp3(e['url_mp3'], base + '.mp3')
                print(f'⬇ demandé par le téléphone : {os.path.basename(base)} ({taille / 1e6:.1f} Mo)', flush=True)
            except Exception as ex:
                echecs[base] = echecs.get(base, 0) + 1
                print(f'✘ MP3 demandé introuvable : {os.path.basename(base)} : {ex}', flush=True)
        for m in mp3_de([os.path.join(a.racine, 'emissions')], a.racine):
            base = base_de(m)
            if complet(base) or verrou_vivant(lire_json(base + '.calcul')):
                continue
            if echecs.get(m, 0) >= 2 or os.path.exists(base + '.echec'):
                continue  # deux échecs : on n'y revient pas en boucle (marqueur .echec, lu par le surveillant)
            if time.time() - os.path.getmtime(m) < 60 and not demande(m):
                continue  # dépôt peut-être encore en cours (un MP3 demandé, lui, arrive d'un bloc)
            try:
                etat = calculer(m, a.coeurs, a.ecrivains, racine=a.racine)
                if etat == 'fait':
                    faits += 1
                    echecs.pop(m, None)
                    if os.path.exists(base + '.echec') and complet(base):
                        os.remove(base + '.echec')
                    notifier(a.notifier, base)
                    if not complet(base):   # résultat écrit mais sans texte : on ne recommence pas sans fin
                        echecs[m] = echecs.get(m, 0) + 1
                        print(f'⚠ {os.path.basename(m)} : résultat sans transcription', flush=True)
            except Exception as ex:
                echecs[m] = echecs.get(m, 0) + 1
                print(f'✘ {os.path.basename(m)} : {ex}', flush=True)
                if echecs[m] >= 2:
                    # Marqueur durable (04/11/2026) : survit au redémarrage, signale le fichier au
                    # surveillant et laisse passer la file de la mémoire. L'effacer pour réessayer.
                    ecrire_atomique(base + '.echec', json.dumps(
                        {'date': maintenant_iso(), 'erreur': str(ex)[:500], 'machine': MACHINE},
                        ensure_ascii=False))
            break  # reprendre la liste : un épisode prioritaire a pu arriver entre-temps
        if not faits:
            time.sleep(a.intervalle)


def notifier(commande, base):
    if not commande:
        return
    r = lire_json(base + '.podnotes.json') or {}
    ep = r.get('episode', {})
    noms = ', '.join(n['nom'] for n in r.get('noms', {}).values())
    msg = (f"🎙 {ep.get('emission', '')} {ep.get('repere') or ''} · {ep.get('titre', '')[:80]} : transcrit "
           f"({len(recurrentes(r['diarisation']['voix']))} voix{', reconnu : ' + noms if noms else ''})")
    os.system(commande.replace('{message}', "'" + msg.replace("'", "’") + "'"))


def main():
    coeurs_def = max(1, (os.cpu_count() or 2) // 2)
    p = argparse.ArgumentParser(description='PodNotes : voix et texte des épisodes, comme l\'appli Android.')
    p.add_argument('--racine', default=RACINE, help='dossier podnotes (défaut : %(default)s)')
    p.add_argument('--coeurs', type=int, default=coeurs_def, help='cœurs de calcul (défaut : %(default)s)')
    p.add_argument('--ecrivains', type=int, default=2, help='transcriptions Whisper en parallèle (défaut : %(default)s)')
    s = p.add_subparsers(dest='cmd', required=True)
    c = s.add_parser('calculer')
    c.add_argument('chemins', nargs='+')
    c.add_argument('--forcer', action='store_true', help='recalculer même si le résultat existe')
    c.add_argument('--sans-texte', action='store_true', help='voix seulement, sans transcription')
    c.set_defaults(f=cmd_calculer)
    n = s.add_parser('nommer')
    n.add_argument('fichier')
    n.add_argument('numero', type=int)
    n.add_argument('nom')
    n.set_defaults(f=cmd_nommer)
    e = s.add_parser('etat')
    e.add_argument('chemins', nargs='*')
    e.set_defaults(f=cmd_etat)
    w = s.add_parser('surveiller')
    w.add_argument('--intervalle', type=int, default=120)
    w.add_argument('--notifier', default='', help="commande avec {message}, ex. : notify-send PodNotes {message}")
    w.set_defaults(f=cmd_surveiller)
    a = p.parse_args()
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    a.f(a)


if __name__ == '__main__':
    main()
