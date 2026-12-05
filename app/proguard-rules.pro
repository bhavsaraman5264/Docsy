# Debug-level logs release build se poori tarah hata do. Lambda bhi saath me hat jata hai.
-assumenosideeffects class app.kholo.reader.core.log.AppLog {
    public final void d(...);
}

-dontwarn com.gemalto.jp2.**
-dontwarn javax.naming.**
-dontwarn org.bouncycastle.**

# ML Kit apne registrar manifest se naam padh kar reflection se banata hai. R8 ne inka khaali constructor hata
# diya tha, to ML Kit chupchaap sab registrar chhod deta tha aur scanner kholte hi crash hota tha (SharedPrefManager
# null). OCR bhi isi raaste se chalta hai.
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
}

# Crash report me sahi line number aaye. Asli file ka naam APK me nahi jata.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
