# libadb logs the identity of the watch and every handshake at debug level.
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
# Classes that exist only in other Java environments.
-dontwarn javax.naming.**
-dontwarn org.bouncycastle.**
