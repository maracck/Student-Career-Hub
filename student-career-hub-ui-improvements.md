# Student Career Hub: UI Improvements

This document has four parts. Part 1 is the list already identified. Part 2 is additional improvements found by reviewing the screenshots (student side, employer side, chat, and login). Part 3 maps each change to files in the codebase. Part 4 covers new findings from the latest screenshots (8:03 to 8:07 pm) and the updated priority list for the next pass.

> **Implementation Status (2026-12-10)**:
> - **Done**: Chatbox `adjustResize` + `systemBars() | ime()` insets + `IME_ACTION_SEND`; Chat **Send** icon (`ic_send`) & **Back** arrow (`ic_arrow_back`); Status bar overlap fix (`fitsSystemWindows="true"`) on main, job detail, and all secondary activities (`NotificationsActivity`, `ApplicantsActivity`, `StudentProfileViewActivity`, `CreateJobActivity`, `EditJobActivity`, `MapPickerActivity`); `ic_arrow_back` on Notifications, Applicants, and Student Profile View; Employer stat cards equal height (`fragment_employer_home.xml`); Simplified sign-in error (`"Sign-in failed: Incorrect Email/Password"`); Login email/lock/Google icons (`ic_email`, `ic_lock`, `ic_google`); Student Applied **Rejected** filter chip & live chip counts; Employer name fallback in `ApplicantsActivity` and `JobAdapter`; **Log Out confirmation dialog** with destructive red confirm button on both Student and Employer profiles; **Notifications** client-side sort, empty state, error+Retry state, and `"Mark all as read"` label; **Job cards & Home** (Material star icons, category pill separated from schedule chips, schedule chip overflow summary `"All days"` / `"+N more"`, Plus Code stripping, timestamp on its own line, `"Recent Jobs"` top margin, `"Unpaid"` formatting); **Applicants** (live-recomputed counters including `VIEWED` in Pending, `"Applicants for <Job>"` header, fixed button order, white text contrast on Accept/Hire, Message button, Reject optional reason + destructive confirm); **Employer Student Profile view** (photo, non-clickable tag chips, Message button, Open Resume button); **Post/Edit Job** (required `*` markers, salary helper text + `0` Unpaid or `100..50000` validation, description 1000-char counter, schedule Flexible overlap handling, sticky bottom submit bar); **Pull-to-refresh** (`SwipeRefreshLayout`) on Home, Search, Applications, Employer Home, and Chat List; **Employer Reopen** button + red Close confirmation; **Phone validation** & **Verification status badge** (`Unverified`/`Pending`/`Verified`) + per-section **Edit** & sticky **Save** bar on Employer Profile; **Predefined courses & skills** dropdowns, circular **Profile photo upload**, **Profile completeness %** bar, **Schedule overlap** handling, **Resume UX** (accepted types, file name, Replace/Remove), per-section **Edit** toggles, and sticky **Save** bar on Student Profile; **Chat UI** header avatar, 2-line title/subtitle, **Profile peek**, **Date separators** (`Today`/`Yesterday`/date), empty state, sent/read ticks (`✓`/`✓✓`), and **Conversation list avatars**; **Snackbar** with Retry on Student Home, Search, and Applications; **Base64 image & Cloudinary document uploads** (replacing Firebase Storage); **Shared foundations** (`SnackbarHelper`, `ToolbarHelper`, `AvatarLoader`, `SkeletonHelper`); **OSMDroid map migration** (`MapPickerActivity`, `JobDetailActivity`, `SearchFragment`); **Notification detail sheet, bold unread, School & Employer Personal Info, job-posting chat filters, Toast-to-Snackbar migration, first-load skeletons, unsaved-changes back guard, `firestore.rules`, and Phase 4 housekeeping**.
> - **Remaining**: External console/account setup (Cloudinary cloud name & unsigned preset in `local.properties`, deploying `firestore.rules` to Firebase Console, and external Cloud Function for `/notifications` + FCM push sending).

