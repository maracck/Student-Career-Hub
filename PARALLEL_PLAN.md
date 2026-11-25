# StudentCareerHub — Parallel Execution Plan

> Breaks every phase into small, independent tasks that multiple agents can work on **simultaneously**. Tasks within the same wave have **no dependencies on each other** and can be assigned to separate agents.

---

## Dependency Graph (High Level)

```mermaid
flowchart LR
    W1["Wave 1\nFoundation"] --> W2["Wave 2\nProfiles"]
    W2 --> W3["Wave 3\nJobs"]
    W3 --> W4["Wave 4\nApplications"]
    W4 --> W5["Wave 5\nChat"]
    W4 --> W6["Wave 6\nNotifications"]
    W5 --> W7["Wave 7\nPolish"]
    W6 --> W7
```

---

## Wave 1 — Foundation (Phase 1)
> **3 agents in parallel** · No prerequisites · ~30 min each

### Agent 1A: Build Config & Constants
| Task | File(s) | Details |
|------|---------|---------|
| Remove Facebook dependency | `app/build.gradle` | Delete `com.facebook.android:facebook-login` line |
| Create AppConstants | `data/AppConstants.java` | Static lists: `JOB_CATEGORIES`, `SCHEDULE_TAGS`, status enums (`ApplicationStatus`, `JobStatus`) |
| Create string resources | `res/values/strings.xml` | All UI labels, error messages, button texts for the whole app |

### Agent 1B: Firestore & Room Infrastructure
| Task | File(s) | Details |
|------|---------|---------|
| Create FirestoreHelper | `data/remote/FirestoreHelper.java` | Singleton, `CollectionReference` getters for `users`, `students`, `employers`, `jobs`, `applications`, `conversations`, `notifications` |
| Create Room AppDatabase | `data/local/AppDatabase.java` | `@Database` with `JobEntity`, singleton pattern |
| Create JobEntity | `data/local/JobEntity.java` | Room entity for saved jobs (mirrors `Job` model fields) |
| Create JobDao | `data/local/JobDao.java` | `@Insert`, `@Delete`, `@Query("SELECT * FROM saved_jobs")`, `@Query` check if saved by jobId |

### Agent 1C: Utilities & Base Adapters
| Task | File(s) | Details |
|------|---------|---------|
| Create ProfileCompletionUtil | `util/ProfileCompletionUtil.java` | Static method: `isComplete(Student)` → checks course, yearLevel, skills.size() ≥ 1 |
| Create DateUtil | `util/DateUtil.java` | Format timestamps for display ("2 hours ago", "Nov 25, 2026") |
| Create JobAdapter | `ui/adapter/JobAdapter.java` | RecyclerView adapter for job cards (title, employer, salary, category chip, verified badge, save icon) |
| Create job card layout | `res/layout/item_job_card.xml` | MaterialCardView with job info layout |
| Create ApplicationAdapter | `ui/adapter/ApplicationAdapter.java` | RecyclerView adapter for application items (job title, employer, status chip, date) |
| Create application item layout | `res/layout/item_application.xml` | Card layout for application list items |

**✅ Wave 1 Done gate**: All 3 agents finish → merge → verify build compiles.

---

## Wave 2 — Profiles (Phases 2 & 3)
> **3 agents in parallel** · Depends on Wave 1

### Agent 2A: Student Profile
| Task | File(s) | Details |
|------|---------|---------|
| Design student profile layout | `res/layout/fragment_student_profile.xml` | Name (read-only), course TextInput, year level dropdown, skills chip group (add/remove), schedule tags multi-select, resume upload button, resume status text, logout button |
| Implement StudentProfileFragment | `ui/student/StudentProfileFragment.java` | Load from Firestore `/users/{uid}` + `/students/{uid}`, save on button click, populate fields |
| Resume upload logic | (inside StudentProfileFragment) | Pick file intent → upload to Firebase Storage `/resumes/{uid}/` → save URL to Firestore |

