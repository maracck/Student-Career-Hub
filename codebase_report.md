# StudentCareerHub — Codebase Report

## 1. Project Overview

**StudentCareerHub** is a native Android application (Java) connecting college students in **Camarines Norte** (centered around Daet: `14.1122°N, 122.9553°E`) with local employers for part-time job opportunities.

- **Package / Application ID**: `com.example.studentcareerhub`
- **Language**: Java (Java 11 source/target compatibility)
- **Android SDK**: `minSdk 29` (Android 10), `compileSdk 36`, `targetSdk 36`
- **Build System**: Gradle (AGP `8.11.2`, version catalog in `gradle/libs.versions.toml`)
- **UI & Architecture**: ViewBinding (`viewBinding true`), BuildConfig (`buildConfig true`), XML layouts, Jetpack Navigation (`NavHostFragment` + `BottomNavigationView`), singletons/helpers (`FirestoreHelper`, `AppDatabase`), and direct Firebase/Room calls from Activities and Fragments (no separate ViewModel/Repository layer is currently used despite Lifecycle dependencies being declared).
- **Secret Management**: `app/build.gradle` injects `MAPS_API_KEY` (via `manifestPlaceholders`) and `WEB_CLIENT_ID` (via `BuildConfig.WEB_CLIENT_ID`) from gitignored `local.properties`.
- **Codebase Footprint**: 50 Java source files under `app/src/main/java`, 32 XML layout files under `app/src/main/res/layout`, and 19 drawable resources under `app/src/main/res/drawable`.

---

## 2. Tech Stack & Dependencies

Defined in `gradle/libs.versions.toml` and `app/build.gradle`:

| Category | Library / Version | Purpose |
|---|---|---|
| **AndroidX UI** | `appcompat` `1.6.1`, `material` `1.10.0`, `activity` `1.8.0`, `constraintlayout` `2.1.4` | Core UI components & Material 3 styling |
| **Navigation** | `navigation-fragment` / `navigation-ui` `2.7.7` | Student (5-tab) & Employer (3-tab) bottom navigation |
| **Lifecycle** | `lifecycle-viewmodel` / `lifecycle-livedata` `2.7.0` | LiveData observation (e.g., Room `JobDao` queries) |
| **Authentication** | `credentials` `1.5.0`, `credentials-play-services-auth` `1.5.0`, `googleid` `1.2.0`, `play-services-auth` `21.0.0` | Email/Password & Credential Manager Google Sign-In |
| **Firebase** | `firebase-bom` `33.0.0` (`firebase-auth`, `firebase-firestore`, `firebase-storage`, `firebase-messaging`, `firebase-analytics`) | Auth, Cloud Firestore, Storage, FCM push notifications |
| **Local Persistence** | `room-runtime` / `room-compiler` `2.6.1` | Offline bookmarking of saved jobs (`saved_jobs` table) |
| **Maps** | `play-services-maps` `18.2.0` | Location picker, job detail mini-map, nearby jobs map |
| **Media & Networking** | `glide` `4.16.0`, `retrofit` `2.9.0`, `converter-gson` `2.9.0` | Image loading (logos, permits); Retrofit declared for networking |
| **Testing** | `junit` `4.13.2`, `ext.junit` `1.1.5`, `espresso-core` `3.5.1` | Unit & instrumented test scaffolding |

---

## 3. Package & Directory Structure