---

# Part 1: Already Identified

## Both Sides

- Improve the UI on the chat side. The chatbox should move up when the user is typing.
- The chat button icon should be a **Send** icon, not an **Add** icon.
- Do not use the fullscreen (edge-to-edge) layout as it is now. The top bar ("Student Career Hub" and the notification icon) overlaps the Status Bar, and the same overlap shows on other screens such as job details.
- Support **pull-to-refresh** (drag down to refresh).
- Make card sizes consistent. One card on the employer side is shorter than the others, which looks unprofessional.
- Simplify the sign-in error toast. It currently reads "Sign-in failed: The supplied auth credential is incorrect, malformed or has expired". It should read **"Sign-in failed: Incorrect Email/Password"**.
- Add a **Profile icon** on the top right of the chat top bar to peek at the profile of the person you are chatting with.
- For editable information (such as the profile), add an **Edit button per section**. Fields should not be editable by accidental taps.

## Employer Side

- The **Change Logo** button does not work.
- The **Upload Business Permit** button does not work.

## Student Side

- Add a **Rejected** quick-filter chip on the Applied screen.
- **Course / Program**: provide a full list of programs to pick from, while still allowing free-form entry if a program is not listed.
- **Skills**: provide predefined skills the student can pick from, while still allowing free-form entry.
- **Resume upload**: state which file types are accepted. Uploading currently fails with the toast "Something went wrong. Please try again."
- Let students **upload and edit a profile picture**.
- The chat with an employer shows only the job title/position, not the **employer's name**.

---

# Part 2: Additional Improvements

## Both Sides

### Bugs and wrong icons

- The chat back button uses a **Home icon**. It should be a back arrow.
- The **login screen icons do not match their fields**: the Email field has a person icon and the Password field has a magnifier icon. Use an envelope (email) and a lock (password).
- The "Continue with Google" button uses a generic person icon. Use the official Google logo.
- The default Android toast ("Something went wrong") shows the app's launcher icon. Use a **Snackbar** for errors and confirmations so they look consistent and can carry a Retry action.

### Consistency

- Screen titles are inconsistent. "Explore Opportunities" and "Hello, ..." are bold, while "Messages" and "My Applications" are regular weight. Use one heading style.
- Job cards have an **empty gap** between the title and the salary or status. Fill it with the business name and location, or remove the space.
- The favorite star looks like a flat gray emoji. Use a Material outlined star that fills in when saved.
- Profile avatars are inconsistent: the employer has a circular container and the student has a bare silhouette. Use the same circular avatar component on both.

### Chat

- **Chat header**: show an avatar, the name in bold, and the job title as a smaller subtitle on a second line. Right now it is one long line ("Name · Cook") that gets cut off.
- Add **date separators** (Today, Yesterday), **sent/read indicators**, and auto-scroll to the latest message.
- Add an **empty state** for new conversations ("Say hi to ...").
- In the Messages list, add an avatar and an **unread badge or bold text** for unread conversations.
- Set the keyboard's action key to **Send**.

### Safety and feedback

- Add a **confirmation dialog** to "Log Out" and to the employer "Close" job button. Both are one tap and easy to hit by accident.
- Add **loading skeletons** instead of blank screens while data loads.
- Add friendly **empty states** with an icon and message for Saved jobs, Applied, Messages, and Job Postings.
- Make timestamps and secondary text darker. The light gray on a light background is hard to read.
- Make sure all tap targets are at least **48dp**, and add content descriptions for screen readers.

## Employer Side

- **Stat cards**: make all three the same height, using `weight` or a fixed height, so "Total Applicants" wrapping to two lines does not resize them. This is the card inconsistency noted in Part 1.
- **Verification Status**: the long red text looks like an error. Use a status badge (Unverified, Pending, Verified) with a short helper line instead.
- Add a **Reopen** button on CLOSED postings. Right now they only have Edit.
- **Validate the salary field**: "Unpaid Intern, ₱10/day" is contradictory. Allow "Unpaid" as an option, or set a minimum.
- **Contact Number**: use a phone keyboard, validate the format (for example 09XXXXXXXXX), and show inline errors.
- Show the applicant's name and applied date on each job card, and make the "1 applicant" label tappable so it opens the applicant list directly.
- When rejecting an applicant, offer an optional reason or a template message.

