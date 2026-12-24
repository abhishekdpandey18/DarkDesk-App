# DarkDesk ProGuard / R8 Keep Rules

# Preserve line numbers and file names for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*
-keepattributes Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# Single source of truth version constants & typed core abstractions
-keep class com.example.AppVersion { *; }
-keep class com.example.core.error.** { *; }
-keep class com.example.core.protocol.** { *; }
-keep class com.example.core.security.** { *; }
-keep class com.example.core.transport.** { *; }
-keep class com.example.core.plugin.** { *; }
-keep class com.example.security.SecretBuffer { *; }

# Application, components, foreground services, receivers, widgets
-keep class com.example.DarkDeskApplication { *; }
-keep class com.example.MainActivity { *; }
-keep class com.example.services.** { *; }
-keep class com.example.widgets.** { *; }

# Network protocol DTOs & enums (field names referenced in JSON framing)
-keep class com.example.network.ControlPacket { *; }
-keep class com.example.network.ControlPacket$* { *; }
-keep class com.example.network.HandshakeInfo { *; }
-keep class com.example.network.SystemStatsPayload { *; }
-keep class com.example.network.TelemetrySnapshot { *; }
-keep class com.example.network.Protocol { *; }
-keep class com.example.network.ActiveTransportInfo { *; }
-keep class com.example.media.DecoderCandidate { *; }
-keep class com.example.util.HardwareDiagnosticItem { *; }
-keep class com.example.util.HardwareDiagnosticReport { *; }
-keep class com.example.data.** { *; }

# AndroidX DataStore / Preferences
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}

# CameraX & ML Kit Barcode Scanning
-keep class androidx.camera.** { *; }
-keep interface androidx.camera.** { *; }
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
