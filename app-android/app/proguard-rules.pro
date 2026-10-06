# Noms conservés : traces de plantage lisibles.
-dontobfuscate

# sherpa-onnx : le code natif lit les champs des classes de configuration par leur nom (JNI).
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Code de l'application : petit, gardé entier par prudence (animations par nom de propriété, JSON).
-keep class org.agnelli.podnotes.** { *; }

# LiteRT-LM (IA locale) : classes appelées depuis le code natif et sérialisées par Gson.
-keep class com.google.ai.edge.litertlm.** { *; }

# Kit Anthropic : Jackson et Kotlin reflect lisent les modèles de données par réflexion.
-keep class com.anthropic.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class kotlin.reflect.** { *; }
-keep class kotlin.Metadata { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn com.github.victools.**
-dontwarn io.swagger.**
-dontwarn com.standardwebhooks.**
-dontwarn java.beans.**
-dontwarn javax.annotation.**
-dontwarn org.jetbrains.annotations.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn java.lang.reflect.AnnotatedType

# Fonctions Kotlin passées au code natif : interfaces et méthodes invoke intactes.
-keep interface kotlin.jvm.functions.** { *; }
-keepclassmembers class * implements kotlin.jvm.functions.Function* { *; }
