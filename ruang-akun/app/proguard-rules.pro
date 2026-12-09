# Metode yang dipanggil JavaScript halaman (unduhan blob:) jangan dibuang/diganti nama.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
