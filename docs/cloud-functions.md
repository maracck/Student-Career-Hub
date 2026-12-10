# Cloud Functions Required for StudentCareerHub

These Firebase Cloud Functions (Node.js / TypeScript) power push notifications and server-side triggers.

## 1. `onApplicationStatusChange`
- **Trigger**: `onDocumentUpdated("applications/{appId}")`
- **Condition**: `before.status !== after.status`
- **Action**:
  1. Read `/users/{after.studentId}` to fetch `fcmToken`.
  2. Write a notification document to `/notifications/{autoId}`:
     - `userId`: `after.studentId`
     - `type`: `"STATUS_CHANGE"`
     - `title`: `"Application " + after.status`
     - `body`: `"Your application for " + after.jobTitle + " is now " + after.status`
     - `read`: `false`
     - `createdAt`: `FieldValue.serverTimestamp()`
  3. Send FCM push via `admin.messaging().send({ token, notification: { title, body }, data: { type: "STATUS_CHANGE", jobId: after.jobId } })`.

## 2. `onNewMessage`
- **Trigger**: `onDocumentCreated("conversations/{convId}/messages/{msgId}")`
- **Action**:
  1. Read `/conversations/{convId}` to find the recipient (`participants.find(uid => uid !== msg.senderId)`).
  2. Read `/users/{recipientUid}` for `fcmToken`.
  3. Send FCM push with `type: "NEW_MESSAGE"`, `title: msg.senderName`, `body: msg.text`.

## 3. `onNewJobMatchingSchedule`
- **Trigger**: `onDocumentCreated("jobs/{jobId}")`
- **Action**:
  1. Parse `job.scheduleText.split(",")`.
  2. Query `/students` where `scheduleAvailable` `array-contains-any` job schedules.
  3. For each matching student, write `/notifications/{autoId}` (`type: "NEW_JOB"`) and send FCM push if `fcmToken` is present on `/users/{studentId}`.
