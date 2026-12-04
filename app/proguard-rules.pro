# ProGuard rules for PrismKey

# PrismKey: keep the IME service + activities (also referenced from the manifest)
-keep class com.prismkey.app.PrismKeyService { *; }
-keep class com.prismkey.app.MainActivity { *; }
-keep class com.prismkey.app.VoiceInputActivity { *; }
-dontwarn org.jetbrains.annotations.**
