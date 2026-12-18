# Methods called from JavaScript must keep their names.
-keepclassmembers class flashcards.android.NativeBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
