# Anotações que não existem em runtime
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**

# Tink (EncryptedSharedPreferences / MasterKey)
-keep class com.google.crypto.tink.** { *; }
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
}

# OkHttp / Okio / Conscrypt
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class org.conscrypt.** { *; }

# Modelos de dados do app (não podem ser removidos/renomeados)
-keep class com.natam.geminifacil.data.** { *; }

# Métodos @Composable
-keepclassmembers class * {
    @androidx.compose.runtime.Composable <methods>;
}
