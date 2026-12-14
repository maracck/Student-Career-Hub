# Student Career Hub: Multi-Agent Plan (v4, revised to match the platform document)

This version replaces v3. It applies the confirmed decisions, adds email verification, authenticator-app 2FA, a cross-application schedule conflict checker and a problem-reporting channel, and marks the platform document's features that need workarounds on the free Spark plan.

This revision closes the gaps found when v4 was compared with the platform document: an explicit `UNDER_REVIEW` status, general in-app messaging with retained records, a suspension appeal path, private verification documents, an audit log of user actions as well as admin actions, minor (under 18) safeguards, report entry points, employer profile display, admin content moderation, a "my data" screen, and a fuller reputation flow. The list of changes is at the end.

A second revision applies three confirmed decisions: a full block on any schedule conflict when accepting an offer (including class hours), a minimum working age of 15 (the SPES range is 15 to 30), and an optional maximum age of 30 on SPES jobs. The app is now treated as a school project rather than a prototype.

A third revision applies a review of the plan: four explicit conflict tiers, a conflict demo that matches the rules, enforceable message privacy, verification documents stored one per file, reuse of the existing chat instead of a second one, a locked birth date, minor-hours violations caught at job posting and at apply time, one record per status change, Track E split into E1 and E2, and clearer legal notes. All lists of changes are at the end.

A fourth revision adds four real-world checks: hazardous work for minors, a regional minimum wage warning, the SPES employment duration, and a free rule that requires a verified email for key writes. The list of changes is at the end.

A fifth revision applies five decisions: old jobs are not migrated, live jobs can only be changed through an admin-approved edit request, only verified students can apply (unverified students can only browse), exits follow the real hiring and employment process (including `ACTIVE`, `ENDED`, `OFFER_RESCINDED` and `HIRE_CANCELLED`), and offers always close: expiry is required, expired offers never block, the employer can rescind, and "Close hiring" closes every open offer and application. The list of changes is at the end.

A sixth revision removes every ownership collision so the tracks can run in parallel: shared screens are split in Stage 0 into action handlers, section classes and included layouts, cross-track entry points are created as stubs with fixed signatures, and Track G is promoted to core next to Track F. The list of changes is at the end.

Supporting documents: `student_working_student_job_platform.md` (product-level processes and safety features) and this plan (how the work is split across agents). Earlier versions v1 to v3 are kept only as history. Anything in them about Cloud Functions, Blaze, rules lockdown or private storage is void.

## Scope decisions

| Topic | Decision |
|---|---|
| Purpose | School project with a fully working process flow for Student, Employer and Admin |
| Platform | Firebase Spark plan, no Cloud Functions. All logic runs in the app |
| Security | Hardening is out of scope, except the small free rules listed in Stage 0 and four items treated as core safety features that are never cut: private verification documents, audit logging, suspension with a reason and appeal, and the report form |
| Notifications | In-app only. Pushes to another phone need a server |
| Uploads | Documents only need to work. One shared upload helper, tested first. Verification documents are stored privately, one Firestore document per file (see Stage 0) |
| Role protection | Free rule: non-admins cannot change `role` or verification fields |
| Birth date | Required at student registration. Locked for non-admins once the student is verified |
| 2FA | Authenticator-app codes (TOTP) for admin and employer, optional for students |
| Email verification | Included (platform document, Phase 1) |
| Conflicting offers | Accepting an offer is blocked by anything the student has already agreed to or been offered: class hours, a committed job, or another open offer. Applications still in progress (interview stage, pending) only show a notice (see the conflict checker) |
| Conflict flag for employers | Not shown. The checker is student-only |
| Problem reports | Open to both students and employers |
| Misconduct reports | Open to both students and employers, from the job, employer profile, applicant profile and chat. Different from problem reports (see Track E2 and Track P) |
| Messaging | Reuse the existing chat (`Conversation`, `Message`, `ConversationHelper`, `ChatActivity`, `ChatListFragment`). Messages are kept for safety investigations. A rule limits them to the conversation's participants and admins and blocks edits and deletes. "Admin reads a conversation only through a report" is **app policy**, because a rule cannot tell why an admin opened it |
| Status history | `statusHistory` is the single record of each status change. `AuditLogger` records everything else |
| Audit log | Key actions by users and admins are logged through one `AuditLogger` |
| Suspension | Needs a reason, and the suspended user (student or employer) can appeal |
| Working age and minors | Minimum working age is 15 (the SPES range is 15 to 30). Applicants aged 15 to 17 get hours and night-window safeguards, caught when the job is posted and again when they apply. Jobs marked hazardous are closed to applicants under 18. Limits are kept in constants and confirmed with DOLE |
| Minimum wage | Employer sees a warning, and the admin checklist flags it, when paid jobs are below the regional minimum wage. Values in constants, confirmed with DOLE / regional wage boards |
| SPES duration | SPES jobs must run within the allowed number of working days (starting values 20 to 78, confirmed with PESO) |
| Student verification | Only students whose school ID the admin has approved can apply. Unverified students can browse jobs, view employer profiles, save jobs and see match indicators, but cannot apply |
| Live job edits | Once a job is Active or Paused, changes are submitted as an edit request and only go live after admin approval. Pause, resume and close hiring are actions, not edits |
| Existing jobs | Not migrated. Old test jobs are deleted or never shown, and sample jobs are re-seeded with the new fields |
| Exits | Follow the real hiring and employment process (see Exit and closing transitions). Offers always end: they expire, are declined, rescinded or closed with the job |
| Privacy | Privacy Policy, Terms, consent, a "My data" screen, and a private rule for verification documents |

## Context to paste at the top of every agent task

> You are working on Student Career Hub, an Android/Java app (Firebase Firestore, ViewBinding, XML layouts). It is a school project on the free Spark plan, so the process flow must work fully but security hardening is not needed. No Cloud Functions. Never write the `status` field directly: always go through `ApplicationService`, which uses `ApplicationStatusRules` and writes the only record of each status change. Upload every file through the shared upload helper. Record every other key user or admin action through `AuditLogger`. Reuse the existing chat classes (`Conversation`, `Message`, `ConversationHelper`, `ChatActivity`, `ChatListFragment`) instead of creating a second chat. Do not edit files owned by another track. Use descriptive, self-documenting variable names named after what the thing is (for example `application`, `student`, `job`), not generic names. Any new Firestore query that needs a composite index must be listed in your final notes. Finish with: the app builds, and your flow works with a student, employer and admin test account.

---

## Target process

**Employer:** register, verify email, set up 2FA, complete employer profile, submit business verification, admin verifies, create job (all required fields), admin approves job, job goes live.

**Student:** register (with birth date), verify email, submit school ID (admin review; until approved the student can browse but not apply), complete profile and class schedule, see matching jobs, apply (with conflict warnings), track status, interview, receive offer, accept (blocked if it conflicts) or decline.

**Admin:** sign in with 2FA, review verifications, approve jobs, remove misleading jobs, investigate reports, handle problem threads and suspension appeals, suspend or restore accounts with a reason, view dashboard and activity log.

### Application statuses

| Constant | Student label | Notes |
|---|---|---|
| `PENDING` | Pending | Submitted |
| `UNDER_REVIEW` | Under review | Set automatically the first time the employer opens the applicant profile. `viewedAt` is stored too |
| `SHORTLISTED` | Shortlisted | Under consideration |
| `ON_HOLD` | On hold | Talent pool. Can return to `SHORTLISTED` or go to `REJECTED` |
| `INTERVIEW_SCHEDULED` | Interview | Replaces old `ACCEPTED` |
| `INTERVIEW_DONE` | Interview done | Employer marked it completed |
| `OFFERED` | Offer received | Waiting for the student |
| `OFFER_ACCEPTED` | Offer accepted | Employer can confirm the hire |
| `HIRED` | Hired | Counts toward job slots. Not yet started |
| `ACTIVE` | Working | Student has started work (employer confirms, or set on the start date) |
| `ENDED` | Ended | Employment finished, with an end reason |

Exits (final, cannot be reopened): `REJECTED`, `WITHDRAWN`, `OFFER_DECLINED`, `OFFER_EXPIRED`, `OFFER_RESCINDED`, `HIRE_CANCELLED`, `JOB_CLOSED`. `ENDED` is also final.

How the platform document's statuses map to the app:

| Platform document | App status |
|---|---|
| Pending | `PENDING` |
| Under Review | `UNDER_REVIEW` |
| Shortlisted | `SHORTLISTED` |
| Interview Scheduled | `INTERVIEW_SCHEDULED` |
| Accepted | `OFFER_ACCEPTED`, then `HIRED` once the employer confirms |
| Rejected | `REJECTED` |
| Withdrawn | `WITHDRAWN` |

