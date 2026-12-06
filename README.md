# AETHER Android (Step 1+2: chat + voice)
1. Run the Node server (../aether): `node server.js` with GEMINI_API_KEY set.
2. Open this folder in Android Studio (Koala+), let Gradle sync, run on an emulator (uses http://10.0.2.2:3000).
3. Real phone: deploy the server over HTTPS and change SERVER_URL in app/build.gradle.kts.
Permissions: INTERNET only. Voice uses the system speech dialog (no mic permission).
