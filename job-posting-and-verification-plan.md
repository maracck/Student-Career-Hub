# Student Career Hub: Job Posting, Address and Verification Plan

A second plan that sits next to the main plan (student-career-hub-plan.md). It covers six changes:

1. Structured job description (Job Overview, Responsibilities, Requirements)
2. Business address split into Barangay, Town/City, Province
3. Verification flow with locking and re-approval, plus the admin screens that review it
4. A redesigned "Account created successfully" screen
5. Vector icons instead of emojis (Sign in, Sign up, and the rest of the app)
6. A draggable, zoomable map in Job Details, plus the divided employer address in Location

## How this connects to the main plan

- The map change (item 6) builds on **Phase 1 (OSMDroid)** of the main plan. It replaces the "non-interactive mini-map" mentioned there.
- The permit upload in the verification flow uses the **Phase 0 (Cloudinary)** upload path.
- The Employer Personal Information section from the main plan feeds the verification fields below.

## Suggested order

1. Icons and the success screen (cheap, independent, visible quickly)
2. Employer data model plus the split address (foundation for the rest)
3. Verification flow, admin screens and Firestore rules (depends on step 2)
4. Structured job description in Post Job, Edit Job and Job Details (independent)
5. Job Details map and Location section (depends on OSMDroid and step 2)

---

## Decisions to confirm before coding

| # | Question | Suggested default |
|---|---|---|
| 1 | Which employer fields lock during review? | Business name, all address parts, business permit, contact person name and role |
| 2 | Can an employer withdraw a pending application to edit again? | Yes, with a "Withdraw application" button |
| 3 | What happens to an employer's jobs when they drop to unverified? | Jobs stay visible; only the Verified badge disappears |
| 4 | How is "admin" defined? | **Decided:** an account is an admin when the `role` field in its users document is changed to `admin` by hand in the Firebase Console. Confirm the exact field name and the values you use for students and employers (this plan assumes `role`, `student`, `employer`) |
| 5 | What happens to employers who are verified today but have no split address? | Keep them verified, show a banner asking them to update their address |
| 6 | Are the extra optional job sections wanted (Schedule, Benefits)? | Optional; leave out for now |

---

## 1. Structured job description

### Goal

Replace the single description box in Post Job with three clear sections, shown the same way in Job Details.

### Data model (job document)

| Field | Type | Notes |
|---|---|---|
| `overview` | String | Required, short summary (suggested 50 to 500 characters) |
| `responsibilities` | List of String | Required, at least 1 item, suggested maximum 10 |
| `requirements` | List of String | Required, at least 1 item, suggested maximum 10 |
| `description` | String | Legacy field, kept for old jobs |

### Checklist

- [ ] Add the three fields to the `Job` model and the Firestore mapping
- [ ] Post Job screen: three labeled sections with helper text and character counters (`TextInputLayout` counter)
- [ ] Input style for the two lists: one multiline field where **each line becomes one item** (simplest; split on new lines and trim blanks on save). A later upgrade is a row-per-item editor with an "Add item" button and a delete icon
- [ ] Validation: overview length, at least one responsibility and one requirement, maximum items, trim empty lines
- [ ] Edit Job screen: pre-fill from the new fields; for an old job with only `description`, put the old text in Overview
- [ ] Job Details screen: show Job Overview, Responsibilities and Requirements as separate sections with headings; render list items as bullets (use a `BulletSpan` or a small dot drawable, not an emoji character)
- [ ] Fallback for old jobs: if `overview` is empty, show the legacy `description` in a single "About this job" section
- [ ] Search: include `overview` in keyword matching
- [ ] Employer Job Postings card: keep showing the title and short text, using `overview` first, then `description`

### Splitting lines into a list (example)

```java
private List<String> splitLinesIntoItems(String multilineText) {
    List<String> itemList = new ArrayList<>();
    for (String line : multilineText.split("\\R")) {
        String trimmedLine = line.trim();
        if (!trimmedLine.isEmpty()) {
            itemList.add(trimmedLine);
        }
    }
    return itemList;
}
```

### Test

- [ ] Post a job with all three sections, then open it as a student
- [ ] Open an old job that only has `description`
- [ ] Edit a job and confirm the items come back one per line

---

## 2. Business address: Barangay, Town/City, Province

### Data model (employer document)

| Field | Type | Notes |
|---|---|---|
| `addressStreet` | String | Optional street, building or landmark |
| `addressBarangay` | String | Required |
| `addressCity` | String | Town or city, required |
| `addressProvince` | String | Required |
| `fullAddress` | String | Built from the parts for display and search |
| `address` | String | Legacy field, kept for old employers |

### Checklist

