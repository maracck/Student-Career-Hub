# StudentCareerHub — Development Progress Tracker


> A mobile platform connecting college students in **Camarines Norte** with verified part-time job opportunities from local employers.

---

## Design Decisions Summary

| # | Decision | Answer |
|---|----------|--------|
| 1 | Target audience | Filipino college students in Camarines Norte; English UI; ₱ currency |
| 2 | Employer verification | Upload business permit photo → admin manually toggles `isVerified` in Firestore |
| 3 | Job categories | Fixed list of 10 predefined categories |
| 4 | Salary format | Single ₱ value per day (e.g., ₱500/day) |
| 5 | Application statuses | `PENDING → VIEWED → ACCEPTED → HIRED` or `REJECTED`; students can withdraw while `PENDING` |
| 6 | ACCEPTED meaning | Invited for interview (`interviewDate` set); `HIRED` = separate final status |
| 7 | HIRED behavior | Employer manually marks HIRED; job stays open for multiple hires; employer manually closes |
| 8 | Chat scope | 1-to-1, tied to a job application; auto-created when employer sets VIEWED or ACCEPTED |
| 9 | Chat features | Text-only for now |
| 10 | Student profile | Required before applying: course, yearLevel, and ≥1 skill must be filled |
| 11 | Resume | Optional (some jobs don't need one) |
| 12 | Schedule matching | Tag-based: students pick availability tags, jobs declare schedule tags, search filters by overlap |
| 13 | Room usage | Saved/bookmarked jobs only; main feed from Firestore |
| 14 | Maps | Student: nearby jobs map view; Employer: location picker when posting |
| 15 | Map defaults | Center on Daet (14.1122°N, 122.9553°E), ~25 km radius |
| 16 | Location | Request GPS permission; fall back to Daet center if denied |
| 17 | Push notifications | Status changes, new messages, job matches for saved search/schedule |
| 18 | In-app notifications | Bell icon in toolbar → notification list from Firestore |
| 19 | Unverified employers | Can post jobs; jobs show "Unverified" badge; student sees warning before applying |
| 20 | Permit upload | Optional during registration; prompt on Profile screen |
| 21 | Student Home | Stats cards (pending apps, interviews, saved) + "Recent Jobs" list |
| 22 | Employer Home | Stats dashboard + their job list + FAB to create new job |
| 23 | Job detail | Full info + mini-map + Apply (gated by profile) + Save bookmark |
| 24 | Saved jobs | "Saved" tab within Search screen (Browse / Saved tabs) |
| 25 | Search filters | Category, salary min, schedule match, distance/nearby, verified-only, sort (newest/salary/nearest) |
| 26 | Facebook Login | **Remove** — Google + Email/Password only |
| 27 | Employer job mgmt | Edit and close allowed; no reopen (create new instead) |
| 28 | Logout | On Profile screen for both roles; no "Delete Account" for now |
| 29 | Google Sign-In | Needs `WEB_CLIENT_ID` configured in Firebase Console |

---

## Schedule Tags (shared by students & jobs)

| Tag |
|-----|
| MWF Morning |
| MWF Afternoon |
| MWF Evening |
| TTh Morning |
| TTh Afternoon |
| TTh Evening |
| Saturday |
| Sunday |
| Weekdays (Flexible) |
| Weekends (Flexible) |

## Job Categories

| Category |
|----------|
| Food & Beverage |
| Retail / Sales |
| Tutoring / Education |
| Delivery / Logistics |
| Admin / Office Work |
| Agriculture |
| Construction / Labor |
| Freelance / Online |
| Events / Promotions |
| Other |

---

## Firestore Collections Schema

```
/users/{uid}          → { uid, name, email, role, photoUrl, createdAt }
/students/{uid}       → { course, yearLevel, skills[], scheduleAvailable[], resumeUrl }
/employers/{uid}      → { businessName, logoUrl, address, isVerified, pendingVerification, contactNumber, evidenceUrl }
/jobs/{jobId}         → { title, description, salary, scheduleText, location, category, employerId, employerName, isVerified, status, createdAt, latitude, longitude }
/applications/{appId} → { jobId, jobTitle, employerName, studentId, employerId, status, appliedAt, interviewDate }
/conversations/{id}   → { participants[], participantNames{}, jobId, jobTitle, lastMessage, lastTimestamp }
  /messages/{msgId}   → { senderId, senderName, text, read, timestamp }
/notifications/{id}   → { userId, type, title, body, data{}, read, createdAt }
```

---

## Development Phases

---

### Phase 1: Foundation & Cleanup
> Set up the base infrastructure all other phases depend on.

- [x] Remove `com.facebook.android:facebook-login` from `app/build.gradle`
- [x] Create `AppConstants.java` — categories list, schedule tags, status enums
- [x] Create `FirestoreHelper.java` — singleton with collection references and common queries
- [x] Create `Room` setup: `AppDatabase`, `JobDao`, `JobEntity` (for saved/bookmarked jobs)
- [x] Create `ProfileCompletionUtil.java` — checks if student profile meets minimum requirements
- [x] Create base `RecyclerView.Adapter` patterns (`JobAdapter`, `ApplicationAdapter`)
- [x] Add string resources for all UI labels

**Status: ✅ Done**

---

### Phase 2: Student Profile
> Students must complete their profile before applying to jobs.

- [x] Build `fragment_student_profile.xml` — edit form (name display, course, year level, skills chips, schedule tag selector, resume upload button, logout)
- [x] Implement `StudentProfileFragment.java` — load/save from Firestore `/students/{uid}` and `/users/{uid}`
- [x] Resume upload to Firebase Storage (`/resumes/{uid}/filename`)
- [x] Logout button → `FirebaseAuth.signOut()` → navigate to `LoginActivity`
- [x] Profile completeness indicator (banner if incomplete)

**Status: ✅ Done**

---

### Phase 3: Employer Profile & Verification
> Employers set up their business profile and upload verification documents.

- [x] Build `fragment_employer_profile.xml` — business name, logo upload, address, contact number, verification status display, permit upload prompt, logout
- [x] Implement `EmployerProfileFragment.java` — load/save from Firestore `/employers/{uid}`
- [x] Logo upload to Firebase Storage (`/logos/{uid}/filename`)
- [x] Business permit upload to Firebase Storage (`/permits/{uid}/filename`) → set `pendingVerification = true`
- [x] Display verification badge or "Pending Verification" / "Upload Permit" status
- [x] Logout button

**Status: ✅ Done**

---

### Phase 4: Job Posting & Management (Employer)
> Employers can create, edit, and close job postings.

- [x] Create `CreateJobActivity.java` / `EditJobActivity.java` — form with title, description, salary (₱/day), category dropdown, schedule tags multi-select, location (map picker), status
- [x] Integrate Google Maps location picker (default center: Daet)
- [x] Save job to Firestore `/jobs/{jobId}` with employer info denormalized
- [x] Build `fragment_employer_home.xml` — stats cards (active jobs, total applicants, pending reviews) + RecyclerView of employer's jobs
- [x] Implement `EmployerHomeFragment.java` — query jobs by `employerId`, display with applicant counts
- [x] FAB → navigate to `CreateJobActivity`
- [x] Job card tap → view applicants; Edit button → `EditJobActivity`
- [x] Edit job: pre-fill form, save changes
- [x] Close job: set `status = "CLOSED"`, confirm dialog

**Status: ✅ Done**

---

### Phase 5: Job Browsing, Search & Detail (Student)
> Students browse, search, filter, save, and view job details.

- [x] Build `fragment_student_home.xml` — stats cards (pending apps, upcoming interviews, saved jobs count) + "Recent Jobs" RecyclerView
- [x] Implement `StudentHomeFragment.java` — query recent active jobs from Firestore, query application counts
- [x] Build `fragment_search.xml` — TabLayout (Browse / Saved) + filter bar + RecyclerView
- [x] Implement `SearchFragment.java` — Browse tab: Firestore queries with filters (category, min salary, schedule overlap, verified-only, sort)
- [x] Saved tab: load from Room `JobDao`
- [x] Request `ACCESS_FINE_LOCATION` permission; compute distance for "nearby" sort
- [x] Build `JobDetailActivity.java` — full job info, mini Google Map, employer badge, Apply button, Save toggle
- [x] Apply button: gated by `ProfileCompletionUtil`; show warning if employer unverified; confirm dialog; Firestore write
- [x] Save/unsave: insert/delete in Room + toggle `isSaved`
- [x] Map view option: `SupportMapFragment` showing job markers within 25 km of user/Daet

**Status: ✅ Done**

---

### Phase 6: Application Management
> End-to-end application lifecycle for both students and employers.

- [x] **Student applies**: create `/applications/{appId}` with status `PENDING` (from `JobDetailActivity`)
- [x] Build `fragment_applications.xml` — RecyclerView of student's applications with status filter chips
- [x] Implement `ApplicationsFragment.java` — query by `studentId`, filter by status, display with status chips
- [x] Withdraw button: confirm → delete document (only if PENDING)
- [x] **Employer side**: `ApplicantsActivity.java` — list applicants for a specific job
- [x] Employer actions: Mark as VIEWED (auto on open), ACCEPTED (date+time picker for interview), REJECTED (confirm), HIRED (confirm)
- [x] Status change → update Firestore document
- [x] `StudentProfileViewActivity.java` — read-only view of student profile
- [x] `ApplicantAdapter.java` + `item_applicant.xml`

**Status: ✅ Done**

---

### Phase 7: Chat & Messaging
> 1-to-1 real-time messaging tied to job applications.

- [x] `ConversationHelper.java` — auto-create or find conversation for (studentId, employerId, jobId)
- [x] Build `fragment_chat_list.xml` — RecyclerView of conversations
- [x] Implement `ChatListFragment.java` — real-time Firestore listener on conversations where `participants` contains current user
- [x] Create `ChatActivity.java` — real-time message list + input field + send button
- [x] Build `activity_chat.xml` — RecyclerView (messages) + TextInputLayout + send button
- [x] `MessageAdapter.java` — sent vs received bubble styles (`bg_bubble_sent.xml`, `bg_bubble_received.xml`)
- [x] `ConversationAdapter.java` + `item_conversation.xml`
- [x] Send message: add to `/conversations/{id}/messages/`, update `lastMessage` and `lastTimestamp`
- [x] Mark messages as read when conversation is opened

**Status: ✅ Done**

---

### Phase 8: Notifications
> Push and in-app notifications for key events.

- [x] FCM token management: save token to `/users/{uid}/fcmToken` on login and token refresh
- [x] Create `FCMService.java` — extend `FirebaseMessagingService`
- [x] Create `NotificationHelper.java` — build notification channels and styled notifications
- [x] Build `activity_notifications.xml` + `NotificationsActivity.java` — list of past notifications; "Mark all read"
- [x] `NotificationAdapter.java` + `item_notification.xml`
- [x] Add bell icon to toolbar in `StudentMainActivity` and `EmployerMainActivity`
- [x] Unread badge count on bell icon

**Status: ✅ Done**

---

### Phase 9: Polish & Launch Prep
> Final quality pass before release.

- [x] Configure `WEB_CLIENT_ID` for Google Sign-In (injected from `local.properties` via `BuildConfig.WEB_CLIENT_ID`)
- [x] Handle Google Sign-In edge case: first-time user → redirect to RegisterActivity with pre-filled name/email
- [x] Empty states for all lists (no jobs, no applications, no messages, no notifications)
- [x] Loading progress indicators on all data-fetching screens
- [x] Error handling: Firestore / Storage failure feedback
- [x] Input validation on all forms (job posting, profile, registration)
- [x] UI consistency pass: colors, typography, spacing, card styles
- [x] Back navigation and up button behavior
- [x] ProGuard / R8 rules for Firebase, Retrofit, Glide
- [x] App icon and splash screen branding
- [ ] Final testing on physical device

**Status: 🔵 Ready for Device Testing** (only Firebase `WEB_CLIENT_ID` & physical device QA remain)

---

## Progress Summary

| Phase | Description | Status |
|-------|-------------|--------|
| 1 | Foundation & Cleanup | ✅ Done |
| 2 | Student Profile | ✅ Done |
| 3 | Employer Profile & Verification | ✅ Done |
| 4 | Job Posting & Management | ✅ Done |
| 5 | Job Browsing, Search & Detail | ✅ Done |
| 6 | Application Management | ✅ Done |
| 7 | Chat & Messaging | ✅ Done |
| 8 | Notifications | ✅ Done |
| 9 | Polish & Launch Prep | 🔵 Ready for Device Testing |

---

*Last updated: 2026-12-10*
