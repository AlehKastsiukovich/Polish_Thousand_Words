# App-specific R8 rules.
# Android components declared in AndroidManifest.xml and rules supplied by
# AndroidX, Compose, Koin, and the Kotlin runtime are kept automatically.
# Keep this file limited to runtime-discovered APIs if the app adds any later.

# Credential Manager loads its Play services provider by reflection.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** {
  *;
}
