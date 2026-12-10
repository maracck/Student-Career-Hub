# Firebase & Google Cloud Console Setup Guide

> Project: **StudentCareerHub** (`com.example.studentcareerhub`)  
> Firebase Project ID: `studentcareerhub-ab0dc` (from `app/google-services.json`)

Some console requirements were previously scattered across `nonworking_and_templates.md` and `docs/cloud-functions.md`, but there was no single setup checklist. Use this guide to configure everything required on the **Firebase Console** and **Google Cloud Console** side.

---

## 1. Firebase Authentication

Go to **Firebase Console → Authentication → Sign-in method**:

1. **Enable Email/Password**:
   - Turn on **Email/Password** so `LoginActivity` and `RegisterActivity` do not fail with `This operation is not allowed`.
2. **Enable Google Sign-In**:
   - Turn on **Google**.
   - Expand **Web SDK configuration**, copy the **Web client ID**, and set it in your local `local.properties` (`WEB_CLIENT_ID=...`).
3. **Register App SHA-1 Fingerprints**:
   - Run `.\gradlew.bat signingReport` in the project root to get your debug **SHA-1** (and add your release keystore SHA-1 before publishing).
   - Go to **Firebase Console → Project Settings → Your apps → `com.example.studentcareerhub` → Add fingerprint** and paste the SHA-1.
   - Re-download `google-services.json` and replace `app/google-services.json` (verify `"oauth_client"` is no longer `[]`), then rebuild the app.

---

## 2. Cloud Firestore

Go to **Firebase Console → Firestore Database**:

1. **Create Database**:
   - Ensure a Firestore database has been created in your chosen region.
2. **Configure Security Rules** (*Firestore Database → Rules*):
   - Ensure authenticated users have permission to read/write the collections used by the app (`/users`, `/students`, `/employers`, `/jobs`, `/applications`, `/conversations` + `/messages`, `/notifications`) so Firestore does not fail with `PERMISSION_DENIED`.
   - For initial development/testing, you can start with authenticated access (`allow read, write: if request.auth != null;`), then tighten to per-collection ownership rules before release.
3. **Create Required Composite Indexes** (*Firestore Database → Indexes*):
   - **`jobs` collection**:
     - `status` (**Ascending**) + `createdAt` (**Descending**) — required by `StudentHomeFragment.loadRecentJobs()`.
   - Watch Logcat for any additional `FAILED_PRECONDITION: The query requires an index` links when testing filtered queries (e.g., `applications`, `conversations`, `notifications`) and click the generated link to create them.
4. **Employer Verification (Manual Admin Action)**:
   - When an employer uploads a business permit, `/employers/{uid}` sets `pendingVerification = true`.
   - An admin must manually inspect the permit and set `isVerified = true` (and `pendingVerification = false`) on `/employers/{uid}` in Firestore Console.

---

## 3. Firebase Storage

Go to **Firebase Console → Storage**:

1. **Initialize Storage**:
   - Ensure the default bucket (`studentcareerhub-ab0dc.firebasestorage.app`) is initialized.
2. **Configure Storage Security Rules** (*Storage → Rules*):
   - Allow authenticated users to upload/read their files under:
     - `/resumes/{uid}/...` (student resumes)
     - `/logos/{uid}/...` (employer logos)
     - `/permits/{uid}/...` (employer business permits)

---

## 4. Firebase Cloud Messaging & Cloud Functions

1. **Deploy Cloud Functions**:
   - Implement and deploy the 3 Node.js/TypeScript triggers specified in `docs/cloud-functions.md`:
     - `onApplicationStatusChange`
     - `onNewMessage`
     - `onNewJobMatchingSchedule`
   - Without these deployed, FCM push notifications and automatic `/notifications` documents will not be triggered.

---

## 5. Google Cloud Console (APIs & Key Restrictions)

Go to **Google Cloud Console** (for project `studentcareerhub-ab0dc`):

1. **Enable Required APIs** (*APIs & Services → Enabled APIs & services*):
   - **Cloud Firestore API**
   - **Identity Toolkit API** (Firebase Auth)
   - **Firebase Installations API**
   - **Firebase Cloud Messaging API**
   - **Maps SDK for Android** *(only if continuing with Google Maps; note the app is planned to migrate to an open-source map SDK)*
2. **Restrict API Keys** (*APIs & Services → Credentials*):
   - Select your **Android / Firebase API key** (and **Maps API key**, if used):
     - **Application restrictions**: **Android apps** → add package `com.example.studentcareerhub` + your debug/release **SHA-1** fingerprints.
     - **API restrictions**: Restrict each key to only the APIs it actually uses (for the Firebase key, make sure **Cloud Firestore API**, **Identity Toolkit API**, and **Firebase Installations API** are included so Firestore/Auth calls are not blocked with `PERMISSION_DENIED`).
3. **Local Rebuild**:
   - After updating `local.properties` (`WEB_CLIENT_ID` / `MAPS_API_KEY`) or `app/google-services.json`, run **Build → Rebuild Project** in Android Studio so `BuildConfig` and `AndroidManifest.xml` pick up the changes.