## Student Side

- **Fix the missing employer name** (this is the same issue as in Part 1): on the student side, the Messages list and chat header show no name, only "· Cook". The employer side shows the student's name correctly.
- **Home**: "Find part-time jobs in Camarines Norte" is hardcoded. Make it follow the student's selected location, or add a location picker.
- **Search**: the placeholder is cut off ("Job title, keyword, o..."). Shorten it to "Search jobs". The filter and map icon buttons have no labels, so add tooltips or text.
- **Applied tab**: besides the Rejected filter, add counts on the chips (for example Pending 2), make cards tappable for details, and show the employer name and salary.
- **Schedule Availability**: group chips under small labels (Weekdays, Weekends, Flexible). "Weekdays (Flexible)" overlaps with the MWF/TTh slots, so selecting one should handle or warn about the other.
- **Profile**: the Save Profile button is at the very bottom of a long scroll. Use a sticky Save bar that appears only when there are unsaved changes, and warn before leaving with unsaved changes.
- **Resume**: once uploaded, show the file name, size, and Replace/Remove actions. Fix the awkward text wrapping on "No resume uploaded".
- Add **profile completeness** (for example "Profile 60% complete"), since employers see the resume, skills, and schedule.

---

# Suggested Priority

| Priority | Focus | Items |
|---|---|---|
| 1 | Bugs | Employer name missing in student chat, resume upload error, logo and permit upload, back-button icon, login icons |
| 2 | Layout | Status bar overlap, keyboard handling in chat, card consistency |
| 3 | Usability | Edit buttons per section, pull-to-refresh, predefined skills and courses, confirmation dialogs, Send icon, simpler sign-in error |
| 4 | Polish | Empty states, skeleton loaders, typography, accessibility, profile picture, profile completeness |

---

# Part 3: Where to Make Each Change (from the Codebase Report)

File names below come from the codebase report. Layout file names are not listed in the report, so they are described as "the matching layout". The causes marked "likely" are inferred from the report and the screenshots, and should be confirmed in the code.

## Likely Root Causes of the Bugs

| Bug | Likely cause | Where to look |
|---|---|---|
| Resume upload fails ("Something went wrong"), logo and business permit uploads do nothing | The report notes Firestore `PERMISSION_DENIED` errors in the runtime logs, and Firebase Storage rules or setup may be missing too. Uploads and writes then hang or fail. | Firebase Console (Storage and Firestore rules), `StudentProfileFragment`, `EmployerProfileFragment` |
| Student chat shows no employer name | The chat list and header read the other participant's name from `participantNames{}`. The employer's entry is probably empty because the name is taken from the user record, while the business name is stored in the employer profile as `businessName`. | `ConversationHelper`, `ConversationAdapter`, `ChatActivity`, `Conversation` |
| Top bar overlaps the status bar | The app targets SDK 36, which forces edge-to-edge drawing. The layouts do not apply window insets. | `StudentMainActivity`, `EmployerMainActivity`, `JobDetailActivity`, `ChatActivity`, and their layouts |
| Chat input does not move up with the keyboard | Missing `adjustResize` or insets handling for the keyboard (IME). | `ChatActivity`, the manifest entry for it, and its layout |

## Change Map by File