```text
app/src/main/java/com/example/studentcareerhub/
├── data/
│   ├── AppConstants.java              # Categories, schedule tags, statuses, roles, map defaults
│   ├── local/
│   │   ├── AppDatabase.java           # Room DB ("student_career_hub_db", v1)
│   │   ├── JobDao.java                # CRUD + LiveData queries for saved jobs
│   │   └── JobEntity.java             # Room @Entity ("saved_jobs")
│   ├── model/                         # Firestore POJOs
│   │   ├── Application.java
│   │   ├── Conversation.java
│   │   ├── Employer.java
│   │   ├── Job.java
│   │   ├── Message.java
│   │   ├── Notification.java
│   │   ├── Student.java
│   │   └── User.java
│   └── remote/
│       └── FirestoreHelper.java       # Singleton exposing typed Collection/Document references
├── service/
│   └── FCMService.java                # FirebaseMessagingService for token refresh & push display
├── ui/
│   ├── adapter/                       # 7 RecyclerView adapters
│   │   ├── ApplicantAdapter.java
│   │   ├── ApplicationAdapter.java
│   │   ├── ConversationAdapter.java
│   │   ├── EmployerJobAdapter.java
│   │   ├── JobAdapter.java
│   │   ├── MessageAdapter.java
│   │   └── NotificationAdapter.java
│   ├── auth/
│   │   ├── LoginActivity.java
│   │   └── RegisterActivity.java
│   ├── chat/
│   │   ├── ChatActivity.java
│   │   └── ChatListFragment.java
│   ├── common/
│   │   ├── MainActivity.java          # Unused/template EdgeToEdge activity
│   │   ├── MapPickerActivity.java
│   │   ├── NotificationsActivity.java
│   │   ├── OnboardingActivity.java
│   │   └── SplashActivity.java        # Launcher activity
│   ├── employer/
│   │   ├── ApplicantsActivity.java
│   │   ├── CreateJobActivity.java
│   │   ├── EditJobActivity.java
│   │   ├── EmployerHomeFragment.java
│   │   ├── EmployerMainActivity.java
│   │   ├── EmployerProfileFragment.java
│   │   └── StudentProfileViewActivity.java
│   └── student/
│       ├── ApplicationsFragment.java
│       ├── FilterBottomSheet.java
│       ├── JobDetailActivity.java
│       ├── SearchFragment.java
│       ├── StudentHomeFragment.java
│       ├── StudentMainActivity.java
│       └── StudentProfileFragment.java
└── util/
    ├── AuthHelper.java                # Current UID, login check, signOut()
    ├── ConversationHelper.java        # Find or auto-create 1-to-1 job conversation
    ├── DateUtil.java                  # Date formatting helpers
    ├── NotificationBellHelper.java    # Toolbar bell icon & unread badge listener
    ├── NotificationHelper.java        # Notification channels, local notification, FCM token sync
    └── ProfileCompletionUtil.java     # Validates student course, yearLevel, and >=1 skill
```

---

## 4. System Design & Architecture Patterns

1. **Serverless BaaS (Backend-as-a-Service) Architecture**:
   - **What**: Uses Firebase Auth, Cloud Firestore, Firebase Storage, and FCM instead of a custom backend API server (with `docs/cloud-functions.md` specifying 3 event-driven Cloud Functions for server-side triggers).
   - **Why**: Eliminates backend hosting/boilerplate, gives built-in auth/storage/real-time sync, and fits a small team/MVP scope.

2. **Role-Based Dual-Shell Navigation**:
   - **What**: `SplashActivity` and `LoginActivity` inspect `/users/{uid}.role` (`STUDENT` or `EMPLOYER`) and route into two distinct single-activity Fragment hosts: `StudentMainActivity` (`student_nav_graph.xml`, 5 tabs) and `EmployerMainActivity` (`employer_nav_graph.xml`, 3 tabs), while sharing common Activities/Fragments (`ChatListFragment`, `ChatActivity`, `NotificationsActivity`, `MapPickerActivity`).
   - **Why**: Keeps role-specific navigation graphs and permissions cleanly separated without duplicating shared messaging/notification/map components.

3. **Hybrid Storage (Firestore + Local Room Database)**:
   - **What**: Cloud Firestore holds shared, multi-user data (`users`, `jobs`, `applications`, `conversations`, `notifications`), while Room (`AppDatabase` / `saved_jobs`) stores a student's bookmarked jobs locally on-device with `LiveData`.
   - **Why**: Bookmarks are personal to the device/user; keeping them in Room provides instant offline access, reactive UI updates (`observeSavedJobs`), and avoids extra Firestore read/write costs.

4. **Denormalized NoSQL Document Schema**:
   - **What**: Documents duplicate key display fields—for example, `jobs` stores `employerName` and `isVerified`; `applications` stores `jobTitle` and `employerName`; `conversations` stores `participantNames{}`, `jobTitle`, and `lastMessage`.
   - **Why**: Firestore has no SQL joins; denormalization allows `JobAdapter`, `ApplicationAdapter`, and `ConversationAdapter` to render full list cards from a single query without N+1 follow-up reads.

5. **Lightweight UI-to-Helper Pattern (Direct SDK Calls + Singletons)**:
   - **What**: Activities/Fragments bind views via ViewBinding and call `FirestoreHelper` / `AppDatabase` singletons and stateless utility classes (`AuthHelper`, `ConversationHelper`, `ProfileCompletionUtil`, `NotificationHelper`, `NotificationBellHelper`) directly, rather than using MVVM `ViewModel` + `Repository` layers.
   - **Why**: Reduces boilerplate and speeds up feature implementation for a 50-class codebase, at the trade-off of tighter coupling between UI controllers and Firebase/Room SDKs (making unit testing harder).