### Agent 2B: Employer Profile
| Task | File(s) | Details |
|------|---------|---------|
| Design employer profile layout | `res/layout/fragment_employer_profile.xml` | Business name, logo (CircleImageView + change button), address, contact number, verification status card (badge or upload prompt), logout button |
| Implement EmployerProfileFragment | `ui/employer/EmployerProfileFragment.java` | Load from Firestore `/users/{uid}` + `/employers/{uid}`, save on button click |
| Logo upload logic | (inside EmployerProfileFragment) | Pick image → upload to Storage `/logos/{uid}/` → save URL, load with Glide |
| Permit upload logic | (inside EmployerProfileFragment) | Pick file/image → upload to Storage `/permits/{uid}/` → set `pendingVerification=true`, `evidenceUrl` |

### Agent 2C: Shared Auth Utilities
| Task | File(s) | Details |
|------|---------|---------|
| Create AuthHelper | `util/AuthHelper.java` | `getCurrentUid()`, `signOut(context)` → clears state → navigates to LoginActivity, `isLoggedIn()` |
| Update LoginActivity | `ui/auth/LoginActivity.java` | Remove Facebook button references from layout & code (if any) |
| Update RegisterActivity | `ui/auth/RegisterActivity.java` | Add optional permit upload card for EMPLOYER role during registration |
| Update registration layout | `res/layout/activity_register.xml` | Add conditional permit upload section (visible when EMPLOYER selected) |

**✅ Wave 2 Done gate**: All 3 agents finish → merge → verify profiles load/save correctly.

---

## Wave 3 — Jobs (Phases 4 & 5)
> **5 agents in parallel** · Depends on Wave 2

### Agent 3A: Job Posting Form (Employer)
| Task | File(s) | Details |
|------|---------|---------|
| Create job form layout | `res/layout/activity_create_job.xml` | Title, description (multiline), salary (₱ number input), category dropdown, schedule tags multi-select chips, location (map preview + pick button), submit button |
| Implement CreateJobActivity | `ui/employer/CreateJobActivity.java` | Validate form → save to Firestore `/jobs/{auto-id}` with employerId, employerName, isVerified denormalized |
| Implement EditJobActivity | `ui/employer/EditJobActivity.java` | Receive jobId via intent → load → pre-fill form → save changes |
| Create job form validation | (inside CreateJobActivity) | All required fields checked, salary > 0, at least one schedule tag |

### Agent 3B: Map Location Picker
| Task | File(s) | Details |
|------|---------|---------|
| Create map picker layout | `res/layout/activity_map_picker.xml` | Full-screen map + confirm FAB + search bar |
| Implement MapPickerActivity | `ui/common/MapPickerActivity.java` | Google Map centered on Daet (14.1122, 122.9553), tap to place marker, return lat/lng/address via `setResult()` |
| Integrate with CreateJobActivity | (modify CreateJobActivity) | "Pick Location" button → `startActivityForResult(MapPickerActivity)` → show selected address |

### Agent 3C: Employer Home Dashboard
| Task | File(s) | Details |
|------|---------|---------|
| Design employer home layout | `res/layout/fragment_employer_home.xml` | Stats cards row (active jobs, total applicants, pending reviews), RecyclerView of employer's jobs, FAB |
| Implement EmployerHomeFragment | `ui/employer/EmployerHomeFragment.java` | Query `/jobs` where `employerId == uid`, compute stats from `/applications`, FAB → CreateJobActivity |
| Create employer job adapter | `ui/adapter/EmployerJobAdapter.java` | Shows job title, status chip (ACTIVE/CLOSED), applicant count, posted date, edit/close actions |
| Employer job item layout | `res/layout/item_employer_job.xml` | Card with job info + action buttons |

### Agent 3D: Student Home Dashboard
| Task | File(s) | Details |
|------|---------|---------|
| Design student home layout | `res/layout/fragment_student_home.xml` | Greeting header, stats cards (pending apps, upcoming interviews, saved count), "Recent Jobs" section header + RecyclerView |
| Implement StudentHomeFragment | `ui/student/StudentHomeFragment.java` | Query recent active jobs (limit 10, orderBy createdAt desc), query application stats, display greeting with user name |