| Improvement | Files |
|---|---|
| Status bar and edge-to-edge insets | Main activities, detail and chat activities, and layouts. Remove the unused `MainActivity` template (it is not in the manifest). |
| Chat: Send icon, back arrow, header with avatar and subtitle, keyboard handling, date separators, read ticks, empty state | `ChatActivity`, `MessageAdapter`, the chat layouts. `Message.read` already exists for read indicators. |
| Chat: profile peek in the top right | `ChatActivity`. The employer side can reuse `StudentProfileViewActivity`. The student side needs a new view that reads `/employers/{uid}`. |
| Messages list: avatar, unread bold or badge | `ChatListFragment`, `ConversationAdapter`. Unread counts need a field on `Conversation` or a query on `Message.read`. |
| Pull-to-refresh | Add `SwipeRefreshLayout` to `StudentHomeFragment`, `SearchFragment`, `ApplicationsFragment`, `EmployerHomeFragment`, `ChatListFragment`. |
| Consistent card sizes and stat cards | `EmployerHomeFragment` layout, `EmployerJobAdapter`, `JobAdapter`, `ApplicationAdapter` item layouts |
| Sign-in error message | `LoginActivity`. Map Firebase exceptions (invalid credentials, user not found, network) to short messages. |
| Login icons and Google logo | The `LoginActivity` layout |
| Snackbar instead of Toast, confirmation dialogs | All activities and fragments. Start with `StudentProfileFragment` and `EmployerProfileFragment` (Log Out) and `EmployerHomeFragment` (Close job). `AuthHelper.signOut()` stays as is. |
| Per-section Edit buttons, sticky Save bar | `StudentProfileFragment`, `EmployerProfileFragment`, and their layouts |
| Predefined courses and skills | Add lists to `AppConstants` (it already holds categories and schedule tags). Use a dropdown with free text in `StudentProfileFragment`. |
| Profile picture upload | `StudentProfileFragment`. `User.photoUrl` already exists, and Firebase Storage and Glide are already in the project. |
| Resume: accepted file types, file name, Replace/Remove | `StudentProfileFragment`. `Student.resumeUrl` already exists. |
| Applied tab: Rejected chip, counts, tappable cards | `ApplicationsFragment`, `ApplicationAdapter`. `REJECTED` is already a status in `AppConstants`. |
| Schedule availability grouping and overlap warning | `StudentProfileFragment`, `AppConstants` (schedule tags) |
| Profile completeness | `ProfileCompletionUtil` already checks course, year level, and at least one skill. Extend it to return a percentage and include resume and schedule. |
| Employer: Reopen button, salary validation, phone validation, applicant info on cards | `EmployerHomeFragment`, `EmployerJobAdapter`, `CreateJobActivity`, `EditJobActivity`, `EmployerProfileFragment` |
| Employer: reject reason or template message | `ApplicantsActivity`, `StudentProfileViewActivity` |
| Verification status badge | `EmployerProfileFragment`. The `isVerified` and `pendingVerification` fields already give three states (Unverified, Pending, Verified). |
| Home location text and search placeholder | `StudentHomeFragment`, `SearchFragment`. The text is tied to the Daet defaults in `AppConstants`. |

## Things to Fix Before the UI Work

- Resolve the Firestore `PERMISSION_DENIED` errors and the Firebase Console setup listed in the report. Several UI "bugs" (uploads, buttons stuck on spinners) may come from these and not from the UI code.
- The Maps API key is empty and the report mentions a planned move to an open-source map. Hold off on polishing the map screens until that decision is made.

---

# Part 4: New Findings (Latest Screenshots) and Next-Pass Priority

These come from screenshots taken after the Priority 1 and 2 changes were applied. Causes marked "likely" are inferred and should be confirmed in the code or logs.

## Verified as Working

- Home, Jobs, and Profile screens no longer overlap the status bar.
- The Log Out confirmation dialog appears on the employer Profile screen. Check that the student Profile has it too, and style the confirm button as destructive (red) so it differs from Cancel.
- Post Job and Edit Job use a proper back arrow.

## Both Sides

### Secondary screens still overlap the status bar

