# Swiminator Auto-Trade Bot (Android APK Project)

## Features
- **33-Step Martingale ($1 to $848):** Includes your 3 extra steps (`543, 678, 848`).
- **4-Box Auto-Overflow ($250/box max):** Automatically splits bets over $250 across Box 1, 2, 3, and 4.
- **Native Screen Vision (`MediaProjection`):** Detects blue `BET NOW`, green `YOU WON`, and red `SWAM AWAY!` directly on your phone screen.
- **Native Auto-Tap & Input (`AccessibilityService`):** Enters bet amounts and clicks `BET NOW` without needing a PC.
- **Interactive 8-Tap Calibration:** Tap `CALIBRATE` on the floating control bar and tap each box's input & `BET NOW` button once.

## How to Build the APK (2 Ways)
### Option A: Build in the Cloud via GitHub (Recommended — Zero PC Lag)
1. Create a free repository on GitHub and upload all files from this folder.
2. Go to the **Actions** tab in your GitHub repo and run **Build Android APK**.
3. Download the compiled `app-debug.apk` from Artifacts and install it on your phone.

### Option B: Build Locally via Android Studio
1. Open this folder (`SwiminatorBotAndroid`) in **Android Studio**.
2. Wait for Gradle sync to finish, then click **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
3. Install `app/build/outputs/apk/debug/app-debug.apk` onto your phone.
