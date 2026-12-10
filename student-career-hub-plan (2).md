# Student Career Hub: Map Migration, Upload Fix and UI Plan

Tick items off as you finish them. Phases are ordered so new code is written the right way the first time (Snackbars, insets, back arrow) and nothing gets redone.

---

## Phase 0: Uploads without Firebase Storage (Option B)

**Why:** Cloud Storage for Firebase requires the Blaze plan, so on Spark every upload fails with "Something went wrong". Staying on Spark means dropping `FirebaseStorage`.

- [x] Profile photo and business logo: encode as Base64 and store in Firestore
- [x] Resume and business permit (PDF/DOC/DOCX): upload to Cloudinary (unsigned preset) and store the returned URL
- [x] Remove the leftover `FirebaseStorage` calls and the `firebase-storage` dependency
- [x] Add `com.squareup.okhttp3:okhttp:4.12.0` as its own dependency (keep it when Retrofit is removed in Phase 4)
- [x] Limit file size and show accepted types before uploading

### Small images (profile photo, logo)

Pick with `ActivityResultContracts.PickVisualMedia` (no storage permission needed), then shrink, compress and store the string in a `photoBase64` field.

```java
public final class ImageEncodingUtil {
    private static final int MAX_IMAGE_SIDE_PIXELS = 256;
    private static final int JPEG_QUALITY_PERCENT = 70;

    public static String encodeImageToBase64(ContentResolver contentResolver, Uri imageUri) throws IOException {
        BitmapFactory.Options imageBoundsOptions = new BitmapFactory.Options();
        imageBoundsOptions.inJustDecodeBounds = true;
        try (InputStream boundsInputStream = contentResolver.openInputStream(imageUri)) {
            BitmapFactory.decodeStream(boundsInputStream, null, imageBoundsOptions);
        }

        int downsampleFactor = 1;
        while (imageBoundsOptions.outWidth / (downsampleFactor * 2) >= MAX_IMAGE_SIDE_PIXELS
                && imageBoundsOptions.outHeight / (downsampleFactor * 2) >= MAX_IMAGE_SIDE_PIXELS) {
            downsampleFactor *= 2;
        }

        BitmapFactory.Options imageDecodeOptions = new BitmapFactory.Options();
        imageDecodeOptions.inSampleSize = downsampleFactor;
        Bitmap decodedBitmap;
        try (InputStream imageInputStream = contentResolver.openInputStream(imageUri)) {
            decodedBitmap = BitmapFactory.decodeStream(imageInputStream, null, imageDecodeOptions);
        }

        float scaleFactor = Math.min(1f,
                (float) MAX_IMAGE_SIDE_PIXELS / Math.max(decodedBitmap.getWidth(), decodedBitmap.getHeight()));
        Bitmap scaledBitmap = Bitmap.createScaledBitmap(decodedBitmap,
                Math.round(decodedBitmap.getWidth() * scaleFactor),
                Math.round(decodedBitmap.getHeight() * scaleFactor), true);

        ByteArrayOutputStream compressedImageStream = new ByteArrayOutputStream();
        scaledBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY_PERCENT, compressedImageStream);
        return Base64.encodeToString(compressedImageStream.toByteArray(), Base64.NO_WRAP);
    }
}
```

Display with Glide:

```java
byte[] profileImageBytes = Base64.decode(user.getPhotoBase64(), Base64.DEFAULT);
Glide.with(profileImageView).load(profileImageBytes).circleCrop().into(profileImageView);
```

Notes:
- A 256 px JPEG is typically tens of KB, far below Firestore's 1 MiB document limit.
- If camera photos come out sideways, apply the EXIF rotation before scaling.

### PDFs and documents (Cloudinary)

1. Create a free Cloudinary account and an **unsigned upload preset**.
2. In Settings → Security, check that delivery of PDF files is allowed (new accounts may block it, which makes links fail).
3. Add `com.squareup.okhttp3:okhttp:4.12.0` as its own dependency. Do not rely on Retrofit to bring it in: Retrofit 2.9.0 pulls OkHttp 3.14.9, where the `RequestBody.create(bytes, mediaType)` call below does not compile, and Retrofit is removed in Phase 4. Upload on a background thread.

