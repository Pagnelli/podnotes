# Composants et modèles tiers

Le code de PodNotes est sous licence MIT (voir `LICENSE`). Il s'appuie sur les composants suivants, chacun
sous sa propre licence.

## Inclus dans ce dépôt

| Composant | Où | Licence |
|---|---|---|
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) — bibliothèque native et classes Kotlin d'appel | `app-android/app/src/main/jniLibs/arm64-v8a/libsherpa-onnx-jni.so`, `app-android/app/src/main/java/com/k2fsa/` | Apache-2.0 |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | `app-android/app/src/main/jniLibs/arm64-v8a/libonnxruntime.so` | MIT |

## Bibliothèques récupérées à la compilation

AndroidX et Jetpack Compose (Apache-2.0), Kotlin (Apache-2.0), LiteRT-LM de Google (Apache-2.0), SDK Java
d'Anthropic (MIT). Pour le moteur Python : sherpa-onnx (Apache-2.0), PyAV (BSD-3-Clause), NumPy (BSD-3-Clause).

## Modèles téléchargés à la demande (non inclus)

| Modèle | Usage | Licence |
|---|---|---|
| pyannote segmentation 3.0 (conversion sherpa-onnx) | découpage des tours de parole | MIT |
| NVIDIA NeMo TitaNet small | empreintes de voix | CC-BY-4.0 |
| OpenAI Whisper large-v3-turbo (conversion sherpa-onnx) | transcription | MIT |
| Gemma (Google) | IA sur le téléphone | conditions d'utilisation de Gemma |
| Qwen (Alibaba) | IA sur le téléphone | Apache-2.0 |

Chaque modèle reste soumis à sa licence ; l'application ne fait que les télécharger depuis Hugging Face.
