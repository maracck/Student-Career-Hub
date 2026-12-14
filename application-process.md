# Student Career Hub — Current Application Process

This document describes the end-to-end job application workflow as currently implemented in the app.

## 1. Status Lifecycle

```mermaid
flowchart LR
    A[Student Submits] --> B[PENDING]
    B -->|Student withdraws| W[Deleted]
    B -->|Employer opens Applicants list| C[VIEWED]
    B -->|Employer accepts| D[ACCEPTED / Interview]
    C -->|Employer accepts| D
    B -->|Employer rejects| E[REJECTED]
    C -->|Employer rejects| E
    D -->|Employer rejects| E
    D -->|Employer hires| F[HIRED]
```

| Status Constant | UI Label (Student) | Meaning |
|---|---|---|
| `PENDING` | Pending | Submitted; employer has not opened the job's applicants list yet. |
| `VIEWED` | Viewed | Automatically set when the employer opens the job's applicants list. |
| `ACCEPTED` | Interview | Employer accepted the applicant and scheduled an interview date/time. |
| `HIRED` | Hired | Employer confirmed the hire. Job stays open for additional hires until closed manually. |
| `REJECTED` | Rejected | Employer declined the applicant (optional reason sent in notification). |

---

## 2. Student Flow

### A. Applying for a Job (`JobDetailActivity`)
When a student taps **Apply** on [JobDetailActivity.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/JobDetailActivity.java#L211-L289):

1. **Authentication check:** Ensures the user is signed in (`AuthHelper.isLoggedIn()`).
2. **Profile completion check:** Requires a complete student profile (`ProfileCompletionUtil.isComplete(currentStudent)` — course, year level, and at least 1 skill). If incomplete, a dialog lists the missing fields.
3. **Unverified employer warning:** If `currentJob.isVerified` is `false`, a warning dialog lets the student choose **Cancel** or **Proceed Anyway**.
4. **Duplicate check:** Queries `/applications` where `jobId == currentJob.jobId` **and** `studentId == uid`. If a match exists, shows `"You have already applied for this job."` and updates the button to **Already Applied**.
5. **Create application:** Adds a new document to `/applications` with `status = "PENDING"`, disables the Apply button, and shows confirmation.

### B. Tracking & Withdrawing (`ApplicationsFragment`)
In [ApplicationsFragment.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/ApplicationsFragment.java#L62-L188):

- Queries `/applications` where `studentId == uid`, sorted newest-first by `appliedAt`.
- Filter chips with live counts: **All**, **Pending** (groups `PENDING` + `VIEWED`), **Interview** (`ACCEPTED`), **Hired** (`HIRED`), and **Rejected** (`REJECTED`).
- Supports pull-to-refresh (`SwipeRefreshLayout`) and skeleton loading on first load.
- **Withdraw:** Students can withdraw only `PENDING` applications. Confirming the dialog deletes the document from `/applications`.

---

## 3. Employer Flow (`ApplicantsActivity`)

In [ApplicantsActivity.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/employer/ApplicantsActivity.java#L76-L365):

1. **Load applicants:** Queries `/applications` where `jobId == jobId` **and** `employerId == uid` (required by Firestore security rules).
   - Sorts by status rank: `PENDING` → `VIEWED` → `ACCEPTED` → `HIRED` → `REJECTED`.
   - Updates top counters: Pending (`PENDING` + `VIEWED`), Accepted (`ACCEPTED`), and Hired (`HIRED`).
   - Resolves each student's display name from `/users/{studentId}`.
2. **Auto-mark as `VIEWED`:** Any `PENDING` application is automatically updated to `VIEWED` when loaded.
3. **Actions per applicant:**
   - **View Profile:** Opens `StudentProfileViewActivity` for the applicant.
   - **Message:** Calls `ConversationHelper.getOrCreateConversation(...)` and opens `ChatActivity`.
   - **Accept (Interview):** Opens a `DatePickerDialog` followed by a `TimePickerDialog`, updates `status = "ACCEPTED"` and `interviewDate`.
   - **Reject:** Opens a confirmation dialog with an optional reason text field, then updates `status = "REJECTED"`.
   - **Hire:** Opens a confirmation dialog, then updates `status = "HIRED"`.

---

## 4. Automated Side Effects

| Trigger | Action |
|---|---|
| Status changes to `VIEWED` or `ACCEPTED` | Automatically calls `ConversationHelper.getOrCreateConversation(...)` to ensure a 1-to-1 chat exists between student and employer for the job. |
| Status changes to `ACCEPTED`, `REJECTED`, or `HIRED` | Creates an in-app notification document in `/notifications` for the student (`type = "STATUS_CHANGE"`, `read = false`). If rejected with a reason, appends `" Reason: <reason>"` to the notification body. |

---

## 5. Firestore Data Model (`/applications/{applicationId}`)

Defined in [Application.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/data/model/Application.java):

| Field | Type | Notes |
|---|---|---|
| `applicationId` | `String` (`@DocumentId`) | Firestore document ID |
| `jobId` | `String` | Target job ID |
| `jobTitle` | `String` | Denormalized for display |
| `employerName` | `String` | Denormalized for display |
| `studentId` | `String` | Applicant UID |
| `employerId` | `String` | Job owner UID |
| `status` | `String` | `PENDING`, `VIEWED`, `ACCEPTED`, `HIRED`, or `REJECTED` |
| `appliedAt` | `Date` (`@ServerTimestamp`) | Creation timestamp |
| `interviewDate` | `Date` (nullable) | Set when accepted for interview |

---

## 6. Firestore Security Rules

From [firestore.rules](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/firestore.rules#L77-L85):

- **Read / Update:** Allowed only for the involved `studentId` or `employerId`.
  - Queries on `/applications` **must** filter by `studentId == uid` or `employerId == uid` (Firestore rejects broader queries with `PERMISSION_DENIED`).
- **Create:** Allowed only when `request.resource.data.studentId == request.auth.uid`.
- **Delete:** Allowed only when `resource.data.studentId == request.auth.uid` (used for withdrawal).

---

## 7. Current Notes / Potential Gaps

- **No employer notification on new application:** Submitting an application does not currently create a `/notifications` document for the employer.
- **Rejection reason not persisted on the application doc:** The optional rejection reason is included in the student's notification `body`, but not stored as a field on `/applications/{applicationId}`.
- **Withdrawal guard is client-side only:** `ApplicationsFragment` only allows withdrawing `PENDING` applications in the UI; `firestore.rules` permits delete by `studentId` regardless of `status`.

---

## 8. Current Code Structure

```text
app/src/main/
├── java/com/example/studentcareerhub/
│   ├── StudentCareerHubApp.java            # OSMDroid & notification channel init
│   ├── data/
│   │   ├── AppConstants.java               # Roles, statuses, categories, collections, map defaults
│   │   ├── local/                          # Room (saved/bookmarked jobs only)
│   │   │   ├── AppDatabase.java
│   │   │   ├── JobDao.java
│   │   │   └── JobEntity.java
│   │   ├── model/                          # Firestore POJOs
│   │   │   ├── Application.java
│   │   │   ├── Conversation.java
│   │   │   ├── Employer.java
│   │   │   ├── Job.java
│   │   │   ├── Message.java
│   │   │   ├── Notification.java
│   │   │   ├── Student.java
│   │   │   └── User.java
│   │   └── remote/
│   │       └── FirestoreHelper.java        # Singleton Firestore collection/doc references
│   ├── service/
│   │   └── FCMService.java                 # Push notification handling
│   ├── ui/
│   │   ├── adapter/                        # Shared RecyclerView adapters
│   │   │   ├── ApplicantAdapter.java
│   │   │   ├── ApplicationAdapter.java
│   │   │   ├── ConversationAdapter.java
│   │   │   ├── EmployerJobAdapter.java
│   │   │   ├── JobAdapter.java
│   │   │   ├── MessageAdapter.java
│   │   │   └── NotificationAdapter.java
│   │   ├── admin/                          # Admin portal (Dashboard, Verifications, Account)
│   │   │   ├── AdminAccountFragment.java
│   │   │   ├── AdminDashboardFragment.java
│   │   │   ├── AdminEmployerAdapter.java
│   │   │   ├── AdminMainActivity.java
│   │   │   ├── AdminVerificationDetailActivity.java
│   │   │   └── AdminVerificationsFragment.java
│   │   ├── auth/                           # Sign-in, Student/Employer & Admin sign-up
│   │   │   ├── AccountCreatedActivity.java
│   │   │   ├── AdminRegisterActivity.java
│   │   │   ├── LoginActivity.java
│   │   │   └── RegisterActivity.java
│   │   ├── chat/                           # Real-time 1-to-1 messaging
│   │   │   ├── ChatActivity.java
│   │   │   └── ChatListFragment.java
│   │   ├── common/                         # Shared screens
│   │   │   ├── MapPickerActivity.java
│   │   │   ├── NotificationsActivity.java
│   │   │   ├── OnboardingActivity.java
│   │   │   └── SplashActivity.java
│   │   ├── employer/                       # Employer screens
│   │   │   ├── ApplicantsActivity.java
│   │   │   ├── CreateJobActivity.java
│   │   │   ├── EditJobActivity.java
│   │   │   ├── EmployerHomeFragment.java
│   │   │   ├── EmployerMainActivity.java
│   │   │   ├── EmployerProfileFragment.java
│   │   │   └── StudentProfileViewActivity.java
│   │   └── student/                        # Student screens
│   │       ├── ApplicationsFragment.java
│   │       ├── FilterBottomSheet.java
│   │       ├── JobDetailActivity.java
│   │       ├── SearchFragment.java
│   │       ├── StudentHomeFragment.java
│   │       ├── StudentMainActivity.java
│   │       └── StudentProfileFragment.java
│   └── util/                               # Helpers & utilities
│       ├── AuthHelper.java
│       ├── AvatarLoader.java
│       ├── CloudinaryUploadUtil.java
│       ├── ConversationHelper.java
│       ├── DateUtil.java
│       ├── ImageEncodingUtil.java
│       ├── MapTileHelper.java
│       ├── NotificationBellHelper.java
│       ├── NotificationHelper.java
│       ├── ProfileCompletionUtil.java
│       ├── SkeletonHelper.java
│       ├── SnackbarHelper.java
│       └── ToolbarHelper.java
└── res/
    ├── layout/                             # Activity, fragment, dialog, bottom-sheet & item XMLs
    ├── menu/                               # admin, employer, student bottom nav & toolbar menus
    ├── navigation/                         # admin_nav_graph, employer_nav_graph, student_nav_graph
    ├── drawable/                           # Vector icons, backgrounds, animated check drawable
    └── values/                             # colors, strings, themes
```

Key root configuration files:
- [firestore.rules](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/firestore.rules) — Firestore access rules for all collections, including `/adminInvites`, `/users`, `/employers`, `/verificationHistory`, and `/applications`.
- [AndroidManifest.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/AndroidManifest.xml) — Registered activities, permissions, and `FCMService`.
- [build.gradle](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/build.gradle) — Dependencies and `BuildConfig` fields (`WEB_CLIENT_ID`, `CARTO_API_KEY`, Cloudinary keys).

---

## 9. Current Tech Stack

| Layer | Technology / Library | Version | Purpose |
|---|---|---|---|
| **Language** | Java | 11 | App source code |
| **Platform & SDK** | Android (`compileSdk` / `targetSdk` / `minSdk`) | 36 / 36 / 29 | Android 10+ native app |
| **Build System** | Gradle / Android Gradle Plugin (AGP) | 8.11.2 | Compilation, ViewBinding, BuildConfig, R8 release minification |
| **UI & Design** | Material Components (`com.google.android.material`) | 1.10.0 | Material 3 UI components, chips, cards, dialogs, bottom navigation |
| | AndroidX AppCompat | 1.6.1 | Backward-compatible activities and theming |
| | AndroidX ConstraintLayout | 2.1.4 | Responsive layouts |
| | AndroidX Activity | 1.8.0 | Activity Result API & back-press dispatcher |
| | AndroidX SwipeRefreshLayout | 1.1.0 | Pull-to-refresh on lists |
| | ViewBinding | Built-in | Type-safe view access |
| **Navigation & Architecture** | Jetpack Navigation (Fragment + UI) | 2.7.7 | Bottom-nav graphs for Student, Employer, and Admin portals |
| | Jetpack Lifecycle (ViewModel + LiveData) | 2.7.0 | Lifecycle-aware state and Room observation |
| **Backend & Cloud** | Firebase BoM | 33.0.0 | Aligned Firebase library versions |
| | Firebase Authentication | via BoM | Email/password & Google Sign-In |
| | Cloud Firestore | via BoM | Users, students, employers, jobs, applications, chat, notifications, admin invites |
| | Firebase Cloud Messaging (FCM) | via BoM | Push notifications (`FCMService`) |
| | Firebase Analytics | via BoM | Basic usage analytics |
| | Google Services Plugin | 4.4.1 | `google-services.json` integration |
| **Google Sign-In** | AndroidX Credentials & Play Services Auth | 1.5.0 / 21.0.0 | Credential Manager flow |
| | Google Identity (`googleid`) | 1.2.0 | Google ID token sign-in |
| **Local Storage** | Room Database (`SQLite`) | 2.6.1 | Locally saved/bookmarked jobs (`JobEntity`) |
| **Media & Networking** | OkHttp | 4.12.0 | HTTP uploads to Cloudinary |
| | Cloudinary (unsigned upload preset) | REST API | Business permits, resumes, and images |
| | Glide | 4.16.0 | Image loading and caching |
| **Maps & Location** | OSMDroid (`osmdroid-android`) | 6.1.20 | Interactive maps & location picker |
| | CARTO Voyager Raster Basemaps | API-keyed | Map tiles (`MapTileHelper` with `CARTO_API_KEY`) |
| **Testing** | JUnit | 4.13.2 | Local unit tests |
| | AndroidX Test JUnit / Espresso | 1.1.5 / 3.5.1 | Instrumented UI tests |

Secrets (`WEB_CLIENT_ID`, `CARTO_API_KEY`, `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_UPLOAD_PRESET`) are stored in gitignored `local.properties` and exposed via `BuildConfig`.