### Agent 3E: Search, Filters & Job Detail
| Task | File(s) | Details |
|------|---------|---------|
| Design search layout | `res/layout/fragment_search.xml` | TabLayout (Browse / Saved) + ViewPager2, filter chips bar (category, salary, schedule, verified, sort), RecyclerView |
| Implement SearchFragment | `ui/student/SearchFragment.java` | Browse tab: Firestore compound queries with filters; Saved tab: Room JobDao query |
| Create filter bottom sheet | `res/layout/bottom_sheet_filters.xml` + `ui/student/FilterBottomSheet.java` | Category multi-select, min salary slider, schedule tag selector, verified-only toggle, sort radio group |
| Design job detail layout | `res/layout/activity_job_detail.xml` | Full job info, employer section (name + badge), salary, schedule chips, description, mini-map, Apply button, Save toggle |
| Implement JobDetailActivity | `ui/student/JobDetailActivity.java` | Load job by ID, check profile completion for Apply, check if already applied, save/unsave via Room |
| Request location permission | `ui/student/SearchFragment.java` | Runtime permission request, compute distances, sort by nearest |

**✅ Wave 3 Done gate**: All 5 agents finish → merge → verify employer can post jobs, student can browse/search/view details.

---

## Wave 4 — Applications (Phase 6)
> **2 agents in parallel** · Depends on Wave 3

### Agent 4A: Student Application Flow
| Task | File(s) | Details |
|------|---------|---------|
| Apply to job | (modify JobDetailActivity) | Apply button → confirm dialog → create `/applications/{auto-id}` with status PENDING |
| Unverified employer warning | (modify JobDetailActivity) | Show warning dialog before apply if `job.isVerified == false` |
| Profile gate | (modify JobDetailActivity) | Check `ProfileCompletionUtil.isComplete()` → show "Complete your profile" snackbar + navigate |
| Design applications layout | `res/layout/fragment_applications.xml` | RecyclerView with status filter chips (All, Pending, Interview, Hired) |
| Implement ApplicationsFragment | `ui/student/ApplicationsFragment.java` | Query `/applications` where `studentId == uid`, filter by status, display with status chips |
| Withdraw application | (inside ApplicationsFragment) | Long-press or swipe → confirm → delete document (only if PENDING) |

### Agent 4B: Employer Applicant Management
| Task | File(s) | Details |
|------|---------|---------|
| Design applicants layout | `res/layout/activity_applicants.xml` | Job title header, stats (pending/viewed/accepted/hired counts), RecyclerView of applicants |
| Implement ApplicantsActivity | `ui/employer/ApplicantsActivity.java` | Receive jobId → query `/applications` where `jobId` matches → list with actions |
| Create applicant adapter | `ui/adapter/ApplicantAdapter.java` | Student name, applied date, status chip, action buttons (View Profile, Accept, Reject, Hire) |
| Applicant item layout | `res/layout/item_applicant.xml` | Card with student info + action buttons |
| Status update actions | (inside ApplicantsActivity) | VIEWED (auto on open), ACCEPTED (date picker for interview), REJECTED (confirm), HIRED (confirm) |
| Student profile viewer | `ui/employer/StudentProfileViewActivity.java` | Read-only view of student's profile + resume download link |
| Connect from employer job list | (modify EmployerJobAdapter) | Tap job card → open ApplicantsActivity with jobId |

**✅ Wave 4 Done gate**: Both agents finish → merge → verify full apply → review → hire cycle works.

---

## Wave 5 — Chat (Phase 7)
> **2 agents in parallel** · Depends on Wave 4

### Agent 5A: Conversation Management & Chat List
| Task | File(s) | Details |
|------|---------|---------|
| Auto-create conversation | `util/ConversationHelper.java` | On status → VIEWED or ACCEPTED: check if conversation exists for (studentId, employerId, jobId), create if not |
| Design chat list layout | `res/layout/fragment_chat_list.xml` | RecyclerView of conversations |
| Create conversation adapter | `ui/adapter/ConversationAdapter.java` | Other party name, job title subtitle, last message preview, timestamp, unread indicator |
| Conversation item layout | `res/layout/item_conversation.xml` | Avatar, name, preview, time |
| Implement ChatListFragment | `ui/chat/ChatListFragment.java` | Real-time listener on `/conversations` where `participants` array-contains uid, order by lastTimestamp desc |

