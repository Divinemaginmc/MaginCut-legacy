# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Keep WebView @JavascriptInterface bridges intact
-keepattributes *Annotation*,Signature
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# YouTube auto sign-in: silent Google web-login token (called reflectively)
-keep class com.google.android.gms.auth.GoogleAuthUtil { public static *** getToken(...); }
-dontwarn com.google.android.gms.auth.GoogleAuthUtil