- [ ] Add the fields to the `Employer` model
- [ ] Business Information screen: replace the single address field with dependent dropdowns (Province, then Town/City, then Barangay) plus the optional street line
- [ ] Data source: the Philippine Standard Geographic Code (PSGC) published by the Philippine Statistics Authority. Bundle a JSON file in `assets/` for the provinces you support, starting with Camarines Norte. Check the data against the current official list before shipping
- [ ] Give the dropdowns a fallback to typing a value if a barangay is missing from the list
- [ ] Build `fullAddress` on save (street, barangay, town/city, province)
- [ ] Keep the existing map pin (latitude and longitude) as the exact location; the dropdowns describe the address, the pin describes the point
- [ ] Use `setText(value, false)` when pre-filling the dropdowns so they don't filter to a single item
- [ ] Existing employers: show a banner "Update your address" and keep the legacy `address` until they do

### Test

- [ ] Choose Province, then Town/City, then Barangay; changing the Town/City must reset the Barangay
- [ ] Save, close the app, reopen, and confirm the values come back
- [ ] Open an employer that only has the legacy address

---

## 3. Verification flow with locking and re-approval

### Status values

Add a `verificationStatus` string to the employer document. Keep the existing verified boolean in sync for older code.

| Status | Meaning | Can the employer edit locked fields? |
|---|---|---|
| `UNVERIFIED` | Never applied, withdrew, or edited after approval | Yes |
| `PENDING` | Applied and waiting for an admin | No (locked) |
| `VERIFIED` | Approved by an admin | Yes, but saving a change moves the status to `UNVERIFIED` |
| `REJECTED` | Admin rejected, with a reason | Yes, then they can apply again |

Add `rejectionReason`, `verifiedAt` and `reviewedBy` fields for the admin side.

### Employer screen

- [ ] Status banner at the top of Business Information with a status chip (Unverified, Pending review, Verified, Rejected) and the rejection reason when there is one
- [ ] "Apply for verification" button, enabled only when every locked field is filled in
- [ ] While `PENDING`: locked fields are disabled with a lock icon and a short explanation ("Your information is locked while an admin reviews it"), plus a "Withdraw application" button
- [ ] While `VERIFIED`: editing a locked field shows a confirmation dialog ("Changing this will remove your Verified status until an admin approves it again. Continue?"); on save, set `UNVERIFIED` and clear the verified flag
- [ ] After a reset, the employer presses "Apply for verification" again
- [ ] Send the employer a notification when the admin approves or rejects

### Admin side

The admin screens, routing and review actions are in section 3b below.

### Student-facing effects

- [ ] Verified badge appears only for `VERIFIED` employers
- [ ] Notification detail shows the business address only for verified employers (as planned in the main plan)
- [ ] Job Details always shows the divided address, with the badge next to it when verified

### Firestore rules (sketch; the client lock alone is not enough)

Employers must not be able to set their own status to `VERIFIED`, and locked fields must not change while `PENDING`. The `isAdmin()` check reads the `role` field of the signed-in user's document (adjust the field name if yours differs). Test the rules in the Rules Playground.

```
function isAdmin() {
  return get(/databases/$(database)/documents/users/$(request.auth.uid)).data.get('role', '') == 'admin';
}

function lockedFieldsChanged() {
  return request.resource.data.diff(resource.data).affectedKeys().hasAny([
    'businessName', 'addressStreet', 'addressBarangay', 'addressCity',
    'addressProvince', 'permitUrl', 'contactPersonName', 'contactPersonRole'
  ]);
}

function employerUpdateAllowed() {
  let oldStatus = resource.data.get('verificationStatus', 'UNVERIFIED');
  let newStatus = request.resource.data.get('verificationStatus', 'UNVERIFIED');
  return (oldStatus == newStatus
            && (oldStatus in ['UNVERIFIED', 'REJECTED'] || !lockedFieldsChanged()))
      || (oldStatus != newStatus && newStatus in ['UNVERIFIED', 'PENDING']);
}

match /employers/{employerId} {
  allow read: if request.auth != null;
  allow create: if request.auth.uid == employerId;
  allow update: if isAdmin()
                || (request.auth.uid == employerId && employerUpdateAllowed());
}
```

What the sketch enforces:

- An employer can move to `PENDING` or `UNVERIFIED` but never to `VERIFIED` or `REJECTED` (only an admin can)
- While `PENDING` or `VERIFIED`, locked fields cannot change unless the status changes in the same write
- The field names must match your real field names

### Protect the `role` field (required)

Your current rules let any signed-in user write any document. With a manual `role` toggle, that means any user could simply set their own `role` to `admin`. Close this before the admin screens go live. Console edits bypass the rules, so you can still promote accounts by hand.