```java
private static final String CLOUD_NAME = "your_cloud_name";
private static final String UNSIGNED_UPLOAD_PRESET = "your_unsigned_preset";
private static final int MAX_DOCUMENT_BYTES = 5 * 1024 * 1024; // adjust to taste
private final OkHttpClient httpClient = new OkHttpClient();

public String uploadDocument(ContentResolver contentResolver, Uri documentUri, String documentFileName)
        throws IOException, JSONException {
    ByteArrayOutputStream documentBytesStream = new ByteArrayOutputStream();
    try (InputStream documentInputStream = contentResolver.openInputStream(documentUri)) {
        byte[] readBuffer = new byte[8192];
        int bytesRead;
        while ((bytesRead = documentInputStream.read(readBuffer)) != -1) {
            documentBytesStream.write(readBuffer, 0, bytesRead);
            if (documentBytesStream.size() > MAX_DOCUMENT_BYTES) {
                throw new IOException("File is too large");
            }
        }
    }

    String documentMimeType = contentResolver.getType(documentUri);
    if (documentMimeType == null) {
        documentMimeType = "application/octet-stream";
    }

    RequestBody uploadRequestBody = new MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("upload_preset", UNSIGNED_UPLOAD_PRESET)
            .addFormDataPart("file", documentFileName, RequestBody.create(
                    documentBytesStream.toByteArray(),
                    MediaType.parse(documentMimeType)))
            .build();

    Request uploadRequest = new Request.Builder()
            .url("https://api.cloudinary.com/v1_1/" + CLOUD_NAME + "/auto/upload")
            .post(uploadRequestBody)
            .build();

    try (Response uploadResponse = httpClient.newCall(uploadRequest).execute()) {
        if (!uploadResponse.isSuccessful()) {
            throw new IOException("Upload failed with code " + uploadResponse.code());
        }
        return new JSONObject(uploadResponse.body().string()).getString("secure_url");
    }
}
```

Save the returned `secure_url` in `resumeUrl` or the permit field. Note that anyone with the link can open the file, which is fine for a school project but worth documenting.

---

## Phase 0.5: Shared foundations (before touching any other screen)

**Why:** Phases 1 and 2 add or rework many screens. Build these once so no new code uses Toasts, repeats the insets fix, or reimplements avatars.

- [x] **Snackbar helper**: one small class (view, message, optional retry action). All new code uses it
- [x] **Base toolbar / theme**: status-bar insets and the `ic_arrow_back` back arrow in one shared style. Replace the per-screen `fitsSystemWindows` fixes on `NotificationsActivity`, `ApplicantsActivity`, `StudentProfileViewActivity`, `CreateJobActivity`, `EditJobActivity`, `MapPickerActivity`, `ChatActivity` and `JobDetailActivity` with it
- [x] **One circular avatar component** for student and employer profiles, chat header, conversation list and applicant views. It loads from `photoBase64` (Glide snippet in Phase 0) and shows a placeholder when empty
- [x] Keep Base64 images only in the `/users` and `/employers` documents. Do not copy them into `jobs`, `conversations` or `applications`, or list reads get heavy

---

## Phase 1: Map migration to OSMDroid

OSMDroid needs no API key and is the easier of the two open-source options (MapLibre needs a style URL and GeoJSON layers).

### Checklist

