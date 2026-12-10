# StudentCareerHub — Codebase Report

## 1. Project Overview

**StudentCareerHub** is a native Android application (Java) connecting college students in **Camarines Norte** (centered around Daet: `14.1122°N, 122.9553°E`) with local employers for part-time job opportunities.

- **Package / Application ID**: `com.example.studentcareerhub`
- **Language**: Java (Java 11 source/target compatibility)
- **Android SDK**: `minSdk 29` (Android 10), `compileSdk 36`, `targetSdk 36`
- **Build System**: Gradle (AGP `8.11.2`, version catalog in `gradle/libs.versions.toml`)
- **UI & Architecture**: ViewBinding (`viewBinding true`), XML layouts, Jetpack Navigation (`NavHostFragment` + `BottomNavigationView`), singletons/helpers (`FirestoreHelper`, `AppDatabase`), and direct Firebase/Room calls from Activities and Fragments (no separate ViewModel/Repository layer is currently used despite Lifecycle dependencies being declared).
- **Codebase Footprint**: 50 Java source files under `app/src/main/java` and 32 XML layout files under `app/src/main/res/layout`.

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

## 4. Data Architecture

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

## 5. Key Features & Flows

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

## 6. Configuration, Gaps & Notable Observations

1. **Google Sign-In `WEB_CLIENT_ID` is empty**:
   - In `LoginActivity.java` (line 39), `WEB_CLIENT_ID = ""`. Clicking Google Sign-In currently shows a Snackbar stating it is not configured yet.
2. **Google Maps API Key missing from `AndroidManifest.xml`**:
   - `MapPickerActivity`, `JobDetailActivity`, and `SearchFragment` all instantiate `SupportMapFragment`, but `app/src/main/AndroidManifest.xml` does not declare `<meta-data android:name="com.google.android.geo.API_KEY" ... />`. Maps will fail to render tiles without a valid API key in the manifest.
3. **Cloud Functions not in repository**:
   - `docs/cloud-functions.md` specifies the Node.js/TypeScript Cloud Functions for push notifications and `/notifications` writes, but no `functions/` directory exists in this workspace (assumed deployed separately).
4. **Release minification disabled**:
   - `app/build.gradle` sets `minifyEnabled false` in `release`, though `app/proguard-rules.pro` is configured for Firebase, Room, Retrofit/Gson, and Glide.
5. **Minimal test coverage & unused template files**:
   - Only default template tests exist (`ExampleUnitTest.java`, `ExampleInstrumentedTest.java`).
   - `MainActivity.java` (`activity_main.xml`) remains in `ui/common/` as an unused template activity (not registered in `AndroidManifest.xml`).
