# Stage 1 — Track B (Application Content) Walkthrough

Implemented Track B strictly within Track B's file ownership boundaries while leaving all Stage 0 frozen files (`JobDetailActivity`, `StudentProfileFragment`, `ApplicantsActivity`, `ApplicantAdapter`, `ApplicantActionRegistry`, `StudentApplicationActionRegistry`) and other tracks' files untouched.

## Summary of Changes

1. **Verified-Student Gate & Age/Conflict Preflight (`ApplyPreflightHelper` & `JobDetailApplySection`)**
   - [ApplyPreflightHelper.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/ApplyPreflightHelper.java):
     - Evaluates school-ID verification status (`NOT_SUBMITTED`, `PENDING`, `REJECTED` with reason, and `VERIFIED` requiring `student.isVerified == true`).
     - Computes applicant age on `job.startDate` and enforces blocking RA 9231 / SPES rules (`MINIMUM_WORKING_AGE = 15`, `job.minimumAge`, `job.maximumAge`, `isHazardous`, >8 hrs/day, >40 hrs/week, and 10:00 PM–6:00 AM night window for under-18 applicants).
     - Evaluates schedule conflicts across `student.classSchedule` and existing student applications (`ApplicationStatusRules.getConflictTier(...)`, ignoring expired `OFFERED` apps and safely handling missing Track C data), categorizing strong blocking warnings (classes, committed jobs, open offers), interview-stage warnings, pending notices, and `maxHoursPerWeek` warnings.
     - Resolves screening question keys and detects knockout mismatches (`hasKnockoutMismatch(...)`).
   - [JobDetailApplySection.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/JobDetailApplySection.java) & [section_job_detail_apply.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/section_job_detail_apply.xml):
     - Preserves `@+id/btnApply` for `EmailVerificationGateObserver`, displays the compact no-fee safety notice, gates unverified students with direct links to `VerificationSubmissionActivity` while keeping full job browsing, checks `ApplicationService.evaluateReapplyEligibility(...)`, enforces blocking age/minor checks, refreshes on lifecycle resume, and opens `ApplyJobActivity`.

2. **Apply Form, Schedule Snapshot, Conflict Warnings & No-Fee Notice (`ApplyJobActivity`)**
   - [ApplyJobActivity.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/ApplyJobActivity.java) & [activity_apply_job.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/activity_apply_job.xml):
     - Shows job schedule summary, a prominent no-fee/no-deposit warning card with a `ReportFormActivity.start(...)` shortcut, minor/SPES eligibility notices, and student-only schedule conflict & weekly-hours warnings (stating that overlapping classes, committed jobs, or open offers will block future offer acceptance).
     - Captures cover letter, availability, optional expected rate, contact number, optional resume attachment (`DocumentUploadHelper` / `ResumeBuilderActivity` / `DocumentViewerActivity`), dynamic screening questions (Yes/No `RadioGroup` for Yes/No knockout questions or text fields), and required privacy consent (`consentAcceptedAt`).
     - Copies the job schedule snapshot (`copyScheduleSnapshotFrom(currentJob)`), submits through `ApplicationService.getInstance().submitNewApplication(...)`, logs `PRIVACY_CONSENT_ACCEPTED` via `AuditLogger.log(...)`, and triggers `ApplicationService.getInstance().changeStatus(..., STATUS_REJECTED, ..., ACTOR_SYSTEM, REJECT_REASON_QUALIFICATION, ...)` if a knockout answer fails.

3. **Resume Builder, Shared Upload & Contact Section (`StudentProfileResumeSection`, `ResumeBuilderActivity`, `ResumeImageRenderer`)**
   - [ResumeImageRenderer.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/ResumeImageRenderer.java), [ResumeBuilderActivity.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/ResumeBuilderActivity.java), & [activity_resume_builder.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/activity_resume_builder.xml): pre-fills from `/users/{uid}` and `/students/{uid}`, renders a JPEG resume page, uploads via `DocumentUploadHelper.uploadImageBytes(..., Visibility.APPLICATION_SHARED, ...)`, saves `resumeUrl` and draft fields, and logs `RESUME_GENERATED` via `AuditLogger`.
   - [StudentProfileResumeSection.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/StudentProfileResumeSection.java) & [section_student_profile_resume.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/section_student_profile_resume.xml): replaces `CloudinaryUploadUtil` with `DocumentUploadHelper.uploadFile(..., Visibility.APPLICATION_SHARED, ...)`, adds contact number editing (`CONTACT_UPDATED`), resume viewing (`DocumentViewerActivity.open(...)`), resume building, audit logging (`RESUME_UPLOADED`, `RESUME_REMOVED`), and Privacy Policy / Terms of Service links. Removing a profile resume clears only `/students/{uid}.resumeUrl` so previously submitted applications preserve their attached resume.

4. **Privacy Policy & Terms of Service (`LegalDocumentActivity`)**
   - [LegalDocumentActivity.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/common/LegalDocumentActivity.java) & [activity_legal_document.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/activity_legal_document.xml): provides `openPrivacyPolicy(context)` and `openTermsOfService(context)` covering what data is collected and why, employer visibility exclusions (school ID and student schedule conflicts are never shown to employers), permanent chat retention for safety investigations, zero-fee rules, and minor safeguards.