---

## 6. Firestore Collections ("Tables") & Document Fields ("Columns")

Cloud Firestore is a NoSQL document database, so **collections are created automatically on the first write** once Firestore is enabled and Security Rules allow it—you do **not** have to pre-create empty collections manually. If you want to inspect, seed, or manually edit records in **Firebase Console → Firestore Database**, here are all 7 collections (and 1 subcollection) and their exact fields:

### 6.1 `users/{uid}`
| Field | Type | Notes |
|---|---|---|
| `uid` | `string` | Matches the Firebase Auth UID / document ID |
| `name` | `string` | Display name (or business contact name) |
| `email` | `string` | User email address |
| `role` | `string` | `"STUDENT"` or `"EMPLOYER"` |
| `photoUrl` | `string` | Profile photo URL (empty string `""` by default) |
| `fcmToken` | `string` | Device FCM registration token (updated on login / token refresh) |
| `createdAt` | `timestamp` | Account creation timestamp |

### 6.2 `students/{uid}`
| Field | Type | Notes |
|---|---|---|
| `course` | `string` | College course / program (required to apply) |
| `yearLevel` | `string` | Year level (required to apply) |
| `skills` | `array<string>` | List of skills (at least 1 required to apply) |
| `scheduleAvailable` | `array<string>` | Availability tags (see `AppConstants.SCHEDULE_TAGS`) |
| `resumeUrl` | `string` | Firebase Storage download URL (optional) |

### 6.3 `employers/{uid}`
| Field | Type | Notes |
|---|---|---|
| `businessName` | `string` | Business display name |
| `logoUrl` | `string` | Firebase Storage URL for business logo |
| `address` | `string` | Business address |
| `isVerified` | `boolean` | `false` by default; **admin toggles to `true` manually** after permit review |
| `pendingVerification` | `boolean` | `true` after business permit is uploaded |
| `contactNumber` | `string` | Business contact number |
| `evidenceUrl` | `string` | Firebase Storage URL for uploaded business permit |

### 6.4 `jobs/{jobId}`
| Field | Type | Notes |
|---|---|---|
| `title` | `string` | Job title |
| `description` | `string` | Job description |
| `salary` | `number` (`double`) | Daily rate in ₱ |
| `scheduleText` | `string` | Comma-separated schedule tags |
| `location` | `string` | Human-readable address / location |
| `latitude` | `number` (`double`) | Map latitude |
| `longitude` | `number` (`double`) | Map longitude |
| `category` | `string` | One of `AppConstants.JOB_CATEGORIES` |
| `employerId` | `string` | Poster's `/users/{uid}` |
| `employerName` | `string` | Denormalized business name |
| `isVerified` | `boolean` | Denormalized employer verification status |
| `status` | `string` | `"ACTIVE"` or `"CLOSED"` |
| `createdAt` | `timestamp` | Posting timestamp |

### 6.5 `applications/{applicationId}`
| Field | Type | Notes |
|---|---|---|
| `jobId` | `string` | Target `/jobs/{jobId}` |
| `jobTitle` | `string` | Denormalized job title |
| `employerName` | `string` | Denormalized employer name |
| `studentId` | `string` | Applicant's `/users/{uid}` |
| `employerId` | `string` | Job owner's `/users/{uid}` |
| `status` | `string` | `"PENDING"`, `"VIEWED"`, `"ACCEPTED"`, `"REJECTED"`, or `"HIRED"` |
| `appliedAt` | `timestamp` | Application submission timestamp |
| `interviewDate` | `timestamp` | Set when status becomes `"ACCEPTED"` (nullable) |

### 6.6 `conversations/{conversationId}`
| Field | Type | Notes |
|---|---|---|
| `participants` | `array<string>` | `[studentId, employerId]` |
| `participantNames` | `map<string, string>` | `{ uid: displayName }` |
| `jobId` | `string` | Related `/jobs/{jobId}` |
| `jobTitle` | `string` | Related job title |
| `lastMessage` | `string` | Preview of most recent message |
| `lastTimestamp` | `timestamp` | Timestamp of most recent message |

#### Subcollection: `conversations/{conversationId}/messages/{messageId}`
| Field | Type | Notes |
|---|---|---|
| `senderId` | `string` | Sender's `/users/{uid}` |
| `senderName` | `string` | Sender display name |
| `text` | `string` | Message body |
| `read` | `boolean` | Read receipt flag |
| `timestamp` | `timestamp` | Message sent timestamp |

### 6.7 `notifications/{notificationId}`
| Field | Type | Notes |
|---|---|---|
| `userId` | `string` | Recipient `/users/{uid}` |
| `type` | `string` | `"STATUS_CHANGE"`, `"NEW_MESSAGE"`, or `"NEW_JOB"` |
| `title` | `string` | Notification title |
| `body` | `string` | Notification body |
| `data` | `map<string, string>` | Optional payload (e.g., `jobId`, written by Cloud Functions) |
| `read` | `boolean` | Whether user has read the notification |
| `createdAt` | `timestamp` | Creation timestamp |