```
match /users/{userId} {
  allow read: if request.auth != null;
  allow create: if request.auth.uid == userId
                && request.resource.data.role in ['student', 'employer'];
  allow update: if request.auth.uid == userId
                && request.resource.data.get('role', '') == resource.data.get('role', '');
}
```

- Sign up must only offer Student and Employer; the app never creates an admin
- Adjust the `role` values to the ones your app really stores
- The `isAdmin()` function reads one extra document per rule check, which is fine at this scale

### Migration

- [ ] Backfill `verificationStatus` for existing employers: `VERIFIED` where the old verified flag is true, otherwise `UNVERIFIED`
- [ ] Do this before publishing the rules above, or old documents will be denied

### Test

- [ ] Apply, then try to edit a locked field (blocked in the app and by the rules)
- [ ] Withdraw, edit, apply again
- [ ] Verified employer edits the address and drops to unverified
- [ ] Try to set `VERIFIED` from the employer account (must be denied)
- [ ] Admin approves and rejects, and the employer receives the notification

---

## 3b. Admin side UI

### Admin accounts

- An admin is a users document whose `role` is `admin`, set manually in the Firebase Console. The app never creates admins
- To make one: register a normal account, open Firestore, users, that account's document, change `role` to `admin`, then sign out and sign in again so the app re-reads it
- Keep the number of admin accounts small
- Protect the field with the users rules above

### Routing

- [ ] After sign-in, and in `SplashActivity` for returning users, read `role`: student goes to the student home, employer to the employer home, admin to `AdminMainActivity`
- [ ] Admin screens never show the student or employer navigation, and student or employer accounts can't open the admin screens (check the role in each admin activity too, not only at sign-in)

### Screens

Use a bottom navigation with three tabs (Dashboard, Verifications, Account), the shared toolbar and theme, vector icons, Snackbars, skeleton loaders and empty states (for example "No pending applications").

| Screen | Contents |
|---|---|
| Dashboard | Counts for Pending, Verified, Rejected and total employers; a shortcut to the oldest pending application; tapping a count opens the filtered list |
| Verifications list | Filter chips: Pending (default), Verified, Rejected, All; search by business name; each row shows business name, town/city and province, submitted date and a status chip; pull-to-refresh |
| Review detail | Business name, divided address, contact person name and role, business permit (opens the stored link), a read-only map with the pin, submitted date and previous decisions; Approve and Reject buttons |
| Reject dialog | A required reason: preset chips (for example "Permit unreadable", "Address does not match", "Business name does not match permit", "Incomplete information") plus an optional note; confirm button |
| Account | Name, an "Admin" label and Sign out |

Optional later: a "Revoke verification" action on a verified employer (sets `UNVERIFIED` with a reason).

### Data and behavior

- [ ] Add `verificationSubmittedAt` to the employer document, set when the employer applies
- [ ] Approve writes `verificationStatus = VERIFIED`, `verifiedAt` and `reviewedBy`. Reject writes `REJECTED`, `reviewedAt`, `reviewedBy` and `rejectionReason`
- [ ] Do both inside a Firestore transaction that re-reads the employer and confirms the status is still `PENDING`, because the employer may have withdrawn in the meantime. If it changed, show a Snackbar and refresh the list
- [ ] Write a history entry for every decision under `/employers/{employerId}/verificationHistory/{entryId}` with status, admin id, reason, time and a copy of the locked fields at that moment
- [ ] Write a notification document for the employer on approve or reject (there are no Cloud Functions in the repo, so the admin app writes it)
- [ ] The pending list query (`verificationStatus == PENDING`, ordered by `verificationSubmittedAt`) needs a composite index. Logcat prints a creation link the first time it fails

History rules (admins write, the employer and admins read):

```
match /employers/{employerId}/verificationHistory/{entryId} {
  allow read: if isAdmin() || request.auth.uid == employerId;
  allow create: if isAdmin();
}
```

### Test

- [ ] Promote a test account in the Console, sign in, and land on the admin screens
- [ ] A student and an employer account cannot reach the admin screens, and cannot change their own `role` from the app
- [ ] Employer applies, then the admin sees it in Pending with the right address and permit
- [ ] Approve: the employer sees Verified and gets a notification
- [ ] Reject with a reason: the employer sees the reason and can edit and apply again
- [ ] Employer withdraws while the admin has the detail open; approving shows the "status changed" message and writes nothing
- [ ] Empty states and pull-to-refresh on each list

---

## 4. "Account created successfully" redesign

### Problems to fix

The current confirmation feels unfinished and has no clear next step. The new version should explain what happens next and lead the person there.

### Design spec