| Done | Step | Files | Notes |
|---|---|---|---|
| [x] | Swap dependency | `app/build.gradle`, `libs.versions.toml` | Add `org.osmdroid:osmdroid-android:6.1.20`, remove `play-services-maps`, keep `play-services-auth` |
| [x] | Remove the Maps key | `app/build.gradle`, `AndroidManifest.xml`, `local.properties` | Delete `MAPS_API_KEY` and the `com.google.android.geo.API_KEY` meta-data |
| [x] | Permissions | `AndroidManifest.xml` | `INTERNET` and `ACCESS_NETWORK_STATE` |
| [x] | Configure OSMDroid once | New `Application` class, registered in the manifest | Set the user agent here |
| [x] | Map defaults | `AppConstants` | Keep the Daet center (14.1122, 122.9553) and the 25 km radius; add default zoom constants |
| [x] | Location picker | `MapPickerActivity` + layout | Tap listener with one marker, returns latitude and longitude as before |
| [x] | Mini-map | `JobDetailActivity` + layout | Non-interactive preview with one marker (touches blocked so it cannot be dragged) |
| [x] | Nearby jobs map | `SearchFragment` + layout | Replace `SupportMapFragment`; markers open `JobDetailActivity` |
| [x] | Lifecycle | All three screens | Forward `onResume` and `onPause`; call `onDetach` in the fragment's `onDestroyView` |
| [x] | Cleanup | Whole project | Remove `GoogleMap`, `LatLng`, `OnMapReadyCallback`, `SupportMapFragment`, `BitmapDescriptor`; use `GeoPoint` |

### Configure once (Application class or before inflating a map screen)

```java
Configuration.getInstance().load(
        getApplicationContext(),
        PreferenceManager.getDefaultSharedPreferences(getApplicationContext()));
Configuration.getInstance().setUserAgentValue(BuildConfig.APPLICATION_ID);
```

OSM's tile servers block requests that don't identify the app, so the user agent is required.

### Layout

```xml
<org.osmdroid.views.MapView
    android:id="@+id/mapView"
    android:layout_width="match_parent"
    android:layout_height="match_parent" />
```

### Location picker (`MapPickerActivity`)

```java
MapView mapView = binding.mapView;
mapView.setTileSource(TileSourceFactory.MAPNIK);
mapView.setMultiTouchControls(true);

GeoPoint daetGeoPoint = new GeoPoint(14.1122, 122.9553);
mapView.getController().setZoom(15.0);
mapView.getController().setCenter(daetGeoPoint);

Marker selectedLocationMarker = new Marker(mapView);
selectedLocationMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);

MapEventsReceiver mapTapReceiver = new MapEventsReceiver() {
    @Override
    public boolean singleTapConfirmedHelper(GeoPoint tappedGeoPoint) {
        selectedLocationMarker.setPosition(tappedGeoPoint);
        if (!mapView.getOverlays().contains(selectedLocationMarker)) {
            mapView.getOverlays().add(selectedLocationMarker);
        }
        mapView.invalidate();
        selectedLatitude = tappedGeoPoint.getLatitude();
        selectedLongitude = tappedGeoPoint.getLongitude();
        return true;
    }

    @Override
    public boolean longPressHelper(GeoPoint pressedGeoPoint) {
        return false;
    }
};
mapView.getOverlays().add(new MapEventsOverlay(mapTapReceiver));
```

Return `selectedLatitude` and `selectedLongitude` in the result Intent as you do now. Firestore fields stay unchanged.

### Job detail mini-map (`JobDetailActivity`)

```java
GeoPoint jobGeoPoint = new GeoPoint(job.getLatitude(), job.getLongitude());

mapView.setTileSource(TileSourceFactory.MAPNIK);
mapView.setMultiTouchControls(false);
mapView.setOnTouchListener((touchedView, motionEvent) -> true); // fully static: blocks drag and zoom
mapView.getController().setZoom(16.0);
mapView.getController().setCenter(jobGeoPoint);

Marker jobMarker = new Marker(mapView);
jobMarker.setPosition(jobGeoPoint);
jobMarker.setTitle(job.getTitle());
mapView.getOverlays().add(jobMarker);
```

### Nearby jobs map (`SearchFragment`)

```java
private void showJobsOnMap(List<Job> nearbyJobList) {
    mapView.getOverlays().clear();

    for (Job job : nearbyJobList) {
        Marker jobMarker = new Marker(mapView);
        jobMarker.setPosition(new GeoPoint(job.getLatitude(), job.getLongitude()));
        jobMarker.setTitle(job.getTitle());
        jobMarker.setSnippet(job.getEmployerName());
        jobMarker.setOnMarkerClickListener((clickedMarker, clickedMapView) -> {
            Intent jobDetailIntent = new Intent(requireContext(), JobDetailActivity.class);
            jobDetailIntent.putExtra("jobId", job.getId());
            startActivity(jobDetailIntent);
            return true;
        });
        mapView.getOverlays().add(jobMarker);
    }
    mapView.invalidate();
}
```