The extra statuses (`ON_HOLD`, `INTERVIEW_DONE`, `OFFERED`, `HIRED`, `ACTIVE`, `ENDED`, `OFFER_RESCINDED`, `HIRE_CANCELLED` and the other exits) split the document's single "Accepted" step into the offer and hire process. `ACTIVE` and `ENDED` cover the time after the start date, so a hire can end the way real employment does.

### Schedule conflict tiers

The conflict checker groups statuses into four tiers:

- **Committed:** `OFFER_ACCEPTED`, `HIRED`, `ACTIVE`
- **Open offer:** `OFFERED` and not past its `expiresAt`. An offer past its expiry is treated as expired everywhere, even before its status is written
- **Interview stage:** `INTERVIEW_SCHEDULED`, `INTERVIEW_DONE`
- **Pending:** `PENDING`, `UNDER_REVIEW`, `SHORTLISTED`, `ON_HOLD`

### Exit and closing transitions

These follow how hiring and employment end in practice. Every row goes through `ApplicationService`, writes one `statusHistory` entry and sends a notification to the other side. `SYSTEM` means the change is made automatically by whichever user's app notices the condition first, recorded with that user's id and the actor `SYSTEM`.

| From | To | Who | Condition | Side effects |
|---|---|---|---|---|
| `PENDING` to `OFFER_ACCEPTED` (any stage before `HIRED`) | `WITHDRAWN` | Student | Optional reason | None on slots |
| `PENDING` to `INTERVIEW_DONE` | `REJECTED` | Employer | Reason picked from a list, optional note | Reason stored on the application |
| `PENDING` | `REJECTED` | SYSTEM | A knockout screening answer at submission | Reason: did not meet a required qualification |
| `INTERVIEW_SCHEDULED` | `SHORTLISTED` | Employer | Employer cancels the interview | Employer can schedule again |
| `INTERVIEW_SCHEDULED` | `WITHDRAWN` | Student | Student declines the interview | |
| `INTERVIEW_SCHEDULED` | `REJECTED` | Employer | Student did not attend | Reason: did not attend the interview |
| `OFFERED` | `OFFER_DECLINED` | Student | Optional reason | Offer no longer counts toward slots |
| `OFFERED` | `OFFER_EXPIRED` | SYSTEM | `expiresAt` has passed | Ignored by the conflict checker and slot counts from the moment it passes |
| `OFFERED`, `OFFER_ACCEPTED` | `OFFER_RESCINDED` | Employer | Reason required | |
| `OFFERED` | `OFFER_RESCINDED` | SYSTEM | Employer closes hiring, job filled, admin removes the job, or employer suspended | Reason filled in automatically |
| `OFFER_ACCEPTED` | `HIRED` | Employer | Employer confirms the hire | `slotsFilled` +1 (transaction). Job becomes Filled when full |
| `HIRED` (before the start date) | `WITHDRAWN` | Student | Reason required (backed out before starting) | `slotsFilled` −1. A Filled job returns to Active if its deadline has not passed |
| `HIRED` | `HIRE_CANCELLED` | Employer | Reason required: failed pre-employment requirements, did not report on the first day, position cancelled, other | `slotsFilled` −1, same reopen rule |
| `HIRED` | `ACTIVE` | Employer, or SYSTEM on the start date | Student has started work | |
| `ACTIVE` | `ENDED` | SYSTEM or Employer | Contract completed (job `endDate` reached) | Slot not reopened |
| `ACTIVE` | `ENDED` | Student | Resigned, with an effective date (the Labor Code's one-month notice applies to employees; confirm with DOLE) | Employer may choose "Reopen this slot" |
| `ACTIVE` | `ENDED` | Employer | Terminated (reason required) or abandoned work | Employer may choose "Reopen this slot" |
| `PENDING` to `INTERVIEW_DONE` | `JOB_CLOSED` | SYSTEM | Employer closes hiring, job filled, admin removes the job, or employer suspended | |

Rules that go with the table:
- **Application deadline:** past the deadline, the job stops accepting applications and leaves search, but applications already in progress continue. The deadline never causes `JOB_CLOSED`.
- **Offer expiry is required.** Default `OFFER_DEFAULT_EXPIRY_DAYS = 3`, employer may set 1 to `OFFER_MAX_EXPIRY_DAYS = 14`.
- **Offers are limited by slots:** an employer cannot send an offer when open offers (not past expiry) plus `OFFER_ACCEPTED`, `HIRED` and `ACTIVE` applications for the job already equal `slotsNeeded`. This means accepted offers never exceed the slots.
- **Close hiring:** an employer action on the job that sets it to Closed, rescinds every open offer and moves every open application to `JOB_CLOSED`. This is the way to close all offers at once.
- **"Reopen this slot":** decrements `slotsFilled` through the transaction helper and returns a Filled job to Active. No admin review is needed, because the terms did not change.
- **Hires are not cut by closures:** admin removal of a job or suspension of an employer does not change `HIRED` or `ACTIVE` applications. The student is notified and can report a problem.
- **Reapplying** is allowed after `REJECTED`, `WITHDRAWN`, `OFFER_DECLINED`, `OFFER_EXPIRED`, `OFFER_RESCINDED` and `JOB_CLOSED` (if the job reopens). It is not allowed after `HIRE_CANCELLED` or `ENDED`.

---

## Ownership

| File or area | Owner | Others |
|---|---|---|
| `AppConstants`, models, `ApplicationStatusRules` | Stage 0, then the reviewer | Read only. Change requests go to the reviewer |
| `firestore.rules` | Stage 0, then the reviewer | Change requests go to the reviewer |
| `ApplicationService` (status changes, history, notifications, close methods) | Track A. Stage 0 writes the skeleton with every public method signature | Others call it |
| `NotificationHelper`, `NotificationsActivity` | Track A | Others call `send(...)` |
| Shared upload helper, `AuditLogger`, slot transaction helper | Stage 0 | Others call them |
| `StatusTimelineView` (reusable status timeline) | Track A | Track B places it in `StudentProfileViewActivity` |
| `ApplicationsFragment`, `ApplicationAdapter` | Track A | |
| Student `ApplicationDetailActivity` | Stage 0 shell, then Track A (layout and timeline) | Buttons come from the student action registry |
| `ApplicantsActivity`, `ApplicantAdapter`, `ApplicantActionRegistry`, `StudentApplicationActionRegistry` | Stage 0, then frozen (reviewer only) | Tracks fill in their own handler files (see Action handlers) |
| `ScheduleConflictChecker`, `MatchingUtil`, minor safeguard checks | Track C | A, B, D, F and G call them |
| `SearchFragment`, `StudentHomeFragment`, `FilterBottomSheet`, `JobAdapter` | Track C | Others do not edit |
| `JobDetailActivity` host and `activity_job_detail.xml` | Stage 0, then frozen | Sections below |
| `JobDetailApplySection` and its included layout | Track B | |
| `JobDetailDisplaySection` and its included layout (badge, no-fee notice, report-job button, employer link) | Track D | |
| `StudentProfileFragment` host and its layout | Stage 0, then frozen | Sections below |
| `StudentProfileScheduleSection` and its included layout | Track C | |
| `StudentProfileResumeSection` (resume and contact) and its included layout | Track B | |
| `StudentProfileViewActivity` | Track B | Contains Track A's `StatusTimelineView`. The `UNDER_REVIEW` call is placed by Stage 0 |
| `EmployerProfileFragment`, `EmployerPublicProfileActivity` | Track D | Stage 0 removes the old in-fragment business document upload and adds a Verification row |
| `CreateJobActivity`, `EditJobActivity`, `EmployerHomeFragment`, `EmployerJobAdapter` | Track D | |
| Registration, login, 2FA, `VerificationSubmissionActivity` (both roles), suspended and appeal screens, "My data" screen | Track E1 | |
| `ui/admin/` screens except the problem inbox, `ReportFormActivity` | Track E2 | Others open the report form through its Stage 0 `start(...)` signature |
| `AdminMainActivity` navigation | Stage 0 adds every entry (including the problem inbox), then Track E2 | |
| Problem screens, `ProblemThreadActivity`, Help screen, admin problem inbox | Track P | |
| Existing chat files (`ChatActivity`, `ChatListFragment`, `ConversationHelper`, `Conversation`, `Message`) | Track F | Others link to them |
| Interview screens and dialogs | Track F | |
| `OfferDetailActivity`, offer dialogs, offer confirmation record | Track G | |

### Action handlers

Each handler is one file implementing `label()`, `isAvailable(application, role)` (which asks `ApplicationStatusRules`) and `perform(context, application)`. Stage 0 creates every handler below as a stub whose `isAvailable` returns false, so the app builds and each button appears only once its track implements it. Employer handlers live under `ui/employer/actions/`, student handlers under `ui/student/actions/`.

| Handler | Side | Owner |
|---|---|---|
| View profile | Employer | Track B |
| Report a problem | Both | Track P |
| Shortlist, Put on hold, Reject | Employer | Track A |
| Withdraw, Ask for an update (optional) | Student | Track A |
| Message | Both | Track F |
| Schedule interview, Cancel interview, Mark interview done, Mark no-show | Employer | Track F |
| Pick interview slot, Request reschedule, Decline interview | Student | Track F |
| Send offer, Rescind offer, Confirm hire, Mark started, Cancel hire, End employment, Reopen slot | Employer | Track G |
| View offer (accept, decline, request changes), View offer record, Back out before start, Resign | Student | Track G |

Optional tracks (H, I, J) add new handlers or components in their own files, and the reviewer registers them.

---

## Stage 0: Foundation (one agent, blocks everything)

1. **Shared upload helper (do this first).** One helper used for school IDs, business documents, resumes and any later documents. Images are compressed and stored as small separate documents, and PDFs go to the free host with the link saved. Enforce size limits so no Firestore document passes its 1 MiB limit. Add a `visibility` option: `PRIVATE_VERIFICATION` (school IDs and business documents) or `APPLICATION_SHARED` (resumes and application files). Private verification files are stored **one Firestore document per file** (and per chunk if a compressed image still needs splitting) under `/verificationDocs/{ownerUid}/files/{fileId}`, so a person with several business documents never hits the size limit. Test it with one image and one PDF before any other track starts. Include a basic viewer so admins and employers can open uploaded files they are allowed to see.
2. **Constants:** statuses above, job types (part-time, OJT/internship, SPES, project-based), pay types (hourly, daily, monthly), job states (Draft, Pending review, Active, Paused, Filled, Closed, Removed by admin), report categories (fake job advertisement, suspicious employer, unpaid compensation, harassment, misleading job description, fake or abusive applicant, other), problem categories, report outcomes, account states (active, suspended), conflict tiers, `OFFER_DEFAULT_EXPIRY_DAYS = 3`, `OFFER_MAX_EXPIRY_DAYS = 14`, rejection reasons, hire-cancel reasons, end reasons (contract completed, resigned, terminated, abandoned work), student verification states (not submitted, pending, approved, rejected), and age and minor limits: `MINIMUM_WORKING_AGE = 15`, `SPES_MAXIMUM_AGE = 30`, a maximum of 8 hours per day and 40 hours per week for workers under 18, a no-work night window from 10 PM to 6 AM for workers under 18, `isHazardous` handling (hazardous jobs are 18+), a regional minimum wage table (daily rate per region, placeholder values to confirm with the DOLE National Wages and Productivity Commission and regional wage boards), and SPES duration limits `SPES_MIN_WORKING_DAYS = 20` and `SPES_MAX_WORKING_DAYS = 78` (confirm with PESO). These match RA 9231 as summarized in public sources and the SPES age range, but must still be confirmed with DOLE or PESO. Two notes: SPES eligibility has other conditions (for example family income and enrollment status), so the age range is only a partial check; and limits for adult working students are not included, so add them only after the numbers are confirmed with DOLE or PESO.
3. **`ApplicationStatusRules`:** full transition table covering every stage. For each from-status and to-status: which role may do it and what must be true. Later agents never edit the table. It includes every row of the exit and closing transitions table, with a `SYSTEM` actor for automatic changes.
4. **Models:**
   - `Application`: `viewedAt`, `rejectionReason`, `withdrawReason`, `closeReason` (for `OFFER_RESCINDED`, `HIRE_CANCELLED`, `JOB_CLOSED`), `endReason`, `hiredAt`, `startedAt`, `endedAt`, `resignationEffectiveDate`, `coverLetter`, `availability`, `expectedRate`, `contactNumber`, `resumeUrl`, `consentAcceptedAt`, nested `offer` (with a required `expiresAt`), plus a **schedule snapshot** copied from the job at apply time (`workDays`, `startTime`, `endTime`, `startDate`, `endDate`, `hoursPerWeek`).
   - `Job`: `jobType`, `payType`, `payAmount`, `qualifications`, `responsibilities`, `applicationDeadline`, `startDate`, `endDate`, `workDays`, `startTime`, `endTime`, `hoursPerWeek`, `minimumAge`, `maximumAge` (optional, used for SPES jobs), `isHazardous`, `region` (used for the minimum wage check), `slotsNeeded`, `slotsFilled`, `jobState`, `screeningQuestions`, `removedReason`, `pendingEdit` (the proposed field values), `pendingEditSubmittedAt`, `editRejectedReason`.
   - `Student`: `birthDate` (required), `mobileNumber`, `classSchedule`, `availability`, `maxHoursPerWeek`, `schoolIdRef`, `isVerified`, `verificationStatus`.
   - `Employer`: `companyName`, `address` (Barangay, Town/City, Province), `contactNumber`, `description`, `verificationStatus`, `verificationNote`.
   - `User`: `role`, `accountState`, `suspendedReason`, `suspendedReportId`, `mfaEnabled`, `deletionRequested`.
   - `Report`: `reporterId`, `reporterRole`, `targetType` (job, employer, student, conversation), `targetId`, `category`, `details`, `status` (Open, In review, Resolved), `outcome`, `actionTaken`, `resolvedBy`, `resolvedAt`.
   - `Problem`: `reporterId`, `reporterRole`, `applicationId` (optional), `jobId` (optional), `category`, `status` (Open, In review, Resolved), plus a `messages` subcollection.
   - Existing chat models: do not create a new `Message` model. After reading the existing `Conversation` and `Message` classes, add only what is missing: `warningFlagged` on `Message`, and an optional `applicationId` on `Conversation` so interview details can be posted and a conversation can be reported.
5. **New collections and paths:** `/applications/{id}/statusHistory`, `/applications/{id}/interviews`, `/reports`, `/problems`, `/problems/{id}/messages`, `/auditLogs`, `/verificationDocs/{ownerUid}/files/{fileId}`, `/users/{uid}/private/mfa`. Chat keeps using the existing conversation collections.
6. **`ApplicationService` skeleton:** one entry point for status changes. It validates through the transition table, updates the application and writes **one** `statusHistory` entry (actor, role, from, to, reason, time) in one Firestore batch. This is the only record of a status change, so no second audit write is made. Track A fills in notifications.
7. **`AuditLogger`:** one helper, `log(actorId, actorRole, action, targetType, targetId, details)`. Where an admin action already writes a batch, the log entry goes in the same batch. Actions to log (status changes are not on this list, because `statusHistory` holds them): sign-up, email verified, 2FA enrolled, verification submitted, approved or rejected, job submitted, approved, removed or closed, job edit submitted, approved or rejected, hiring closed, slot reopened, application submitted, offer sent, accepted or declined, report filed or resolved, suspension, restore and appeal, data deletion request. The admin audit screen shows `auditLogs` and status changes together, using a collection-group query on `statusHistory` (list its index).
8. **Slot counting:** a transaction helper for `slotsFilled` so two quick taps cannot over-hire.
9. **Free rules.** Keep the rest of the rules permissive, but add:
   - On sign-up, `role` may only be `STUDENT` or `EMPLOYER`. `ADMIN` is set manually in the console.
   - Non-admins cannot change `role`, `isVerified`, `accountState`, `suspendedReason`, `suspendedReportId` or employer verification status. The rule checks which keys changed. The admin check reads the caller's own user document (one extra read per write).
   - Non-admins cannot change `birthDate` once `isVerified` is true.
   - Documents under `/users/{uid}/private/` are readable and writable only by that user.
   - Documents under `/verificationDocs/{ownerUid}/files/` are readable and writable by that user, and readable by an admin. Nobody else, including employers, can read them.
   - Messages in a conversation are readable and creatable only by its participants and admins (the rule reads the conversation document once, one extra read per check), and cannot be edited or deleted after sending. That an admin opens a conversation only from a report is app policy, not a rule.
   - Creating an application, a job, or a chat message requires `request.auth.token.email_verified == true`. This is free and backs up the in-app check. After the user verifies, the app must call `reload()` and `getIdToken(true)` so the token updates, and seeded test accounts must have verified emails.
   - Creating an application requires the student's profile document to have `isVerified == true` (one extra read). Unverified students can still read jobs and employer profiles.
   - While a job is Active or Paused, the owning employer may only change `pendingEdit`, `pendingEditSubmittedAt`, `jobState` (pause, resume, close) and `slotsFilled`. Admins can change anything, which is how an approved edit is applied.
   - Every new collection is writable by the intended roles.
10. **Refactor `ApplicantsActivity`:** build its buttons from `ApplicantActionRegistry`, and move the existing actions into handler files. Remove the current auto-mark-`VIEWED` when the list loads. Create every handler in the Action handlers table as a stub. After this, `ApplicantsActivity`, `ApplicantAdapter` and both registries are frozen.
11. **Seed and test accounts:** one student, one unverified student (can browse, cannot apply), one employer, one admin, one 16-year-old student (for the hours and night-window checks), one 14-year-old student (blocked from applying), and a few freshly seeded sample jobs with the new fields and different schedules so conflicts and minor safeguards can be demonstrated.
12. **Existing data:** a one-time update converting `ACCEPTED` to `INTERVIEW_SCHEDULED` on test data. Existing jobs are not migrated. Old test jobs without `jobState` are deleted or never shown, because student job lists only show jobs whose `jobState` is Active.
13. **Stubs, sections and entry points** (so no track edits another track's file):
   - Split `JobDetailActivity` into `JobDetailApplySection` and `JobDetailDisplaySection`, and `StudentProfileFragment` into `StudentProfileScheduleSection` and `StudentProfileResumeSection`. Each section is a Java class with its own `<include>` layout. Move the existing code into them unchanged. The host files are then frozen.
   - Create the student `ApplicationDetailActivity` shell (opened from the application card), with buttons from `StudentApplicationActionRegistry`.
   - Create stubs with final public signatures: `StatusTimelineView.bind(applicationId)`, `VerificationSubmissionActivity.start(context)`, `ReportFormActivity.start(context, targetType, targetId, attachmentId)`, `ProblemThreadActivity.start(context, category, applicationId)`, `EmployerPublicProfileActivity.start(context, employerId)`, `OfferDetailActivity.start(context, applicationId)`.
   - Write the `ApplicationService` skeleton signatures: `changeStatus(...)`, `markUnderReviewIfPending(applicationId)`, `expireOfferIfPast(application)`, `closeOpenApplicationsForJob(jobId, reason)`, `rescindOpenOffersForJob(jobId, reason)`, `closeHiring(jobId)`, `closeAllForEmployer(employerId, reason)`.
   - Place the hooks: `StudentProfileViewActivity` receives the `applicationId` in its intent and calls `markUnderReviewIfPending`. Remove the old business document upload from `EmployerProfileFragment` and add a Verification row that opens `VerificationSubmissionActivity`. Add Verification, "My data" and Help rows to both profile screens. Add every admin navigation entry, including the problem inbox.
   - Seed one test application in every status, so Stage 2 tracks can test without waiting for each other.

**Exit check:** the app builds, uploads work for an image and a PDF, several verification files for one user are stored without passing the size limit, a verification document cannot be read by another user, a non-participant cannot read a conversation, a verified student cannot change their birth date, an unverified student cannot create an application, an employer cannot change an Active job's fields directly, every stub handler builds and stays hidden, the split screens behave as before, existing flows still work, the transition table is reviewed, `AuditLogger` writes an entry, and the free rules are tested for a student, employer and admin.

---

## Stage 1: Parallel tracks (seven agents)

| Track | Focus | Depends on |
|---|---|---|
| A | Lifecycle and notifications | Stage 0 |
| B | Application content | Stage 0 |
| C | Schedule, matching, conflict checker and minor safeguards | Stage 0 |
| D | Job posting and employer profile | Stage 0 |
| E1 | Accounts: registration, login, email, 2FA, verification submission, suspended screen and appeal, "My data" | Stage 0 |
| E2 | Admin portal: queues, moderation, reports, suspension, audit screen, feedback | Stage 0 |
| P | Problem reports and support | Stage 0 |

### Track A: Lifecycle and notifications

**Task**
- Implement `ApplicationService` fully, including the history entry and notification creation for every status change (employer on new application, student on under review, shortlisted, interview, offer, hire, rejection).
- Implement `markUnderReviewIfPending` (move `PENDING` to `UNDER_REVIEW`, set `viewedAt`, do nothing if already reviewed). Stage 0 already calls it from `StudentProfileViewActivity`.
- Replace withdrawal-by-delete with `WITHDRAWN` plus an optional reason, allowed at any stage before `HIRED`. After `HIRED`, follow the exit and closing transitions table.
- Allow reapplying after `REJECTED`, `WITHDRAWN`, `OFFER_DECLINED`, `OFFER_EXPIRED`, `OFFER_RESCINDED` and `JOB_CLOSED` (if the job reopens). It is not allowed after `HIRE_CANCELLED` or `ENDED`. Keep blocking duplicates while an application is active.
- Store the rejection reason on the application.
- Build `StatusTimelineView` from `statusHistory`, and use it in `ApplicationDetailActivity`.
- Notification screen: tappable items with details, mark as read on open, pull-to-refresh, unread badge, grouping.
- Implement the automatic `JOB_CLOSED` and `OFFER_RESCINDED` changes from the exit table as `ApplicationService` methods that Track D (close hiring), Track E2 (job removal, suspension) and Track G (job filled) call. The deadline never closes applications.
- Optional "Ask employer for an update" nudge after several days without action.

**Files owned:** `ApplicationService`, `NotificationHelper`, `NotificationsActivity`, `ApplicationsFragment`, `ApplicationAdapter`, `ApplicationDetailActivity` (layout), `StatusTimelineView`, and the handlers assigned to Track A.

**Done when:** every status change writes one history entry and a notification, the student timeline shows the full path including "Under review", and every row of the exit table works.

### Track B: Application content

**Task**
- **Verified students only:** before the apply form opens, check the student's verification status. Not submitted: show "Verify your school ID to apply" with a link to Track E1's submission screen. Pending: "Your verification is being reviewed". Rejected: show the reason and a resubmit link. Unverified students keep full browsing.
- Apply form: cover letter, availability, optional expected rate, mobile number, and answers to the job's screening questions.
- At apply time, copy the job's schedule onto the application (the schedule snapshot) and call `ScheduleConflictChecker`. Overlaps with classes, committed jobs and open offers show a clear warning: the student can still apply, but **will not be able to accept an offer for this job unless the schedule changes or the other side is cleared**. Overlaps with interview-stage and pending applications show a soft notice. Before the form opens, call Track C's age check, which does block (see Track C).
- Generate a resume from the student profile, with an optional file upload through the shared helper.
- Consent checkbox with a short privacy notice, storing `consentAcceptedAt`. Add static Privacy Policy and Terms of Service screens. The Privacy Policy states what is collected and why, who can see it, and that chat messages are kept for safety investigations.
- Show the application content to the employer in a new section of `StudentProfileViewActivity`. Do not show any schedule conflict flag to the employer. Show the student's verified badge with its explanation ("school ID reviewed by the admin").
- Place Track A's `StatusTimelineView` in `StudentProfileViewActivity`.
- Add a "Report applicant" button for employers on `StudentProfileViewActivity` (calls `ReportFormActivity.start(...)` with the target filled in).
- Show the "employers must never charge fees" notice at apply time, with a warning that requests for deposits, registration fees or advance payments should be reported.

**Files owned:** `JobDetailApplySection`, `StudentProfileResumeSection`, `StudentProfileViewActivity`, the apply form, the View profile handler.

**Done when:** an employer sees the cover letter, availability, resume, contact details and the student's badge, a student applying for an overlapping job sees the warning that names what will block acceptance, and an unverified student sees the verify prompt instead of the apply form.

### Track C: Schedule, matching, conflict checker and minor safeguards

**Task**
- Student schedule input: class days and times and available working hours, saved to the profile.
- Student job lists (search, home, matching) show only jobs whose `jobState` is Active and whose deadline has not passed, so old unmigrated jobs never appear.
- Job matching: rank or filter jobs by availability, skills and preferences, with a match indicator on job cards. The job card opens the employer profile through `EmployerPublicProfileActivity.start(...)`.
- Build the shared `ScheduleConflictChecker` (see the behavior table below). It runs in the app after fetching the student's relevant applications, because Firestore cannot query time overlaps. Use the schedule snapshot on each application so no extra job reads are needed.
- The checker treats an `OFFERED` application past its `expiresAt` as expired: it never blocks or warns, even if its status has not been written yet.
- Include date ranges so one-time or short jobs do not conflict with later ones. Include rest time between class and work.
- Working-hours warning against the student's `maxHoursPerWeek`, plus a general working-student hours notice. The notice has no numbers until DOLE or PESO confirms the adult working-student limits.
- **Age and minor safeguards** (limits come from constants, confirmed with DOLE):
  - Compute the student's age from `birthDate` on the job's `startDate`, not on today's date, so a student who turns 18 before the job starts is not restricted wrongly.
  - Block applying when the student is below 15 (`MINIMUM_WORKING_AGE`), below the job's `minimumAge`, or above the job's `maximumAge` when one is set (SPES jobs, 30). Show the reason. No DOLE work permit is asked for applicants aged 15 to 17. The SPES maximum age is only a partial eligibility check, and the job shows that other conditions apply.
  - For applicants under 18, show a notice. **Block applying when the job's hours break the minor limits** (daily, weekly or the night window) or the job is marked hazardous. Track D normally prevents such a job from being open to minors, so this is a safety net for old data, and it means a 16-year-old never goes through interviews for a job they could not accept.
  - Re-check the same limits (including hazardous) against the **offer terms** when an employer sends an offer to an under-18 student and when the student accepts, because an offer can change the schedule. A violation blocks sending or accepting.
  - Expose `isMinor(student)` (under 18) and `ageOnDate(student, date)` helpers so other tracks do not recompute age.

**Files owned:** `ScheduleConflictChecker`, `MatchingUtil`, the minor safeguard checks, `StudentProfileScheduleSection`, `SearchFragment`, `StudentHomeFragment`, `FilterBottomSheet`, `JobAdapter`.

**Done when:** a job outside a student's free hours shows a conflict, the checker returns the right result for all four tiers, the job list can be sorted by match, the 16-year-old test student sees the notice and is blocked from a night job, and the 14-year-old test student is blocked from applying.

#### Conflict checker behavior

| Situation | Result | Where it applies |
|---|---|---|
| Overlaps with the student's **class schedule** | **Blocked** and explained with the exact days and hours | Accepting an offer |
| Overlaps with a **committed** job | **Blocked** with the exact overlap | Accepting an offer |
| Overlaps with another **open offer** (not past its expiry) | **Blocked** until the student declines one of the two | Accepting an offer |
| Overlaps with an **interview-stage** application | Soft notice, student can continue | Accepting an offer |
| Overlaps with a **pending** application | Soft notice, student can continue | Accepting an offer |
| Overlaps with the class schedule, a committed job or an open offer | Strong warning that says the student will not be able to accept unless the schedule changes or the other side is cleared | Applying, picking an interview time |
| Overlaps with an **interview-stage** application | Warning, student can continue | Applying, picking an interview time |
| Overlaps with a **pending** application | Soft notice | Applying |
| Combined weekly hours of committed jobs plus this job exceed `maxHoursPerWeek` | Warning | Applying, accepting an offer |
| Interview time overlaps another interview | Warning | Picking an interview time |
| Student aged 15 to 17 and the job's hours break the minor limits | **Blocked** | Applying |
| Student aged 15 to 17 and the offer terms break the minor limits | **Blocked** | Sending the offer, accepting the offer |
| Student aged 15 to 17 and the job is marked hazardous | **Blocked** | Applying, sending the offer, accepting the offer |
| Student below 15, below the job's minimum age, or above the job's maximum age | **Blocked** | Applying |

Accepting is blocked by anything the student has already agreed to or been offered: class hours, a committed job or an open offer. Applications still in progress (interview stage, pending) only produce notices, because they may never become jobs. Applying is blocked only when the age rules fail or the job's hours break the minor limits. Everything else warns.

Every blocked acceptance shows the ways out that apply: **Edit my schedule** (when class hours are the cause and the entry is wrong), **Decline the other offer** (when another open offer is the cause), **Decline this offer**, and **Report a problem** (category: schedule conflict). A blocked acceptance leaves the application at `OFFERED`, and the employer never sees the schedule flag or any field that reveals it.

### Track D: Job posting and employer profile

**Task**
- Employer job form for the new fields: job type, pay type and amount, region, qualifications, responsibilities, deadline, start and end dates, work days and hours, location, slots, minimum age.
- **Age limits:** `minimumAge` defaults to 15 and cannot be set lower. For the `SPES` job type the form offers an optional `maximumAge` (30) and shows that SPES has other eligibility conditions besides age.
- **Minor limits at posting time:** when the entered hours break the minor limits (daily, weekly or the night window), the form sets `minimumAge` to 18 and locks it, with a short explanation to the employer. Call Track C's checks so the rule lives in one place.
- **Hazardous work:** a 'hazardous or not suitable for minors' checkbox (RA 9231 bans hazardous work under 18). When ticked, `minimumAge` is set to 18 and locked, as with night hours.
- **Minimum wage warning:** for paid job types (not OJT/internship), convert `payAmount` to a daily rate using `payType` and `hoursPerWeek`/`workDays`, and compare it with the regional minimum for the job's `region`. Below the minimum: show the employer a warning and flag the job in the admin approval queue. This warns but doesn't block, because the conversion is approximate.
- **SPES duration:** for the SPES job type, count working days between `startDate` and `endDate` on the job's `workDays`. The job cannot be submitted outside `SPES_MIN_WORKING_DAYS` to `SPES_MAX_WORKING_DAYS`.
- **Required-field validation:** a job cannot be submitted for review until title, description, compensation, working days and hours, location, qualifications, responsibilities, employment type and minimum age are filled in.
- Structured description (Overview, Responsibilities, Requirements) and employer address as Barangay, Town/City, Province.
- Job states: Draft, Pending review, Active, Paused, Filled, Closed, Removed by admin. Past the deadline, a job stops accepting applications and leaves search, but stays Active for applications already in progress.
- **Editing a live job:** once a job is Active or Paused, `EditJobActivity` saves changes as a `pendingEdit` and sends it to the admin job approval queue. The live job stays unchanged until approval. One pending edit at a time, and the employer can cancel it. `slotsNeeded` cannot go below accepted plus hired plus active applications. Draft and rejected jobs are edited freely and resubmitted. Pause, resume and Close hiring are buttons, not edits.
- **Close hiring** button that calls Track A's close method.
- Admin approves every job before it goes live. Employers see the rejection reason. Track E2 provides the approval checklist.
- Optional screening questions with an optional knockout answer.
- Internship/OJT branch: school endorsement field instead of pay.
- **Employer profile:** company name, address, contact details and description, editable by the employer. Students can open it from the job card and job details. It shows the verification badge with a short explanation of what was checked ("the admin reviewed the submitted documents", not "guaranteed safe") and, if Track J is built, the ratings.
- Job details show the badge, the no-fee notice and a **"Report this job"** button. The employer profile has a **"Report employer"** button. Both call `ReportFormActivity.start(...)` with the target filled in.

**Files owned:** `CreateJobActivity`, `EditJobActivity`, `EmployerHomeFragment`, `EmployerJobAdapter`, `EmployerProfileFragment`, `EmployerPublicProfileActivity`, `JobDetailDisplaySection`.

**Done when:** a new job stays hidden until an admin approves it, then appears to students, an edit to a live job only appears after admin approval, a job with missing required fields cannot be submitted, a night-hours job is forced to minimum age 18, a hazardous job is forced to minimum age 18, a below-minimum-wage job shows a warning, a SPES job outside the allowed duration cannot be submitted, and a student can open the employer profile and report the job or employer.

### Track E1: Accounts and verification submission

**Task**
- **Registration:** students must enter a birth date. It cannot be blank, and it is locked for non-admins once the student is verified (Stage 0 rule).
- **Email verification:** use Firebase's built-in verification email. Require a verified email for applying, posting jobs and messaging.
- **Authenticator-app 2FA (TOTP):**
  - Required for admin and employer, optional for students.
  - Enrollment shows a QR code and asks for one code to confirm pairing.
  - After email and password login, ask for the 6-digit code when `mfaEnabled` is true.
  - Implement TOTP inside the app (standard 6 digits, 30 second steps, accept one step either side). Draw the QR with the ZXing library.
  - Store each user's secret in `/users/{uid}/private/mfa`, never in the main user document.
  - Generate a few one-time backup codes at enrollment.
  - Recovery if the phone is lost: backup code, or an email link to re-enroll, or an admin reset in the console.
  - Fallback if time runs short: authenticatorapi.com for pairing and validation. It sends the secret to a third party, so label it as demo-only.
- **Verification submission:** students submit a school ID and employers submit business documents through the shared upload helper with `PRIVATE_VERIFICATION`. Once the admin approves (Track E2), show the verified badge and a short explanation of what was checked.
- **Suspended screen and appeal:** the app checks `accountState` at login and on start and shows a suspended screen with the reason. The screen has an **Appeal** button, available to students and employers, that opens a problem thread (category: appeal suspension) through Track P.
- **"My data" screen:** the user can see and edit their profile information, see their consent record, delete their own uploaded documents, and request account deletion (this opens a request the admin handles and logs).

**Files owned:** registration, login and 2FA screens, `VerificationSubmissionActivity` (students and employers; the entry rows already exist from Stage 0), the suspended and appeal screens, the "My data" screen.

**Done when:** a student registers with a birth date, verifies email, enrolls 2FA, signs in with a code and submits a school ID, an employer does the same with business documents, a suspended student and a suspended employer each see the reason and send an appeal, and the "My data" screen works.

### Track E2: Admin portal

**Task**
- **Verification queues:** admin reviews student IDs (checking the birth date against the ID) and employer documents, and approves or rejects with a reason.
- **Admin dashboard counts:** total students, total employers, pending verifications, pending job approvals, active job postings, reported accounts, open reports, unresolved problems and complaints.
- **Admin job approval queue** (consumed by Track D's states) with a checklist: required fields complete, compensation shown, pay at or above the regional minimum (or a stated OJT allowance), no fee or deposit request, no misleading wording, realistic schedule, not hazardous if open to under-18 applicants, SPES duration within limits, and for jobs open to under-18 applicants, hours within the minor limits. It also handles edit requests, showing old and new values side by side. On approval, apply the changes, re-run the minor, hazardous and wage checks, refresh the schedule snapshot on open applications, notify applicants with open applications of what changed, and move applicants who are no longer eligible to `JOB_CLOSED` with the reason 'job terms changed'. Approved edits do not change accepted offers or hires, whose terms stay in the offer confirmation record. On rejection the employer sees the reason.
- **Content moderation:** admin can remove an active job that is misleading or fraudulent, with a reason. The job moves to `Removed by admin`, the employer is notified, and Track A's close methods close open applications, rescind open offers and leave hires untouched.
- **Reports (misconduct and fraud):**
  - One report form, called from the job, employer profile, applicant profile and a chat ("Report this conversation", which attaches the thread). Categories: fake job advertisement, suspicious employer, unpaid compensation, harassment, misleading job description, fake or abusive applicant, other.
  - Admin report queue: review, open the attached conversation if any (app policy: only from a report), record the outcome and action taken, and resolve. A resolved report can link to a suspension or a job removal.
  - Reports are for misconduct that the admin investigates. Track P's problems are for process and support issues.
- **Suspend and restore** accounts only with a written reason, and link the report if there is one (`suspendedReportId`). Suspending an employer calls Track A's close methods on their active jobs (open applications closed, open offers rescinded, hires untouched). When an appeal arrives (Track P), the admin can reply, restore the account with a note, or uphold the suspension. Both outcomes are logged.
- **Audit log screen:** filter by actor, action and date. It shows `auditLogs` together with status changes from `statusHistory`, for both users and admins. Use paged queries to protect Spark read quotas.
- Feedback and suggestions inbox.

**Files owned:** all `ui/admin/` files except the problem inbox, `ReportFormActivity`, and the report screens.

**Done when:** an admin signs in with a code, verifies a student, approves a job against the checklist, approves and rejects a live job edit, removes a misleading job, resolves a report, suspends an account with a reason, answers an appeal, and every action shows in the audit log.

### Track P: Problem reports and support

**Task**
- **"Report a problem"** button on each application (for students and for employers), plus a general Help screen.
- Student categories: employer not responding, stuck or wrong status, interview problem, offer or pay dispute, upload or app issue, schedule conflict, appeal suspension, data request, other.
- Employer categories: student no-show, unresponsive applicant, inappropriate messages, incorrect profile information, upload or app issue, appeal suspension, data request, other.
- Application ID, job and current status are attached automatically when the problem starts from an application.
- A thread per problem. The reporter and the admin exchange messages. Status goes Open, In review, Resolved. The reporter is notified of replies.
- Admin inbox in the admin portal, labeled by reporter role and filtered by status and category. Appeals are shown with a clear label.
- Link from a blocked offer acceptance to "Report a problem" with the category prefilled as schedule conflict.
- Make sure a suspended user can still open the appeal thread.

**Files owned:** problem report screens, `ProblemThreadActivity`, the Help screen, the admin problem inbox (navigation entry already exists from Stage 0), and the Report a problem handlers.

**Done when:** a student and an employer can each raise a problem, a suspended student and a suspended employer can each appeal, an admin can reply and resolve each, and both sides see notifications.

### Conflict rules for Stage 1

- No two tracks own the same file. Shared screens were split in Stage 0 into handlers, section classes and included layouts, and the host files are frozen.
- A track that needs a change in a frozen file, a model, a constant, the transition table or the rules asks the reviewer, who makes the change between merges.
- Cross-track calls go only through the Stage 0 signatures (`ApplicationService`, `ReportFormActivity.start`, `StatusTimelineView`, and the other stubs). Signatures are never changed without the reviewer.
- Merge order: A first, then E1 and E2, then D, B, C, P in any order.

---

## Stage 2: Interview, messaging and offer (two agents in parallel, after Tracks A and C are merged)

Tracks F and G share no files: each fills in only its own handlers and screens, and each tests with the seeded applications instead of waiting for the other.

### Track F: Interviews and messaging

**Task**
- Interviews as a subcollection (multiple rounds): mode (face-to-face, online, phone), location or link, contact person, what to bring.
- Employer proposes one or several time slots. The student picks one, or requests a reschedule, or declines. When picking a slot, call `ScheduleConflictChecker` and show warnings.
- Employer can cancel (back to `SHORTLISTED`), mark completed (`INTERVIEW_DONE`), or mark a no-show (`REJECTED`). A student declining the interview moves to `WITHDRAWN` (see the exit table).
- Optional private interview feedback for the employer.
- Reminder before the interview (local notification through WorkManager) and optional calendar export (.ics).
- **In-app messaging: extend the existing chat, do not build a second one.** Keep the current `Conversation`, `Message`, `ConversationHelper`, `ChatActivity` and `ChatListFragment`, and add only:
  - A requirement for a verified email before sending.
  - A fixed banner at the top of each conversation: never pay a fee or deposit, and report anyone who asks.
  - A simple keyword check (for example "deposit", "registration fee", "advance payment", "send money") that shows a warning to the student and sets `warningFlagged` on the message.
  - No edit and no delete in the app, matching the Stage 0 rule. The Privacy Policy says messages are kept for safety investigations.
  - An optional `applicationId` on the conversation when it comes from an application.
  - A "Report this conversation" button that opens the report form from Track E2 with the thread attached. The admin opens a conversation only from a report (app policy).
- Auto-post interview details into the chat of the matching conversation.
- Employer messages grouped by job posting (check what the existing chat already does and only fill gaps).

**Files owned:** interview screens and dialogs, the existing chat files listed in the ownership table, and the handlers assigned to Track F.

**Done when:** a two-round interview runs end to end with reminders and conflict warnings, a student and employer can message each other in the existing chat, a fee-related message shows the warning, a non-participant cannot read the conversation, and a reported conversation reaches the admin with the thread attached.

### Track G: Offer and hiring

**Task**
- Employer creates a written offer: position, pay type and rate, work schedule, responsibilities, workplace address, start date, a required expiry (default 3 days, up to 14). Sending to an under-18 student runs the minor-limit check on the offer terms. Sending is blocked when the offer limit by slots is reached (see the exit table rules).
- Student reviews it, then accepts, declines or requests changes. The employer can revise and resend, or rescind the offer.
- On accept, call `ScheduleConflictChecker` and the minor safeguard check. **Block** the acceptance when the job overlaps the student's class schedule, a committed job or another open offer, or when an under-18 student's offer terms break the minor limits. Show the exact overlap and offer the ways out that apply (see Track C). Overlaps with interview-stage and pending applications show notices only. The employer sees no trace of the block.
- Expired offers are treated as closed as soon as `expiresAt` passes: the conflict checker and offer limit ignore them, and the first app that sees one writes `OFFER_EXPIRED`.
- **Rescind:** the employer can rescind an open or accepted (not yet hired) offer with a reason (`OFFER_RESCINDED`).
- Implement the Send offer and Confirm hire handlers (replacing the old direct Hire button). After `OFFER_ACCEPTED`, the employer confirms the hire, which moves to `HIRED` and increments `slotsFilled` using the transaction helper.
- **After the hire:** employer actions for Started (`ACTIVE`, also set automatically on the start date), Cancel hire before start (`HIRE_CANCELLED`, reason required, frees the slot), End employment (`ENDED` with reason) and Reopen this slot. Student actions: Back out before start (`WITHDRAWN`, frees the slot) and Resign (`ENDED`, with an effective date). Contract completion is set automatically when the job's `endDate` passes.
- **Offer confirmation record:** when the student accepts and the employer confirms, store a read-only copy of the final terms and both confirmation times. Both parties can open it from the application.
- When slots are full, close the job and let Track A's job-closed handling notify the rest.
- **Several offers:** two open offers that overlap block each other until the student declines one. Open offers that do not overlap stay open and can all be accepted, so there is no general "decline the others" prompt.

**Files owned:** `OfferDetailActivity`, offer dialogs, the offer confirmation record, slot logic use, employment actions (start, cancel hire, end, reopen slot), and the handlers assigned to Track G.

**Done when:** the path from `INTERVIEW_DONE` to `HIRED` works for both roles, both parties can open the final offer record, an acceptance that overlaps class hours, a committed job or another open offer is blocked, a minor-limit violation is blocked, non-overlapping offers can all be accepted, an expired offer never blocks another offer, the offer limit stops extra offers, a rescinded offer and a cancelled hire free their slot correctly, `ACTIVE` to `ENDED` works for completion, resignation and termination, and a full job closes automatically.

---

## Stage 3: Optional extras

Pick by time left.

- **Track H, onboarding and end of work:** requirements checklist (SSS, PhilHealth, Pag-IBIG, TIN, NBI or barangay clearance) with a hint about free documents for first-time jobseekers (RA 11261), and a Certificate of Employment as a PDF (available once a hire is `ACTIVE` or `ENDED`). Hiring does not depend on this checklist.
- **Track I, employer screening tools:** private notes and ratings per applicant, filter and sort by skills and availability match, bulk reject, a pipeline (kanban) view by stage.
- **Track J, reputation:** employer ratings by students with a verified application or hire record only (workplace environment, professionalism, schedule flexibility, timely pay, overall). Show the ratings on the employer profile. Add a **moderation and dispute process**: any user can report a review, the employer can dispute a review with a reply, and the admin decides to keep or hide it and records the reason in the audit log.

---

## Stage 4: Integration and demo

1. Run the full path: employer registers, verifies email and sets up 2FA, completes the profile, is verified, job is approved, student registers with a birth date, verifies and sets a schedule, sees matches and applies, employer opens the profile (status changes to Under review), shortlists and interviews, offer, hire, student starts work (`ACTIVE`) and the contract ends (`ENDED`).
2. Test the side paths: unverified student blocked from applying, live job edit approved and rejected, withdraw, reject, offer declined, offer expired, offer rescinded, close hiring, offer limit reached, back out before start, hire cancelled for a first-day no-show, resignation, termination with reopen slot, job closed with open applications, job removed by admin, report and suspension, suspension appeal (student and employer), lost-phone recovery, data deletion request.
3. **Conflict demo:**
   - Case 1, two overlapping open offers: the student applies to two jobs with overlapping hours (warning that acceptance will be blocked), receives both offers, and is blocked when trying to accept either. The student declines one, and the other can then be accepted.
   - Case 2, committed job: another employer sends a third offer that overlaps the job the student accepted. Accepting it is blocked as a committed overlap, with the exact overlap shown.
   - Case 3, class hours: an offer that overlaps the student's class hours is blocked. The student fixes the schedule entry or declines the offer, and the block clears.
   - Case 4, no overlap: a fourth offer on different days can be accepted while the others stay in place.
4. **Minor demo:** the employer enters night hours and the form forces minimum age 18, and a job marked hazardous is forced to minimum age 18, so the 16-year-old test student cannot apply. Show that a changed offer for a minor is blocked on send, and that the minor's birth date cannot be edited after verification. The 14-year-old test student is blocked from applying to any job.
5. **Safety demo:** a student receives a message asking for a deposit (warning shown), reports the conversation, and the admin removes the job and suspends the employer with a reason. The employer appeals and the admin replies.
6. **Problem demo:** a student and an employer each raise a problem, and the admin resolves them.
7. **Privacy demo:** show that another user cannot open a school ID or read someone else's conversation, and show the "My data" screen.
8. Update `application-process.md` to the new behavior.
9. Prepare a short demo script and keep the three test accounts, the 16-year-old and 14-year-old accounts, and the sample data.
10. Create any Firestore composite indexes the tracks listed, including the `statusHistory` collection-group index.
11. Include a "project limitations" slide: test data only, permissive rules except verification documents and messages, in-app notifications, third-party or local 2FA, audit log not tamper-proof, admin reading a conversation only from a report is policy, PDFs on the free host not restricted, minimum wage check is an approximate warning.

---

## Priority and cut line

| Priority | Item |
|---|---|
| 1 | Stage 0 (upload helper first) |
| 2 | Track A, Track D, Track E1, Track E2 (core process) |
| 3 | Track B, Track C, Track P |
| 4 | Track F and Track G (core, run together) |
| 5 | Track J, then I, then H (optional) |

If time is short: cut Stage 3 first, then drop 2FA backup codes and the email-link recovery, then trim Track F to a single interview round without slots or feedback, then drop the chat keyword check (keep the existing chat with the banner and the report button). Keep the offer-accept block, because it is the main schedule demo. Track G is never cut, because hiring and the exits depend on it. Do not cut the four core safety items named in the scope table: private verification documents, `AuditLogger`, the suspension reason and appeal, and the report form.

---

## Spark limitations and workarounds

| Platform document feature | Limitation on Spark | Workaround |
|---|---|---|
| Notify students on status change | No push to another user's phone without a server | In-app notifications and badge. Local reminders for the user's own interview |
| Two-factor authentication | Firebase's built-in TOTP needs a paid feature | TOTP implemented in the app (fallback: authenticatorapi.com). The secret is in Firestore behind a private rule, which is weaker than server-side storage |
| Account suspension | Real blocking needs a server | `accountState` checked at login and on start |
| Suspension appeal | No server workflow | Appeal opens a problem thread that the admin answers, for students and employers |
| Audit logs | Tamper-proof logging needs a server | `statusHistory` for status changes and `AuditLogger` for other key actions. Admins could still edit entries in the console |
| Auto-expiry of jobs and offers | Needs a scheduled job | Checked when data loads. Expired offers are ignored by the conflict checker and offer limit from the moment they pass, even before their status is written |
| "Delete my data" and retention | Cascading cleanup needs server code | Users delete their own documents. Account deletion is a request the admin handles. No automatic retention rules |
| In-app messaging records | Retention and deletion rules need server code | Messages are limited to participants and admins and cannot be edited or deleted. The Privacy Policy states they are kept for safety investigations. "Admin opens a conversation only through a report" is app policy |
| Restricted access to sensitive documents | Rules are otherwise permissive | School IDs and business documents are stored privately, one document per file (owner and admin only). PDFs on the free host cannot be restricted, so require a photo upload for verification documents or note the limitation |
| Role-based access | Roles are a field in a document | Free rule locks the role and verification fields, and a verified student's birth date |
| Child labor safeguards | Legal limits need review | Minimum age 15, hours and night-window checks for workers under 18 from constants, hazardous jobs closed to under-18, caught at job posting and at apply time, optional SPES maximum age of 30 (a partial eligibility check), confirmed with DOLE |
| Minimum wage and SPES rules | Wage orders change and SPES eligibility needs PESO | Values kept in constants, wage check is a warning, SPES duration checked on the job form, confirmed with DOLE and PESO |
| Data Privacy Act and Labor Code compliance | Needs legal review | Notices and checks shown for the demo. Test data only |
| Complex matching queries | Firestore cannot query time overlaps | Fetch narrow results and compare in the app |
| Read and write quotas | Spark has daily limits | Narrow queries, paged audit and report lists, one write per status change, cache, avoid broad live listeners |
| Document size | 1 MiB per Firestore document | Shared upload helper with size limits, one document per verification file |

## Mapping to the platform document

| Platform phase | Covered by |
|---|---|
| 1 Email verification, role-based access, profiles | Track E1 (registration, email, 2FA, "My data"), Stage 0 free role rule, Track B, Track C, Track D (employer profile) |
| 2 Employer verification, job approval, posting requirements | Track E1 (submission), Track E2 (review, approval checklist, moderation), Track D (required fields) |
| 3 Schedule management, job matching, application tracking | Track C, Track A |
| 4 Reporting, complaints, suspension, audit logs | Track E2 (reports, suspension, audit screen), Track E1 (suspended screen and appeal), Track P |
| 5 Messaging, interview scheduling, offer confirmation | Track F (interviews, existing chat extended), Track G (offer and confirmation record) |
| 6 Ratings, feedback, analytics | Track J (reviews and disputes), Track E2 (dashboard, feedback) |

Phases are priority labels here, not a build order.

| Platform document section 8 system | Covered by |
|---|---|
| Verification System | Track E1, Track E2, Stage 0 private verification documents |
| Job Management System | Track D, Track E2 (approval and moderation) |
| Smart Job Matching System | Track C |
| Safety and Reporting System | Track E2 (reports, suspension), Track E1 (appeal), Track F (chat warnings), Track P, Track C (minor safeguards) |
| Application Management System | Track A, Track B, Track F, Track G |

---

## Reference links

- Authenticator API (fallback pairing and validation service): https://www.authenticatorapi.com/ and its source at https://github.com/infiniteloopltd/AuthenticatorAPI.com
- TOTP standard (RFC 6238): https://datatracker.ietf.org/doc/html/rfc6238
- ZXing (QR code library for Android): https://github.com/zxing/zxing
- Firebase email verification and email link sign-in: https://firebase.google.com/docs/auth/android/email-link-auth
- National Privacy Commission: https://privacy.gov.ph/
- Department of Labor and Employment: https://www.dole.gov.ph/

## Differences from v3

| Item | v3 | v4 |
|---|---|---|
| Second login step | Undecided | TOTP in the app, backup codes, email-link recovery |
| Email verification | Optional | Required for key actions |
| Conflict checker | Class schedule and hours warnings | Cross-application, four tiers, with a block on acceptance |
| Employer conflict flag | Planned | Removed |
| Problem reporting | Admin reports only | New Track P for both roles |
| Role protection | Open | Free rule on role and verification fields |
| Uploads | Existing approach | Shared helper, built and tested first |
| Application documents | No schedule data | Schedule snapshot copied onto each application |

## Changes in this revision (alignment with the platform document)

| Gap found | Change |
|---|---|
| "Under Review" status shown only as a `viewedAt` timestamp | Added `UNDER_REVIEW`, set when the employer first opens the profile, with a status mapping table |
| No general in-app messaging, no safety records | Warning banner, keyword warning, no edit or delete, report-this-conversation, on the existing chat |
| No suspension appeal | Suspension needs a reason, suspended screen has an Appeal button that opens a problem thread |
| Sensitive documents not restricted | Private verification document rule and an upload `visibility` option |
| Audit log covered admin actions only | `AuditLogger` in Stage 0, used by all tracks for user and admin actions, with a filterable screen |
| Child labor safeguards limited to an age check | Minor limits in constants, warnings on apply, block on offer accept, under-18 test account |
| No clear way to report a job, employer or applicant | Report entry points on job details, employer profile, applicant profile and chat, with recorded outcomes |
| Employer information not shown to students | Employer profile with details and verification badge, plus the student badge shown to employers |
| No content moderation of live jobs | Admin can remove a job with a reason (`Removed by admin`), applicants are notified |
| Job posting requirements not enforced | Required-field validation and an admin approval checklist |
| Privacy features limited to static screens | "My data" screen, consent record, deletion request, retention notice for messages |
| Reputation flow lacked dispute handling | Track J adds report, employer dispute and admin decision |
| Offer confirmation not recorded | Read-only offer record with both confirmation times |
| Dashboard missed some document items | Counts now include reported accounts and unresolved complaints |

## Changes in revision 2 (confirmed decisions)

| Decision | Change |
|---|---|
| Accepting an offer is fully blocked on any schedule conflict | Class-hours overlaps and overlaps with other open offers now block at acceptance, along with committed jobs. A blocked dialog offers the ways out that apply. Track C table, Track G and the Stage 4 conflict demo updated |
| Minimum working age is 15 | `MINIMUM_WORKING_AGE = 15`. Applying is blocked below 15 or below the job's minimum age. Age is computed on the job's start date. No work permit is asked for ages 15 to 17 |
| SPES covers ages 15 to 30 | Optional `maximumAge` on jobs (30 for SPES), set in the job form and checked when applying |
| Under-18 limits | Starting values set to 8 hours a day, 40 hours a week and a 10 PM to 6 AM night window, still to be confirmed with DOLE or PESO |
| Treated as a school project | Wording changed from "prototype" to "project" in the scope table, agent context, limitations table and demo checklist |
| Test accounts | Under-18 account is now a 16-year-old, plus a 14-year-old account to demonstrate the apply block |

## Changes in revision 3 (review)

| Review point | Change |
|---|---|
| Conflict demo contradicted the rules, since open offers block acceptance | Demo split into four cases: two overlapping open offers (blocked until one is declined), a committed overlap, class hours, and a non-overlapping offer that can be accepted |
| "Accepting one prompts them to decline the others" conflicted with the block | Removed. Overlapping open offers block each other until one is declined, and non-overlapping offers can all be accepted |
| "Any conflict" in the summary versus the table | Stated explicitly: class hours, committed jobs and open offers block acceptance, while interview-stage and pending applications only show notices. Four tiers replace three levels (committed, open offer, interview stage, pending) |
| Employer appeals had no category | "Appeal suspension" added to the employer problem categories, and Track P's done-when covers both roles |
| Privacy claims were not enforced | Rule limits messages to the conversation's participants and admins and blocks edits and deletes. "Admin reads only through a report" is worded as app policy in the scope table, Track E2, Track F and the limitations table |
| `ACTIVE` missing from the committed tier | Added when Track H is built, and noted in Track H |
| One verification document per user could pass 1 MiB | Stored one document per file under `/verificationDocs/{ownerUid}/files/{fileId}`, rule and exit check updated |
| Messaging duplicated the existing chat | No new `Message` model and no `/applications/{id}/messages`. Track F extends the existing chat classes, with only the missing fields added |
| A minor could edit their own birth date | Birth date is required at registration and locked for non-admins once the student is verified |
| Minor night-hour violations surfaced too late | The job form forces `minimumAge` to 18 for hours that break the limits, applying is blocked as a safety net, and offer terms are re-checked on send and accept |
| Class overlaps were only warned about at apply time | The apply warning now says plainly that acceptance will be blocked unless the schedule changes or the other side is cleared |
| Duplicate history writes | `statusHistory` is the single record of a status change. `AuditLogger` skips status changes, and the admin audit screen merges both through a collection-group query. This keeps the student timeline simple and avoids opening the audit log to students |
| Track E was too large | Split into E1 (accounts) and E2 (admin portal), with ownership, merge order, mapping, priorities and seven-agent count updated |
| Scope wording disagreed with the cut line | The scope table now names the four core safety items |
| Legal notes | SPES maximum age marked as a partial check, since eligibility has other conditions. Adult working-student limits are left out of the constants until confirmed |

## Changes in revision 4 (real-world checks)

| Gap | Change |
|---|---|
| Hazardous work for minors not covered | Added `isHazardous` checkbox on the job form that forces `minimumAge` to 18, and blocked under-18 applicants in the checker and offer flow |
| No minimum wage check | Added `region`, a regional minimum wage table in constants, an approximate daily-rate warning on the job form, and an admin approval checklist flag |
| SPES duration not checked | Added `SPES_MIN_WORKING_DAYS` (20) and `SPES_MAX_WORKING_DAYS` (78) checked against working days on the job form |
| Email verification was app-only | Added a free Firestore rule requiring `request.auth.token.email_verified == true` when creating an application, job, or chat message |

## Changes in revision 5 (verification, live edits and exits)

| Decision | Change |
|---|---|
| Old jobs not migrated | Student job lists show only `Active` jobs; old test jobs without `jobState` are deleted or never shown, and sample jobs are re-seeded |
| Live job edits need admin approval | Active or Paused jobs save changes as `pendingEdit`, locked by a free rule and reviewed side-by-side in Track E2's approval queue |
| Only verified students can apply | Track B blocks applying with a verification prompt while keeping full browsing; a free rule checks `isVerified == true`, and an unverified student test account is added |
| Exits follow the real process | Added the Exit and closing transitions table, promoted `ACTIVE` and `ENDED` to core, and added `OFFER_RESCINDED`, `HIRE_CANCELLED`, reopen slot, and resignation |
| Expired offers never block | The conflict checker and slot offer limit ignore `OFFERED` items past `expiresAt` immediately, even before `OFFER_EXPIRED` is written |
| Offers always close | Offer expiry is required (default 3 days, max 14), employers can rescind, Close hiring closes all open offers and applications, and offers are capped by open slots |
| Application deadline | Past the deadline, a job leaves search and stops accepting new applications, while in-progress applications continue |

## Changes in revision 6 (ownership)

| Collision | Fix |
|---|---|
| Track A edited `StudentProfileViewActivity` (B) for `UNDER_REVIEW` and the timeline | Stage 0 places the `markUnderReviewIfPending` call. Track A owns `StatusTimelineView` and Track B places it |
| Track A needed to remove auto-viewed code in `ApplicantsActivity` | Removed by the Stage 0 refactor |
| F and G both edited `ApplicantsActivity` | Action registry with one handler file per action, each owned by one track. The screen is frozen |
| F and G needed student buttons in Track A's application list | Student `ApplicationDetailActivity` with its own handler registry |
| `JobDetailActivity` and `StudentProfileFragment` shared by several tracks | Section classes and included layouts per track, host files frozen |
| Employer verification upload sat inside Track D's `EmployerProfileFragment` | Stage 0 moves it to E1's `VerificationSubmissionActivity`, behind an entry row |
| Nobody owned the student job lists | Track C owns `SearchFragment`, `StudentHomeFragment`, `FilterBottomSheet` and `JobAdapter` |
| Problem inbox navigation lived in E2's admin files | Stage 0 adds every admin navigation entry |
| Track G lowest priority but required for hiring | F and G both core at priority 4. G is never cut |