5. **Employer Applicant View & Profile Action Handler (`ViewProfileActionHandler` & `StudentProfileViewActivity`)**
   - [ViewProfileActionHandler.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/employer/actions/ViewProfileActionHandler.java): enables `"View Profile"` for employers on applicant cards.
   - [StudentProfileViewActivity.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/employer/StudentProfileViewActivity.java) & [activity_student_profile_view.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/activity_student_profile_view.xml): calls `ApplicationService.getInstance().markUnderReviewIfPending(...)`, shows the verified student badge (`"School ID reviewed by the admin"`), displays cover letter, availability, expected rate, contact number, screening answers, consent timestamp, resume (`DocumentViewerActivity.open(...)`), Track A's `StatusTimelineView`, and a `"Report Applicant"` button calling `ReportFormActivity.start(this, REPORT_TARGET_STUDENT, studentId, null)`. Never reads or exposes `classSchedule`, `maxHoursPerWeek`, `schoolIdRef`, or schedule conflict flags.

6. **Manifest, Resources & Unit Tests**
   - Registered `ApplyJobActivity`, `ResumeBuilderActivity`, and `LegalDocumentActivity` in [AndroidManifest.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/AndroidManifest.xml) and added Track B strings in [strings.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/values/strings.xml).
   - Added [TrackBApplicationContentTest.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/test/java/com/example/studentcareerhub/TrackBApplicationContentTest.java).

## Firestore Composite Indexes Needed
- **None.** All Track B queries are single-document gets, single-field equality queries (`applications` where `studentId == uid`), or equality-only lookups (`applications` where `jobId == jobId` and `studentId == uid` without range filters or `orderBy`), which are served by Firestore's automatic indexes.

## Verification Results
- `.\gradlew.bat testDebugUnitTest assembleDebug "-Dorg.gradle.java.home=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"`: **BUILD SUCCESSFUL**
  - `TrackBApplicationContentTest`: 4 tests, 0 failures, 0 errors, 0 skipped
  - `ApplicationStatusRulesTest`: 5 tests, 0 failures, 0 errors, 0 skipped
  - `DocumentUploadChunkingTest`: 1 test, 0 failures, 0 errors, 0 skipped
  - `ProfileCompletionUtilTest`: 4 tests, 0 failures, 0 errors, 0 skipped
  - `TrackALifecycleTest`: 4 tests, 0 failures, 0 errors, 0 skipped
  - `TrackE1AccountTest`: 6 tests, 0 failures, 0 errors, 0 skipped
  - `TrackE2AdminPortalTest`: 5 tests, 0 failures, 0 errors, 0 skipped
  - `TrackPProblemSupportTest`: 5 tests, 0 failures, 0 errors, 0 skipped

## Manual Live Test Flow (Student, Employer, Admin)
1. **Student (Unverified, Verified, 16-year-old minor, 14-year-old):**
   - Sign in as an **unverified student** -> browse and open an active job -> verify the bottom apply section shows the school-ID verification prompt linking to `VerificationSubmissionActivity` instead of submitting.
   - Open **Profile** -> save contact number, open **Build / Edit Resume from Profile** (`ResumeBuilderActivity`) or **Upload** a resume via `DocumentUploadHelper` (`Visibility.APPLICATION_SHARED`), view it in `DocumentViewerActivity`, and open **Privacy Policy** / **Terms of Service** (`LegalDocumentActivity`).
   - Sign in as a **verified student** -> open an active job whose schedule overlaps a class/committed job/open offer -> tap **Apply Now** -> verify `ApplyJobActivity` displays the no-fee/no-deposit warning, student-only schedule conflict warning, screening questions, and required consent checkbox -> submit and confirm status starts at `PENDING` with `statusHistory` and `AuditLogger` entries.
   - Sign in as a **16-year-old student** -> confirm applying to a night/hazardous job is blocked while a safe daytime job opens with a minor safeguard notice; sign in as a **14-year-old student** -> confirm applying is blocked below age 15.
2. **Employer:**
   - Sign in as a **verified employer** -> open **Applicants** -> tap **View Profile** on a `PENDING` application -> confirm status transitions to `UNDER_REVIEW`, the `Verified Student` badge (`"School ID reviewed by the admin"`), cover letter, availability, expected rate, contact number, screening answers, resume (`DocumentViewerActivity`), `StatusTimelineView` (`Pending -> Under review`), and **Report Applicant** (`ReportFormActivity`) all work, and no class schedule or conflict warning is shown.
3. **Admin:**
   - Sign in as an **admin** -> open **Audit Log** (`AdminAuditLogFragment`) to confirm `RESUME_GENERATED`, `RESUME_UPLOADED`, `CONTACT_UPDATED`, `PRIVACY_CONSENT_ACCEPTED`, `APPLICATION_SUBMITTED`, and `PENDING -> UNDER_REVIEW` entries appear, and verify any submitted applicant/job reports appear in **Reports**.
