# Original Python SDK uses named Java classes, private members and native callbacks.
# Host reflection requires these concrete host classes to survive R8, even when only Python
# names them. This grows the release; the final APK size/performance is not yet measured.
-keep class org.telegram.messenger.** { *; }
-keep class org.telegram.ui.** { *; }
-keep class org.telegram.tgnet.** { *; }
-keep class com.chaquo.python.** { *; }
-keep class * implements com.chaquo.python.StaticProxy { *; }
-keep class com.exteragram.messenger.** { *; }
-keep class de.robv.android.xposed.** { *; }
-keep class tw.nekomimi.nekogram.helpers.** { *; }
-keep class tw.nekomimi.nekogram.utils.** { *; }
-keep class org.mvel2.** { *; }
-keep class com.android.dx.** { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
# Optional MVEL JVM-only scripting bridge is not used by the Android hook condition engine.
-dontwarn javax.script.**
-dontwarn org.mvel2.jsr223.**
# Same optional JVM JavaBeans references as the pinned donor MVEL configuration.
-dontwarn java.beans.**