### Agent 5B: Chat Screen & Messaging
| Task | File(s) | Details |
|------|---------|---------|
| Design chat layout | `res/layout/activity_chat.xml` | Toolbar (other party name + job title), RecyclerView (messages), TextInputLayout + send button |
| Implement ChatActivity | `ui/chat/ChatActivity.java` | Receive conversationId → real-time listener on `/conversations/{id}/messages` ordered by timestamp |
| Create message adapter | `ui/adapter/MessageAdapter.java` | Sent (right, primary color) vs received (left, gray) bubble styles, timestamp |
| Message bubble layouts | `res/layout/item_message_sent.xml` + `res/layout/item_message_received.xml` | Chat bubble cards |
| Send message | (inside ChatActivity) | Add to subcollection, update conversation `lastMessage` + `lastTimestamp` |
| Mark as read | (inside ChatActivity) | On open: batch update all unread messages where `senderId != uid` → `read = true` |

**✅ Wave 5 Done gate**: Both agents finish → merge → verify conversations auto-create and real-time chat works.

---

## Wave 6 — Notifications (Phase 8)
> **2 agents in parallel** · Depends on Wave 4 (can run alongside Wave 5)

### Agent 6A: FCM & Push Infrastructure
| Task | File(s) | Details |
|------|---------|---------|
| Create FCM service | `service/FCMService.java` | Extend `FirebaseMessagingService`, handle `onNewToken` → save to `/users/{uid}/fcmToken` |
| Create NotificationHelper | `util/NotificationHelper.java` | Build notification channels (applications, messages, jobs), create styled notifications |
| Token management | (inside LoginActivity + SplashActivity) | Save/update FCM token on login |
| Write Firestore trigger docs | `docs/cloud-functions.md` | Document Cloud Functions needed: onApplicationStatusChange, onNewMessage, onNewJobMatchingSchedule |

### Agent 6B: In-App Notification UI
| Task | File(s) | Details |
|------|---------|---------|
| Design notifications layout | `res/layout/activity_notifications.xml` | RecyclerView of notifications, "Mark all read" action |
| Implement NotificationsActivity | `ui/common/NotificationsActivity.java` | Query `/notifications` where `userId == uid`, order by createdAt desc |
| Create notification adapter | `ui/adapter/NotificationAdapter.java` | Icon by type, title, body, timestamp, read/unread styling |
| Notification item layout | `res/layout/item_notification.xml` | Icon + text + time |
| Add bell icon to toolbars | Modify `StudentMainActivity` + `EmployerMainActivity` | Menu icon with badge (count of unread from Firestore) |
| Bell menu layout | `res/menu/toolbar_menu.xml` | Bell icon menu item |

**✅ Wave 6 Done gate**: Both agents finish → merge → verify notifications appear in-app and push notifications received.

---

## Wave 7 — Polish (Phase 9)
> **3 agents in parallel** · Depends on Waves 5 & 6

### Agent 7A: Auth & Edge Cases
| Task | File(s) | Details |
|------|---------|---------|
| Configure Google Sign-In | `LoginActivity.java` | Set `WEB_CLIENT_ID` from Firebase Console |
| Google first-time user flow | `RegisterActivity.java` | Detect Google auth (user already created) → pre-fill name/email → only collect role + role-specific fields → save to Firestore (no `createUserWithEmailAndPassword`) |
| Network error handling | All activities/fragments | Try-catch Firestore calls, show retry snackbars |
| Input validation pass | All forms | Consistent validation with TextInputLayout errors |

### Agent 7B: Empty States & Loading
| Task | File(s) | Details |
|------|---------|---------|
| Create empty state layouts | `res/layout/include_empty_state.xml` | Reusable: icon + title + subtitle + optional action button |
| Add empty states | All list screens | No jobs, no applications, no messages, no notifications — each with contextual message |
| Add loading indicators | All data-fetching screens | ProgressBar / ShimmerLayout while Firestore queries run |
| Add pull-to-refresh | Home + Search + Applications + Chat list | SwipeRefreshLayout wrapping RecyclerViews |

