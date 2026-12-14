# Stage 1 — Track A (Lifecycle & Notifications) Walkthrough

Implemented Track A strictly within Track A's file ownership boundaries while leaving all Stage 0 frozen files and other tracks' files untouched.

## Changes Implemented

1. **Notifications Dispatch (`NotificationHelper`)**
   - [NotificationHelper.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/util/NotificationHelper.java): added notification type constants (`TYPE_STATUS_CHANGE`, `TYPE_NEW_APPLICATION`, `TYPE_UPDATE_REQUEST`, `TYPE_NEW_MESSAGE`, `TYPE_NEW_JOB`, `TYPE_JOB_NOTICE`), `send(...)` overloads, and `addToBatch(...)` for atomic batch writes into `/notifications`.

2. **`ApplicationService` Lifecycle, Reapply, Closing & Nudge Helpers**
   - [ApplicationService.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/service/ApplicationService.java):
     - Every transition validates against `ApplicationStatusRules`, updates `/applications/{id}`, writes **one** `StatusHistoryEntry` to `/applications/{id}/statusHistory`, and writes corresponding `/notifications` entries via `NotificationHelper.addToBatch(...)` in the same Firestore `WriteBatch` (no duplicate `AuditLogger` write for status changes).
     - `markUnderReviewIfPending(applicationId)`: moves `PENDING` -> `UNDER_REVIEW`, sets `viewedAt`, notifies the student, and does nothing if already reviewed or not owned by the caller.
     - `evaluateReapplyEligibility(...)` & `submitNewApplication(...)`: enforces active-application duplicate blocking (treating past-expiry `OFFERED` as expired), allows reapplying after `REJECTED`, `WITHDRAWN`, `OFFER_DECLINED`, `OFFER_EXPIRED`, `OFFER_RESCINDED`, and reopened `JOB_CLOSED`, blocks reapplying after `HIRE_CANCELLED` or `ENDED`, logs `AUDIT_APPLICATION_SUBMITTED`, and notifies the employer.
     - Automatic closing helpers: `closeHiring(jobId)` (Track D), `handleJobFilled(jobId)` (Track G), `handleJobRemovedByAdmin(jobId, reason)` (Track E2), and `closeAllForEmployer(employerId, reason)` (Track E2) — rescinding open offers (`OFFER_RESCINDED`), closing open pre-offer applications (`JOB_CLOSED`), leaving `HIRED`/`ACTIVE` hires untouched while notifying hired/active students on removal/suspension. Application deadlines never trigger `JOB_CLOSED`.
     - Optional `"Ask for an update"` nudge (`canNudgeEmployerForUpdate` + `sendUpdateRequestNudge` with 3-day cooldown).

3. **Track A Action Handlers**
   - Employer: [ShortlistActionHandler.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/employer/actions/ShortlistActionHandler.java), [PutOnHoldActionHandler.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/employer/actions/PutOnHoldActionHandler.java), [RejectActionHandler.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/employer/actions/RejectActionHandler.java) (required reason picked from `REJECTION_REASONS` + optional note stored on `rejectionReason`).
   - Student: [WithdrawActionHandler.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/actions/WithdrawActionHandler.java) (replaces withdrawal-by-delete with `WITHDRAWN` + optional reason at any stage before `HIRED`), [AskForUpdateActionHandler.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/actions/AskForUpdateActionHandler.java).

4. **Timeline, Application Detail & Student Applications List**
   - [StatusTimelineView.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/common/StatusTimelineView.java): builds a visual milestone timeline from `/applications/{id}/statusHistory` (including initial `Pending` -> `Under review` path and reason callouts).
   - [ApplicationDetailActivity.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/ApplicationDetailActivity.java) & [activity_application_detail.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/activity_application_detail.xml): pull-to-refresh, full lifecycle timestamps, reason banner, reapply notice, job link, timeline, and dynamic action buttons from `StudentApplicationActionRegistry`.
   - [ApplicationsFragment.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/ApplicationsFragment.java), [ApplicationAdapter.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/adapter/ApplicationAdapter.java), and [item_application.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/item_application.xml): updated for all 18 statuses, reason snippet display, and `WithdrawActionHandler` instead of deleting documents.

5. **Notifications Inbox & Grouping**
   - [NotificationsActivity.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/common/NotificationsActivity.java), [NotificationAdapter.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/adapter/NotificationAdapter.java), [activity_notifications.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/activity_notifications.xml), [item_notification.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/item_notification.xml), and [item_notification_header.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/item_notification_header.xml): added unread count badge, category filter chips, chronological grouping (`Today`, `Yesterday`, `Earlier`), mark read on tap, pull-to-refresh, and student/employer deep links in the detail bottom sheet.

## Verification

- `.\gradlew.bat testDebugUnitTest assembleDebug "-Dorg.gradle.java.home=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"`: **BUILD SUCCESSFUL**
  - `TrackALifecycleTest`: 4/4 passed
  - `ApplicationStatusRulesTest`: 5/5 passed
  - `DocumentUploadChunkingTest`: 1/1 passed
  - `ProfileCompletionUtilTest`: 4/4 passed
