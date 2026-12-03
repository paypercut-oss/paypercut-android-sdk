# Paypercut Android SDK — ProGuard / R8 consumer rules.
# Shipped with the AAR so merchant apps inherit them automatically.

# Keep the public API surface.
-keep public class com.paypercut.checkout.Paypercut { *; }
-keep public class com.paypercut.checkout.core.PaypercutEnvironment { *; }
-keep public class com.paypercut.checkout.core.models.** { *; }
-keep public class com.paypercut.checkout.core.transport.ConfirmTransport { *; }
-keep public class com.paypercut.checkout.core.transport.BffProxyTransport { *; }
-keep public class com.paypercut.checkout.elements.PaypercutElements { *; }
-keep public class com.paypercut.checkout.elements.ElementValidationResult { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}

# Retrofit
-keepattributes Signature, Exceptions
-keep class retrofit2.** { *; }
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