The existing distance filter and 25 km radius logic does not change, since it works on coordinates.

### Lifecycle (required)

```java
@Override
public void onResume() {
    super.onResume();
    mapView.onResume();
}

@Override
public void onPause() {
    super.onPause();
    mapView.onPause();
}
```

In a Fragment, also call `mapView.onDetach()` in `onDestroyView()`.

### UI items to finish while editing the map screens

- [x] Shorten the Search placeholder to "Search jobs"
- [x] Add tooltips or labels to the filter and map toggle buttons
- [x] Add an empty state to the nearby map ("No jobs within 25 km")
- [x] Use the Phase 0.5 Snackbar helper (not Toasts) for location errors
- [x] Confirm the map toggle respects the distance filter and the Daet fallback

### Offline map of Camarines Norte (optional, after the base migration works)

- [ ] **Step 1:** rely on OSMDroid's automatic tile cache (areas already viewed stay available offline, no extra work)
- [ ] **Step 2 (only if needed):** pre-package tiles for the province (zoom levels about 8 to 15) as an `.mbtiles`, `.sqlite` or `.zip` archive, and load it as an archive tile source
  - Bundle it in the app assets and copy it to the osmdroid folder on first launch, or download it from your own storage on first use
  - OSM's tile usage policy prohibits bulk downloading from its public servers. Generate the archive from a source that allows it (for example a Philippines extract rendered with a tile tool) instead
  - Check the file size after generating it. The highest zoom level drives the size
- [ ] Job markers come from Firestore, which keeps data the user has already loaded cached on Android, so markers should mostly appear offline too

---

## Phase 1b: Notification sound and push (before Phase 2)

**Why:** The Notifications tab updates, so `/notifications` documents are being written, but no sound plays. The code that writes them is not in the repo (no `functions/` directory), so the push side cannot be checked from here.

- [ ] Put the code that writes `/notifications` documents into the repo (`functions/` if it is a Cloud Function, or the client class if it is written from the app), so it can be read and changed
- [x] **Android 13+ permission:** declare `POST_NOTIFICATIONS` in the manifest and request it at runtime (for example after login). Also check Settings → Apps → Student Career Hub → Notifications on the test device
- [x] **Token:** call `NotificationHelper.syncFcmToken()` after every successful login and registration, not only in `SplashActivity`, and in `onNewToken`. Confirm `/users/{uid}.fcmToken` is filled in Firestore Console
- [ ] **Sender:** confirm the code that writes the document also sends an FCM message to that token. Note whether the payload is `notification` or data-only: data-only needs `FCMService.onMessageReceived` to build and show the notification
- [x] **Channels:** create them at app start with `IMPORTANCE_HIGH` (or default) and sound on, and set the `default_notification_channel_id` meta-data in the manifest. A channel's sound and importance are locked after first creation, so changing them needs a new channel ID or an uninstall and reinstall
- [ ] Test with the app in the foreground, in the background, and closed, by changing an application status each time

---

## Phase 2: Feature changes

### Student notifications

- [x] Tapping a notification opens a detail view (a bottom sheet is simplest) and marks that notification read at that moment. "Mark all as read" stays
- [x] Detail shows: job title, business name, the stage with a clear sentence per stage (including the interview date), time, and buttons "View job" and "Message employer"
- [x] Show the business address only when the employer is verified; otherwise show the general location or nothing
- [x] Verify the notification `data{}` map carries `jobId`, `employerId`, `businessName` and the location text so the detail needs no extra reads. Add whatever is missing in the code that writes the document (see Phase 1b). Fall back to reading `/employers/{employerId}` for older notifications
- [x] Change the list text to "Your application to <Job> at <Business> is now <Stage>"
- [x] Add `SwipeRefreshLayout` to `NotificationsActivity`
- [x] Style unread items in bold

