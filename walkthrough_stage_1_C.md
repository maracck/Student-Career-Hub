# Stage 1 — Track C (Schedule, Matching, Conflict Checker & Minor Safeguards) Walkthrough

Implemented Track C strictly within Track C's file ownership boundaries while leaving all Stage 0 frozen files (`JobDetailActivity`, `StudentProfileFragment`, `ApplicantsActivity`, `ApplicantAdapter`, `ApplicantActionRegistry`, `StudentApplicationActionRegistry`, `JobDetailDisplaySection`, `ProblemThreadActivity`) and other tracks' files (`JobDetailApplySection`, `ApplyJobActivity`, `StudentProfileResumeSection`, `ApplicationService`, `ApplicationStatusRules`, `AppConstants`, models) untouched.

## Summary of Changes

1. **Core Schedule, Conflict Checker & Minor Safeguards (`service/schedule/`)**
   - [ScheduleTimeUtil.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/service/schedule/ScheduleTimeUtil.java): added `formatDisplayRange(int, int)` and pure-Java day/time/date-range/working-day helpers (`parseMinutesOfDay`, `splitOvernight`, `overlapOf`, `gapMinutes`, `dateRangesOverlap`, `isDeadlinePassed`, `countWorkingDays`).
   - [ScheduleConflictChecker.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/service/schedule/ScheduleConflictChecker.java): 4-tier conflict checker (`COMMITTED`, `OPEN_OFFER`, `INTERVIEW_STAGE`, `PENDING` via `ApplicationStatusRules.getConflictTier`), evaluating schedule snapshots without extra job reads, ignoring expired `OFFERED` applications immediately (`expiresAt`), checking date range overlaps, enforcing a 30-minute class-to-work rest buffer warning, checking `maxHoursPerWeek`, and emitting `WORKING_STUDENT_HOURS_NOTICE`.
   - [MinorSafeguardChecker.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/service/schedule/MinorSafeguardChecker.java): exposes `isMinor(student)`, `isMinorOnDate(student, date)`, `ageOnDate(student, date)`, `jobRequiresAdult(job)`, `spesDurationViolation(...)`, `checkApplyEligibility(...)`, `checkOfferTerms(...)`, and `employerSafeSummary()` (enforcing `MINIMUM_WORKING_AGE = 15`, job `minimumAge`, optional SPES `maximumAge = 30`, RA 9231 8h/day, 40h/week, 10 PM–6 AM night window, `isHazardous`, and SPES 20–78 working days without leaking student age, birth date, or schedule to employers).
   - [StudentScheduleLoader.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/service/schedule/StudentScheduleLoader.java): parallel student-side loader fetching `/students/{uid}` and `/applications` (`whereEqualTo("studentId", uid)`).

2. **Job Visibility & Matching (`MatchingUtil`)**
   - [MatchingUtil.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/util/MatchingUtil.java):
     - `isJobOpenForStudents(job, now)` allows only `jobState == ACTIVE` jobs (excluding unmigrated null-state jobs) whose `applicationDeadline` has not passed and whose `slotsFilled < slotsNeeded`.
     - `evaluateMatch(...)`, `rankJobsByMatch(...)`, `sortJobsByMatch(...)`, and `matchesStudentAvailability(...)` score and rank jobs using minor/age safeguards, `ScheduleConflictChecker`, `availability` blocks / `scheduleAvailable` tags, `maxHoursPerWeek`, skills/course alignment, and employer verification.

3. **Student Schedule UI (`StudentProfileScheduleSection`)**
   - [StudentProfileScheduleSection.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/StudentProfileScheduleSection.java) & [section_student_profile_schedule.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/section_student_profile_schedule.xml): preserves `StudentProfileFragment` compatibility while adding private class schedule blocks (`classSchedule`), free working-hour blocks (`availability`), preferred weekly hours cap (`maxHoursPerWeek`), `WORKING_STUDENT_HOURS_NOTICE`, and `Save Class & Hours Schedule` persisting to `/students/{uid}` and logging `SCHEDULE_UPDATED` via `AuditLogger`.

4. **Student Job Lists, Filters & Job Cards**
   - [item_job_card.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/item_job_card.xml) & [JobAdapter.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/adapter/JobAdapter.java): displays match badge (`tvMatchIndicator`) and summary (`tvMatchReason`), formats `payAmount`/`payType` and `workDays` chips, and opens `EmployerPublicProfileActivity.start(...)` when tapping the employer row.
   - [bottom_sheet_filters.xml](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/res/layout/bottom_sheet_filters.xml) & [FilterBottomSheet.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/FilterBottomSheet.java): adds `SortBy.BEST_MATCH` and supports structured schedule availability matching.
   - [SearchFragment.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/SearchFragment.java) & [StudentHomeFragment.java](file:///c:/Users/marcc/AndroidStudioProjects/StudentCareerHub/app/src/main/java/com/example/studentcareerhub/ui/student/StudentHomeFragment.java): query `jobState == ACTIVE`, filter with `MatchingUtil.isJobOpenForStudents`, rank with `MatchingUtil` using `StudentScheduleLoader`, refresh on `onResume()`, and count `PENDING`/`UNDER_REVIEW` and `INTERVIEW_SCHEDULED`/`INTERVIEW_DONE` on home stats.

## Firestore Composite Indexes Needed
- **None.** All Track C queries use single-document gets (`/students/{uid}`) or single-field equality queries (`jobs` where `jobState == ACTIVE`, `applications` where `studentId == uid`) with in-app filtering and sorting.

## Verification Results
- `.\gradlew.bat testDebugUnitTest assembleDebug "-Dorg.gradle.java.home=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"`: **BUILD SUCCESSFUL**
  - `TrackCScheduleMatchingTest`: 7/7 passed
  - `ApplicationStatusRulesTest`: 5/5 passed
  - `DocumentUploadChunkingTest`: 1/1 passed
  - `ProfileCompletionUtilTest`: 4/4 passed
  - `TrackALifecycleTest`: 4/4 passed
  - `TrackBApplicationContentTest`: 4/4 passed
  - `TrackE1AccountTest`: 6/6 passed
  - `TrackE2AdminPortalTest`: 5/5 passed
  - `TrackPProblemSupportTest`: 5/5 passed

## Manual Live Test Flow (Student, Employer, Admin)
1. **Student (Regular Verified, 16-year-old Minor, 14-year-old):**
   - Open **Profile** -> tap **Edit** on Schedule & Availability -> add a class block (e.g., `MON 09:00–12:00`), add a free working-hours slot (e.g., `TUE 13:00–17:00`), set preferred `maxHoursPerWeek`, and tap **Save Class & Hours Schedule**.
   - Open **Home** and **Explore (Search)** -> confirm only `ACTIVE` jobs with unexpired deadlines appear, match badges/reasons appear on cards, `Best Match` sorts matching jobs above class-conflicting jobs, and tapping an employer name opens `EmployerPublicProfileActivity`.
   - With the **16-year-old** account, verify night/hazardous jobs show `Ineligible` and block applying while safe daytime jobs show the minor safeguard notice; with the **14-year-old** account, verify all jobs block applying below age 15.
2. **Employer:**
   - Verify posted active jobs appear in student feeds once approved, and confirm student private class schedules, conflict flags, age, and birth dates are never displayed on employer screens.
3. **Admin:**
   - Open **Audit Log** (`AdminAuditLogFragment`) and confirm `SCHEDULE_UPDATED` entries appear after a student saves their schedule; approve/remove jobs and verify student job feeds immediately reflect `ACTIVE` vs non-active states.
