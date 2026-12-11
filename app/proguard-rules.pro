# Aura Browser R8 rules. GeckoView, Hilt, Room, OkHttp and Compose ship their own consumer rules.

# Keep line numbers so crash reports stay readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Enum names are stored in DataStore and Room (Enum.valueOf by name).
-keepclassmembers enum com.gr4nt.aurabrowser.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Optional classes referenced by libraries but not shipped.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn org.jetbrains.annotations.**

# Methods the page script calls through addJavascriptInterface.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
