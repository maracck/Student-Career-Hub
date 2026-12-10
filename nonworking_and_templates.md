# StudentCareerHub — Non-Working Parts & Template Inventory

This document catalogs all **currently non-working / unconfigured features** and **template, placeholder, or unused files** identified in the codebase and runtime logs.

---

## 1. Currently Non-Working / Unconfigured Features

### 1.1 Firebase Email/Password Authentication (Resolved in Console)
- **Status**: ✅ Configured in Firebase Console after database & auth setup.
- **Previous Symptom**: Registering or signing in failed with `This operation is not allowed`.

### 1.2 Google Sign-In (`[28444] Developer console is not set up correctly`)
- **Status**: ⚠️ Verify `app/google-services.json` (`"oauth_client": []` in current repo file).
- **Symptom**: Tapping Google Sign-In fails with `[28444] Developer console is not set up correctly.` if the debug/release SHA-1 fingerprint is not registered or `app/google-services.json` has not been re-downloaded.
- **Affected Files**:
  - `app/google-services.json`
  - `app/src/main/java/com/example/studentcareerhub/ui/auth/LoginActivity.java`
  - `local.properties` (`WEB_CLIENT_ID` is set)
- **Fix**: Ensure SHA-1 (`.\gradlew.bat signingReport`) is added in Firebase Console, Google provider is enabled, and `app/google-services.json` is re-downloaded.

### 1.3 Google Maps Views (`MAPS_API_KEY` Empty — Subject to Change to Open-Source Map)
- **Symptom**: Map screens will render blank/gray tiles until a valid API key is supplied.
- **Note**: The current Google Maps SDK integration is **subject to being replaced with an open-source map solution** (e.g., OSMDroid or MapLibre) so map rendering does not depend on a paid/restricted Google Maps API key.
- **Affected Files**:
  - `local.properties` (`MAPS_API_KEY=` is currently empty)
  - `app/src/main/AndroidManifest.xml` (`com.google.android.geo.API_KEY` uses `${MAPS_API_KEY}`)
  - `app/src/main/java/com/example/studentcareerhub/ui/common/MapPickerActivity.java`
  - `app/src/main/java/com/example/studentcareerhub/ui/student/JobDetailActivity.java`
  - `app/src/main/java/com/example/studentcareerhub/ui/student/SearchFragment.java`
- **Fix**: Add a valid **Maps SDK for Android** key to `MAPS_API_KEY=` in `local.properties`, restrict it to `com.example.studentcareerhub` + SHA-1 in Google Cloud Console, and rebuild.

### 1.4 Push Notifications & Server-Side Notification Triggers (Not in Repo)
- **Symptom**: While `FCMService.java`, `NotificationHelper.java`, `NotificationBellHelper.java`, and `NotificationsActivity.java` are implemented on Android, **automated push notifications and `/notifications` Firestore documents will not be generated** unless the backend triggers are deployed.
- **Affected Files**:
  - `docs/cloud-functions.md` (documents `onApplicationStatusChange`, `onNewMessage`, and `onNewJobMatchingSchedule`)
- **Root Cause**: No `functions/` directory or Firebase Cloud Functions implementation exists in this repository.
- **Fix**: Implement and deploy the 3 Cloud Functions described in `docs/cloud-functions.md` to your Firebase project.

### 1.5 Employer Verification Workflow (Manual Admin Step)
- **Symptom**: Employers can upload a business permit (`pendingVerification = true`), but there is no in-app admin panel to approve them.
- **Fix / Expected Behavior**: As noted in `PROGRESS.md`, an admin must manually toggle `isVerified: true` on `/employers/{uid}` in Firestore Console.

### 1.6 Add/Update/Delete Buttons Hang on Loading Spinner (Resolved in Console — UX Caveat Remains)
- **Status**: ✅ Server-side `PERMISSION_DENIED` resolved after creating Firestore and publishing Security Rules.
- **Remaining UX Note**: Because write callbacks in `RegisterActivity`, `StudentProfileFragment`, `EmployerProfileFragment`, `CreateJobActivity`, `EditJobActivity`, `EmployerHomeFragment`, `JobDetailActivity`, `ApplicationsFragment`, `ApplicantsActivity`, and `ChatActivity` wait for server acknowledgment, any future offline state will still leave buttons loading unless an explicit timeout/offline handler is added.

### 1.7 Student "Explore Opportunities" / "Recent Jobs" Not Loading Posted Jobs (Resolved in Console)
- **Status**: ✅ Resolved after enabling Firestore, publishing rules, and creating the `(status, createdAt)` composite index on `jobs`.

---

## 2. Template, Placeholder, and Unused Files

| File | Status | Notes |
|---|---|---|
| `app/src/main/java/com/example/studentcareerhub/ui/common/MainActivity.java` | **Unused template** | Default Android Studio `EdgeToEdge` template activity; not registered in `AndroidManifest.xml`. `SplashActivity` is the launcher. |
| `app/src/main/res/layout/activity_main.xml` | **Unused template** | Layout for the unused `MainActivity.java`. |
| `app/src/test/java/com/example/studentcareerhub/ExampleUnitTest.java` | **Template test** | Contains only `addition_isCorrect()` (`2 + 2 == 4`); no real unit tests exist. |
| `app/src/androidTest/java/com/example/studentcareerhub/ExampleInstrumentedTest.java` | **Template test** | Contains only `useAppContext()`; no real UI/instrumented tests exist. |
| `app/src/main/res/xml/data_extraction_rules.xml` | **Template config** | Default Android backup/extraction template with `<!-- TODO: Use <include> and <exclude>... -->`. |
| `app/src/main/res/layout/activity_splash.xml` | **Placeholder logo** | Uses `@drawable/ic_home` inside a card (`<!-- App Logo Placeholder/Text icon -->`) instead of a dedicated app logo asset. |

---

## 3. Build & Dependency Observations

- **Unused Dependencies in `app/build.gradle`**:
  - `libs.retrofit` and `libs.retrofit.gson` are declared in `app/build.gradle` (and ProGuard rules in `app/proguard-rules.pro`), but `Retrofit` is not referenced anywhere in `app/src/main/java`.
  - `libs.lifecycle.viewmodel` is declared, though Activities/Fragments currently query Firestore and Room directly rather than using `ViewModel` classes.
- **Release Minification Disabled**:
  - `app/build.gradle` sets `minifyEnabled false` in `buildTypes.release` (though `app/proguard-rules.pro` is configured).
- **Deprecated API Usage**:
  - `OnboardingActivity.java` triggers a javac deprecation note during compilation.