6. **Event-Driven Real-Time Listeners**:
   - **What**: `ChatActivity`, `ChatListFragment`, and `NotificationBellHelper` attach Firestore `addSnapshotListener` observers, paired with `FCMService` for background push notifications.
   - **Why**: Provides live chat updates and real-time unread badge counts without manual polling.

7. **Build-Time Secret Injection**:
   - **What**: `app/build.gradle` reads `MAPS_API_KEY` and `WEB_CLIENT_ID` from gitignored `local.properties` into `manifestPlaceholders` and `BuildConfig.WEB_CLIENT_ID`.
   - **Why**: Prevents API keys and OAuth client IDs from being hardcoded in source files or committed to Git.

---

## 5. Data Architecture

### 4.1 Cloud Firestore Collections (`FirestoreHelper` & `AppConstants`)
- `/users/{uid}` — Core user record (`uid`, `name`, `email`, `role` [`STUDENT` | `EMPLOYER`], `photoUrl`, `fcmToken`, `createdAt`).
- `/students/{uid}` — Student profile (`course`, `yearLevel`, `skills[]`, `scheduleAvailable[]`, `resumeUrl`).
- `/employers/{uid}` — Business profile (`businessName`, `logoUrl`, `address`, `isVerified`, `pendingVerification`, `contactNumber`, `evidenceUrl`).
- `/jobs/{jobId}` — Job postings (`title`, `description`, `salary`, `scheduleText`, `location`, `category`, `employerId`, `employerName`, `isVerified`, `status` [`ACTIVE` | `CLOSED`], `createdAt`, `latitude`, `longitude`).
- `/applications/{appId}` — Job applications (`jobId`, `jobTitle`, `employerName`, `studentId`, `employerId`, `status` [`PENDING` | `VIEWED` | `ACCEPTED` | `REJECTED` | `HIRED`], `appliedAt`, `interviewDate`).
- `/conversations/{convId}` — 1-to-1 chat threads tied to a `(studentId, employerId, jobId)` triple (`participants[]`, `participantNames{}`, `jobId`, `jobTitle`, `lastMessage`, `lastTimestamp`), with a `/messages/{msgId}` subcollection (`senderId`, `senderName`, `text`, `read`, `timestamp`).
- `/notifications/{notifId}` — In-app notification feed (`userId`, `type`, `title`, `body`, `data{}`, `read`, `createdAt`).

### 4.2 Local Room Database (`AppDatabase`)
- Database name: `student_career_hub_db` (version 1).
- Single entity `JobEntity` mapped to table `saved_jobs` for bookmarked jobs, queried via `JobDao` with both synchronous and `LiveData` methods.

---

## 6. Key Features & Flows

1. **Entry & Authentication**:
   - `SplashActivity` checks Firebase Auth state, syncs the FCM token via `NotificationHelper.syncFcmToken()`, reads `/users/{uid}` for `role`, and routes to `StudentMainActivity`, `EmployerMainActivity`, `OnboardingActivity`, or `LoginActivity`.
   - `LoginActivity` supports Email/Password login and Google Sign-In via `CredentialManager`.
   - `RegisterActivity` handles new account creation for both `STUDENT` and `EMPLOYER` roles (including pre-filled Google Sign-In onboarding).

2. **Student Experience (`StudentMainActivity` + `student_nav_graph.xml`)**:
   - **Home (`StudentHomeFragment`)**: Stats summary + recent active jobs.
   - **Search (`SearchFragment` + `FilterBottomSheet`)**: Browse/Saved tabs, category/salary/schedule-overlap/verified-only/distance filters, sorting, and a toggleable `SupportMapFragment` showing nearby job markers (default 25 km radius around Daet).
   - **Job Detail (`JobDetailActivity`)**: Full job details, mini-map, Save/Unsave bookmark (Room), and Apply button gated by `ProfileCompletionUtil` (requires `course`, `yearLevel`, and at least 1 skill) with an unverified-employer warning when applicable.
   - **Applications (`ApplicationsFragment`)**: Status filter chips and withdrawal for `PENDING` applications.
   - **Profile (`StudentProfileFragment`)**: Edit academic details, skills, schedule availability tags, upload resume to Firebase Storage, and sign out.