- [ ] Replace the current message with a dedicated full-screen `AccountCreatedActivity` (or fragment) that receives the role as an extra
- [ ] Centered success mark: a vector check-in-circle, drawn in with an `AnimatedVectorDrawable` (path trimming, about 400 ms, skipped when the system animations are turned off)
- [ ] Heading, short supporting line, one primary button, one secondary text button
- [ ] No emojis anywhere; use theme colors, Material 3 typography and the app's standard spacing
- [ ] System back button leaves the screen cleanly and does not return to the registration form
- [ ] Accessibility: content description on the icon, and the heading announced as a heading

### Suggested copy

| | Student | Employer |
|---|---|---|
| Heading | You're all set | Your account is ready |
| Supporting text | Complete your profile so employers can find you. | Add your business details and apply for verification to build trust with students. |
| Primary button | Set up my profile | Set up my business |
| Secondary button | Skip for now | Skip for now |

### Test

- [ ] Register as a student and as an employer; each sees the right copy and the right destination
- [ ] Rotate the screen and press back
- [ ] Turn off system animations and check that it still looks complete

---

## 5. Vector icons instead of emojis

### Checklist

- [ ] Search the project for emoji characters. In Android Studio use Find in Files (Ctrl+Shift+F), turn on Regex, and search `[\x{1F300}-\x{1FAFF}\x{2600}-\x{27BF}]` across `res/` and the Java sources, including `strings.xml`
- [ ] Add icons through New, Vector Asset, using one family and style (all outlined, or all filled) at 24dp
- [ ] Sign in and Sign up: email, password, person, phone, business, school and role icons as vector drawables
- [ ] Use `app:startIconDrawable` on `TextInputLayout`, and `app:endIconMode="password_toggle"` for password visibility
- [ ] Role selection cards (Student / Employer): vector icons
- [ ] "Continue with Google" button: use the official Google "G" logo asset and follow Google's branding rules, not an emoji or a custom drawing
- [ ] Tint icons through theme attributes (for example `?attr/colorOnSurfaceVariant`), not hard-coded colors, so dark mode works
- [ ] Add content descriptions for tappable icons, and mark purely decorative ones `importantForAccessibility="no"`
- [ ] Replace any emoji left in toasts, Snackbars, empty states and notification text

---

## 6. Job Details map and Location section

### Map behavior

The mini-map becomes interactive so students can drag and zoom it.

- [ ] Turn on multi-touch controls and zoom buttons in the Job Details `MapView`
- [ ] Fix the scroll conflict: a map inside a scrolling page makes the page scroll instead of the map. Tell the parent not to intercept touches while the finger is on the map
- [ ] Add an "Expand" button that opens a full-screen map for the job
- [ ] Add a "Get directions" button that opens the phone's maps app
- [ ] Keep the marker with the job or business title

```java
mapView.setMultiTouchControls(true);
mapView.getZoomController().setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT);

mapView.setOnTouchListener((touchedMapView, motionEvent) -> {
    switch (motionEvent.getAction()) {
        case MotionEvent.ACTION_DOWN:
        case MotionEvent.ACTION_MOVE:
            touchedMapView.getParent().requestDisallowInterceptTouchEvent(true);
            break;
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
            touchedMapView.getParent().requestDisallowInterceptTouchEvent(false);
            break;
    }
    return false; // let the map still handle the touch
});
```

Directions button:

```java
Uri jobLocationUri = Uri.parse("geo:" + job.getLatitude() + "," + job.getLongitude()
        + "?q=" + job.getLatitude() + "," + job.getLongitude()
        + "(" + Uri.encode(job.getTitle()) + ")");
startActivity(new Intent(Intent.ACTION_VIEW, jobLocationUri));
```

### Location section (below the map)

- [ ] Show the divided address as labeled rows: Barangay, Town/City, Province, plus Street/Landmark when present, with a location vector icon
- [ ] Read the employer document when opening Job Details so the address is always current. For an old employer without the split fields, show the legacy `address`
- [ ] Show the Verified badge next to the business name when the status is `VERIFIED`
- [ ] Use Snackbars, not Toasts, for map or location errors

### Test

- [ ] Drag and pinch-zoom the map inside the scrolling page
- [ ] Open the expanded map and return
- [ ] "Get directions" opens a maps app
- [ ] A job whose employer has only the legacy address still shows a Location section

---

## Final regression pass

- [ ] Register, sign in and sign out as a student and as an employer
- [ ] Post a job with the new sections and view it as a student
- [ ] Full verification cycle: apply, locked, approved, edit, back to unverified, apply again
- [ ] Admin: sign in, review a pending employer, approve and reject, sign out
- [ ] Dark mode on the success screen, Sign in, Sign up and the admin screens
- [ ] Old data: an old job, a legacy-address employer and a legacy verified employer all still display correctly