### Student Academic Information

- [x] Fix Year Level being stuck: when text is set in code, an `AutoCompleteTextView` filters its list to that one item. Pre-fill with `yearLevelDropdown.setText(savedYearLevel, false)` (the `false` skips filtering). Also check that the field isn't left disabled by the per-section Edit toggle
- [x] Add a **School** field to the `Student` model: a dropdown from a list in `AppConstants` plus "Other (type your own)"
- [x] Include School in profile completeness and in the employer's view of the student profile

### Employer Personal Information

- [x] Add a Personal Information section above Business Information: full name and role (Owner, Manager, HR, Staff, Other)
- [x] Give it its own Edit button, sharing the sticky Save bar
- [x] Use it in the student's chat header and notifications, for example "Business Name · Maria (HR)"

### Employer Messages grouped by job posting

- [x] Add filter chips at the top of the chat list: "All" plus one chip per job posting (optionally section headers per job)
- [x] Verify in `ConversationHelper` that conversations are already keyed to the `(studentId, employerId, jobId)` triple and store `jobId` and `jobTitle` (the codebase report says they do). If so, no change is needed. If not, include `jobId` in the conversation ID so a student applying to two jobs gets two threads
- [x] Filter on the client side by `jobId` instead of adding it to the Firestore query, to avoid needing another composite index

---

## Phase 2b: Consistency polish

- [x] **Toast to Snackbar** on `NotificationsActivity`, `ApplicantsActivity`, `StudentProfileViewActivity`, `CreateJobActivity`, `EditJobActivity`, `ChatActivity`, `JobDetailActivity`, `LoginActivity`, `RegisterActivity`. Use the shared helper from Phase 0.5. Student Home, Search and Applications already use Snackbars
- [x] **Skeleton loaders** (shimmer) on Student Home, Search, Applications, Employer Home and the Chat List. Show them only on first load, since pull-to-refresh already exists

---

## Phase 3: Verify these (not listed as done)

Check each in the app and fix whatever is missing. (The shared toolbar/insets style and the shared avatar component moved to Phase 0.5.)

- [x] Consistent screen title style (bold vs regular weight)
- [x] Applied tab: tappable cards showing employer name and salary
- [x] Employer job cards: applicant name and date, with the "1 applicant" label opening the applicant list
- [x] Warning before leaving a profile with unsaved changes
- [ ] Backfill missing `employerName` on older jobs in Firestore (the code fallback is done, but the data may still be empty)

---

## Pre-release gate: security (before any demo or release)

- [ ] Tighten the Firestore rules (currently any signed-in user can read and write everything): chats readable only by their participants, applications only by the student and employer involved, notifications readable and updatable only by their `userId`, user and employer profiles writable only by their owner
- [ ] If notifications are written client-side (Phase 1b), allow creating `/notifications` documents for signed-in users while keeping read and update limited to `userId`
- [ ] Resumes and business permits sit at public Cloudinary URLs, and anyone with the cloud name and unsigned preset can upload to your account. Limit the preset's allowed formats and folder in Cloudinary settings, and document this for the school project

---

## Phase 4: Housekeeping

- [x] Delete the unused `MainActivity` template and its layout
- [x] Remove the unused Retrofit (`retrofit`, `converter-gson`) and ViewModel dependencies, or start using them. Keep the explicit `okhttp` dependency from Phase 0
- [x] Turn on `minifyEnabled` for release and test the build (ProGuard rules already exist)
- [x] Replace the template tests with a few real ones, for example `ProfileCompletionUtil` and the salary validation

---

## Why this order

1. Phase 0 removes the upload blocker first, since several screens depend on it.
2. Phase 0.5 builds the Snackbar helper, base toolbar and avatar component before any screen is touched, so later code never uses Toasts or repeats the insets and back-arrow bugs.
3. Phases 1 and 1b (map screens, notification sound and push) come before Phase 2, which reuses those screens and builds on the notification code.
4. Skeleton loaders go last because they depend on the screens and data being stable.
5. The security gate runs before any demo or release, and Phase 4 housekeeping follows.