The insets fix was applied to the main and job detail activities only. These screens still draw the title under the status bar: Notifications, Applicants, Student Profile (employer's view), Post Job, and Edit Job.

- Files: `NotificationsActivity`, `ApplicantsActivity`, `StudentProfileViewActivity`, `CreateJobActivity`, `EditJobActivity`. Check `MapPickerActivity` too.
- Better fix: put the insets handling in one shared toolbar or base activity theme, so new screens do not repeat the bug.

### Back icon is still a Home icon

Notifications, Applicants, and Student Profile still use the Home icon. Use `ic_arrow_back` on every secondary screen, ideally from the same shared toolbar style.

### Notifications screen

- It loads as a blank screen with the generic "Something went wrong" toast. A likely cause is a Firestore permission error or a missing composite index on `/notifications` (for example `userId` plus `createdAt`). Confirm in the logs.
- Add an empty state ("No notifications yet") and an error state with a Retry button.
- Label the overflow menu action (for example "Mark all as read").

### Job cards

- **Salary**: a job is posted at ₱9,696,969,696/day. Set a maximum on the salary field and format amounts with thousands separators.
- **Schedule chips overflow**: a card with every slot selected becomes very tall. Show a summary ("All days") or the first two chips plus "+N more".
- **Category mixed with schedule**: "Other" (the category) sits in the same chip row as the schedule tags. Style the category differently or place it on its own line.
- **Location text**: the card shows a Plus Code ("4X63+WX4 Provincial Capitol, Annex Buil...") that is cut off and crowds the "Just now" timestamp. Show a readable place name, and put the timestamp on its own line.
- **Missing employer name on older jobs**: the Cook job has no employer name, while Caretaker shows "Mirakule Springs". Older jobs were probably saved without `employerName`. This is likely the same root cause as the blank employer name in student chat. Fix the data (backfill `employerName`) and add a fallback that reads `businessName` from `/employers/{employerId}` when the field is empty.
- **Spacing**: the "Recent Jobs" heading sits right against the toolbar. Add top margin.

## Employer Side

### Applicants screen

- **Counters look stale or wrong**: the card shows the "Interview" status with an interview date, but the counters still read Pending 1, Interview 0. "Viewed" also seems to be counted as Pending. Recompute the counts after every status change, or drive them from a snapshot listener.
- **Action buttons change position between states** (Accept/Reject, then Reject/Hire). Keep a fixed layout, with the primary action in the same place.
- **Contrast**: dark text on the green (Accept) and orange (Hire) buttons is hard to read. Use white text on green, and check the orange pair.
- **Missing Message button**: add one next to Profile so the employer can open the chat from the applicant card.
- **Header**: "Caretaker" appears with no label. Use "Applicants for Caretaker".
- **Confirm irreversible actions**: add a confirmation dialog for Reject and Hire.

### Student Profile (employer's view)

- Read-only chips (availability, skills) look like tappable buttons. Use non-clickable chips or plain text.
- Add the student's profile photo, a Message button, and a way to open the resume when one exists.

### Post Job and Edit Job

- Mark required fields and add helper text on the salary field (for example "Per day, in pesos").
- **Schedule overlap**: Edit Job has "Weekdays (Flexible)" selected next to specific slot options. Warn about, or clear, the overlapping choice.
- Add a character counter on the description.
- Confirm that the Post/Save button is reachable without a long scroll. If not, make it sticky at the bottom.

## Next-Pass Priority (after Priority 1 and 2)

| Priority | Focus | Items |
|---|---|---|
| 3 | Finish the layout and icon fixes | Insets on all secondary screens, back arrow everywhere, Notifications error and empty states |
| 3 | Data and validation | Salary maximum and formatting, `employerName` backfill and fallback, Applicants counters, phone and salary validation |
| 3 | Usability | Per-section Edit buttons, pull-to-refresh, predefined courses and skills, Close job and Reject/Hire confirmations, sticky Save bar |
| 4 | Chat | Header with avatar and subtitle, profile peek, date separators, read ticks, empty state |
| 4 | Polish | Snackbar migration, job card cleanup (chips, location, spacing), button contrast, skeleton loaders, accessibility, profile picture, profile completeness |