3. **Employer Experience (`EmployerMainActivity` + `employer_nav_graph.xml`)**:
   - **Jobs (`EmployerHomeFragment`)**: Employer dashboard stats + job list + FAB to launch `CreateJobActivity`.
   - **Job Management (`CreateJobActivity`, `EditJobActivity`, `MapPickerActivity`)**: Create, edit, and close jobs with map-picked coordinates.
   - **Applicant Review (`ApplicantsActivity`, `StudentProfileViewActivity`)**: Auto-marks `PENDING` as `VIEWED`, supports `ACCEPTED` (with interview date/time), `REJECTED`, and `HIRED`. Auto-creates/opens a 1-to-1 conversation via `ConversationHelper` when transitioning to `VIEWED` or `ACCEPTED`.
   - **Profile (`EmployerProfileFragment`)**: Business info, logo upload, business permit upload (`pendingVerification`), verification status display, and sign out.

4. **Messaging & Notifications**:
   - **Chat (`ChatListFragment`, `ChatActivity`)**: Real-time Firestore snapshot listeners for conversations and messages, with read-state updates.
   - **Notifications (`FCMService`, `NotificationHelper`, `NotificationBellHelper`, `NotificationsActivity`)**: 3 notification channels (`channel_applications`, `channel_messages`, `channel_jobs`), toolbar bell with unread badge, and mark-all-read support.
   - **Cloud Functions Spec (`docs/cloud-functions.md`)**: Documents 3 server-side triggers (`onApplicationStatusChange`, `onNewMessage`, `onNewJobMatchingSchedule`) expected to run in Firebase Cloud Functions.

---

## 7. Configuration, Gaps & Notable Observations

For a full list of currently non-working parts, runtime issues, and template files, see `nonworking_and_templates.md`.

1. **Firebase Console & Auth Setup**:
   - `LoginActivity.java` reads `BuildConfig.WEB_CLIENT_ID` from `local.properties` (where `WEB_CLIENT_ID` is populated) and shows a simplified `"Sign-in failed: Incorrect Email/Password"` message for invalid credentials.
   - `app/google-services.json` currently has `"oauth_client": []`; ensure debug/release SHA-1 fingerprints are registered in Firebase Console and `google-services.json` is re-downloaded for Google Sign-In.
2. **UI & Edge-to-Edge Polish Applied**:
   - Added `android:fitsSystemWindows="true"` on `activity_student_main.xml`, `activity_employer_main.xml`, and `activity_job_detail.xml` to prevent status bar overlap.
   - Updated `ChatActivity` / `activity_chat.xml` / `AndroidManifest.xml` with `adjustResize`, `systemBars() | ime()` insets, `IME_ACTION_SEND`, back arrow (`ic_arrow_back`), and send icon (`ic_send`), plus employer `businessName` fallback resolution in `ApplicantsActivity`.
   - Updated `login_activity.xml` with `ic_email`, `ic_lock`, and `ic_google`, equalized employer stat card heights in `fragment_employer_home.xml`, and added the **Rejected** filter chip in `ApplicationsFragment`.
   - Remaining Priority 3 & 4 UI items are tracked in `student-career-hub-ui-improvements.md`.
3. **Google Maps API Key & Planned Open-Source Migration**:
   - `AndroidManifest.xml` declares `com.google.android.geo.API_KEY` using `${MAPS_API_KEY}` from `local.properties`, where `MAPS_API_KEY` is currently empty.
   - The Google Maps SDK integration is subject to being replaced with an open-source map solution (e.g., OSMDroid or MapLibre).
4. **User Model `@DocumentId` Fix**:
   - Removed `@DocumentId` from `User.uid` in `User.java` because `RegisterActivity` writes `"uid"` as a document field in `/users/{uid}`, which previously caused a Firestore `RuntimeException` crash in `StudentHomeFragment`.
5. **Cloud Functions not in repository**:
   - `docs/cloud-functions.md` specifies the Node.js/TypeScript Cloud Functions for push notifications and `/notifications` writes, but no `functions/` directory exists in this workspace (assumed deployed separately).
6. **Release minification disabled & unused dependencies**:
   - `app/build.gradle` sets `minifyEnabled false` in `release`, though `app/proguard-rules.pro` is configured for Firebase, Room, Retrofit/Gson, and Glide. `Retrofit` and `ViewModel` dependencies are declared but unused.
7. **Minimal test coverage & unused template files**:
   - Only default template tests exist (`ExampleUnitTest.java`, `ExampleInstrumentedTest.java`).
   - `MainActivity.java` (`activity_main.xml`) remains in `ui/common/` as an unused template activity (not registered in `AndroidManifest.xml`).
