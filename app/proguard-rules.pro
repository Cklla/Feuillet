# Règles R8 pour le build de release.
#
# Les bibliothèques du projet (Room, Hilt, Retrofit, OkHttp, Ktor, supabase-kt, kotlinx.serialization)
# embarquent déjà leurs règles : seules les métadonnées lues à l'exécution sont conservées ici.

# Métadonnées Kotlin et annotations lues à l'exécution.
-keep class kotlin.Metadata { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, AnnotationDefault