### Agent 7C: UI & Branding
| Task | File(s) | Details |
|------|---------|---------|
| Color palette finalization | `res/values/colors.xml` | Ensure consistent primary, accent, surface, error colors |
| Typography consistency | `res/values/themes.xml` | Consistent text appearances across all screens |
| App icon & splash | `res/mipmap-*`, `activity_splash.xml` | Final branding assets |
| ProGuard rules | `proguard-rules.pro` | Rules for Firebase, Retrofit, Glide |
| Back navigation audit | All activities | Proper up-button behavior, finish() calls, back stack management |

**✅ Wave 7 Done gate**: All 3 agents finish → final build → full end-to-end test.

---

## Execution Summary

| Wave | Agents | Tasks | Can Start After |
|------|--------|-------|-----------------|
| **1** | 3 | 13 | Immediately |
| **2** | 3 | 11 | Wave 1 |
| **3** | 5 | 19 | Wave 2 |
| **4** | 2 | 13 | Wave 3 |
| **5** | 2 | 11 | Wave 4 |
| **6** | 2 | 10 | Wave 4 (parallel with Wave 5) |
| **7** | 3 | 13 | Waves 5 & 6 |
| **Total** | — | **90 tasks** | — |

> [!TIP]
> **Maximum parallelism per wave**: Wave 3 uses 5 agents — this is the widest point. If you want to limit to 3 agents max, merge Agent 3A + 3B (job posting + map picker) and Agent 3D + 3E (student home + search), keeping Agent 3C separate.

> [!IMPORTANT]
> **Wave 5 and Wave 6 can run simultaneously** since chat and notifications are independent of each other — both only require Wave 4 (applications) to be complete. This saves a full wave of time.

---

## File Creation Map

Quick reference of every new file by agent:

```
Wave 1 (13 files):
  1A: AppConstants.java, strings.xml updates
  1B: FirestoreHelper.java, AppDatabase.java, JobEntity.java, JobDao.java
  1C: ProfileCompletionUtil.java, DateUtil.java, JobAdapter.java, item_job_card.xml,
      ApplicationAdapter.java, item_application.xml

Wave 2 (8 files + modifications):
  2A: fragment_student_profile.xml, StudentProfileFragment.java (rewrite)
  2B: fragment_employer_profile.xml, EmployerProfileFragment.java (rewrite)
  2C: AuthHelper.java, LoginActivity.java (modify), RegisterActivity.java (modify),
      activity_register.xml (modify)

Wave 3 (18 files):
  3A: activity_create_job.xml, CreateJobActivity.java, EditJobActivity.java
  3B: activity_map_picker.xml, MapPickerActivity.java
  3C: fragment_employer_home.xml, EmployerHomeFragment.java (rewrite),
      EmployerJobAdapter.java, item_employer_job.xml
  3D: fragment_student_home.xml, StudentHomeFragment.java (rewrite)
  3E: fragment_search.xml (rewrite), SearchFragment.java (rewrite),
      bottom_sheet_filters.xml, FilterBottomSheet.java,
      activity_job_detail.xml, JobDetailActivity.java

Wave 4 (7 files + modifications):
  4A: fragment_applications.xml, ApplicationsFragment.java (rewrite)
  4B: activity_applicants.xml, ApplicantsActivity.java, ApplicantAdapter.java,
      item_applicant.xml, StudentProfileViewActivity.java

Wave 5 (8 files):
  5A: ConversationHelper.java, fragment_chat_list.xml, ConversationAdapter.java,
      item_conversation.xml, ChatListFragment.java (rewrite)
  5B: activity_chat.xml, ChatActivity.java, MessageAdapter.java,
      item_message_sent.xml, item_message_received.xml

Wave 6 (7 files):
  6A: FCMService.java, NotificationHelper.java, cloud-functions.md
  6B: activity_notifications.xml, NotificationsActivity.java,
      NotificationAdapter.java, item_notification.xml, toolbar_menu.xml

Wave 7 (3 files + modifications):
  7A: LoginActivity.java (modify), RegisterActivity.java (modify)
  7B: include_empty_state.xml
  7C: colors.xml, themes.xml, proguard-rules.pro (updates)
```

---

*Last updated: 2026-11-25*
