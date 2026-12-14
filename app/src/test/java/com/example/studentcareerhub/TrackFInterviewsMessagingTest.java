package com.example.studentcareerhub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.data.model.Interview;
import com.example.studentcareerhub.service.interview.IcsCalendarExporter;
import com.example.studentcareerhub.service.interview.InterviewMessageFormatter;
import com.example.studentcareerhub.service.interview.InterviewReminderScheduler;
import com.example.studentcareerhub.ui.adapter.ConversationAdapter;
import com.example.studentcareerhub.ui.employer.actions.CancelInterviewActionHandler;
import com.example.studentcareerhub.ui.employer.actions.EmployerMessageActionHandler;
import com.example.studentcareerhub.ui.employer.actions.MarkInterviewDoneActionHandler;
import com.example.studentcareerhub.ui.employer.actions.MarkNoShowActionHandler;
import com.example.studentcareerhub.ui.employer.actions.ScheduleInterviewActionHandler;
import com.example.studentcareerhub.ui.student.actions.DeclineInterviewActionHandler;
import com.example.studentcareerhub.ui.student.actions.PickInterviewSlotActionHandler;
import com.example.studentcareerhub.ui.student.actions.RequestRescheduleActionHandler;
import com.example.studentcareerhub.ui.student.actions.StudentMessageActionHandler;
import com.example.studentcareerhub.util.ChatSafetyHelper;

import org.junit.Test;

import java.util.Arrays;
import java.util.Date;
import java.util.List;

/**
 * Unit tests for Stage 2 Track F (multi-round interviews, reminders, ICS export, chat safety,
 * employer job grouping, and Track F action handlers).
 */
public class TrackFInterviewsMessagingTest {

    @Test
    public void chatSafetyHelper_detectsFeeAndDepositKeywordsCaseInsensitively() {
        assertTrue(ChatSafetyHelper.containsFeeWarningKeyword(
                "Please pay a Registration Fee before your shift."));
        assertTrue(ChatSafetyHelper.containsFeeWarningKeyword(
                "Send a DEPOSIT of 500 via GCASH."));
        assertTrue(ChatSafetyHelper.containsFeeWarningKeyword(
                "We require an advance payment for the uniform."));
        assertTrue(ChatSafetyHelper.containsFeeWarningKeyword(
                "Kindly send money to confirm your slot."));

        List<String> matched = ChatSafetyHelper.findMatchedKeywords(
                "Kindly pay a registration fee and deposit.");
        assertTrue(matched.contains("registration fee"));
        assertTrue(matched.contains("deposit"));
        assertTrue(ChatSafetyHelper.buildStudentWarningMessage(matched).contains("Report Conversation"));

        assertFalse(ChatSafetyHelper.containsFeeWarningKeyword(
                "Hi! Your interview is at 2:00 PM at our Daet branch. Bring your school ID."));
        assertFalse(ChatSafetyHelper.containsFeeWarningKeyword(null));
    }

    @Test
    public void icsCalendarExporter_formatsRfc5545AndExcludesPrivateFeedback() {
        Application application = buildApplication(AppConstants.STATUS_INTERVIEW_SCHEDULED);
        Interview interview = new Interview();
        interview.roundNumber = 2;
        interview.mode = Interview.MODE_ONLINE;
        interview.locationOrLink = "https://meet.google.com/abc-defg-hij";
        interview.contactPerson = "Maria Santos, HR";
        interview.whatToBring = "Portfolio, valid ID";
        interview.durationMinutes = 45;
        interview.selectedSlot = new Date(1_797_300_000_000L);
        interview.privateEmployerFeedback = "SECRET_INTERNAL_EMPLOYER_NOTE_DO_NOT_LEAK";

        String ics = IcsCalendarExporter.buildIcsContent(
                application, interview, new Date(1_797_200_000_000L));

        assertTrue(ics.contains("BEGIN:VCALENDAR"));
        assertTrue(ics.contains("BEGIN:VEVENT"));
        assertTrue(ics.contains("SUMMARY:Interview (Round 2): Barista - Bean Hub"));
        assertTrue(ics.contains("LOCATION:https://meet.google.com/abc-defg-hij"));
        assertTrue(ics.contains("Portfolio\\, valid ID"));
        assertTrue(ics.contains("BEGIN:VALARM"));
        assertTrue(ics.contains("TRIGGER:-PT1H"));
        assertFalse("Private employer feedback must never leak into ICS export",
                ics.contains("SECRET_INTERNAL_EMPLOYER_NOTE_DO_NOT_LEAK"));
    }

    @Test
    public void interviewReminderScheduler_computesExpectedDelay() {
        long now = 1_700_000_000_000L;
        long twoHoursLater = now + 2 * 60 * 60 * 1000L;
        assertEquals(60 * 60 * 1000L,
                InterviewReminderScheduler.computeReminderDelayMillis(twoHoursLater, now));

        long twentyMinutesLater = now + 20 * 60 * 1000L;
        assertEquals(10 * 60 * 1000L,
                InterviewReminderScheduler.computeReminderDelayMillis(twentyMinutesLater, now));

        long pastSlot = now - 60_000L;
        assertEquals(-1L,
                InterviewReminderScheduler.computeReminderDelayMillis(pastSlot, now));
    }

    @Test
    public void interviewMessageFormatter_formatsUpdatesWithoutLeakingPrivateFeedback() {
        Application application = buildApplication(AppConstants.STATUS_INTERVIEW_SCHEDULED);
        Interview interview = new Interview();
        interview.roundNumber = 1;
        interview.mode = Interview.MODE_FACE_TO_FACE;
        interview.locationOrLink = "Vinzons Ave, Daet";
        interview.contactPerson = "Juan Dela Cruz";
        interview.whatToBring = "Printed resume";
        interview.proposedSlots = Arrays.asList(
                new Date(1_797_300_000_000L),
                new Date(1_797_386_400_000L));
        interview.selectedSlot = new Date(1_797_300_000_000L);
        interview.privateEmployerFeedback = "PRIVATE_FEEDBACK_HIDDEN_FROM_CHAT";

        String proposal = InterviewMessageFormatter.formatProposalMessage(application, interview);
        assertTrue(proposal.contains("Round 1"));
        assertTrue(proposal.contains("Face-to-face"));
        assertTrue(proposal.contains("Vinzons Ave, Daet"));
        assertTrue(proposal.contains("Juan Dela Cruz"));
        assertTrue(proposal.contains("Printed resume"));
        assertFalse(proposal.contains("PRIVATE_FEEDBACK_HIDDEN_FROM_CHAT"));

        String confirmed = InterviewMessageFormatter.formatSlotConfirmedMessage(application, interview);
        assertTrue(confirmed.contains("Interview Confirmed"));
        assertFalse(confirmed.contains("PRIVATE_FEEDBACK_HIDDEN_FROM_CHAT"));

        String reschedule = InterviewMessageFormatter.formatRescheduleRequestMessage(
                application, interview, "Class exam on Tuesday");
        assertTrue(reschedule.contains("Reschedule Requested"));
        assertTrue(reschedule.contains("Class exam on Tuesday"));

        String cancelled = InterviewMessageFormatter.formatCancelledMessage(
                application, interview, "Interviewer unavailable");
        assertTrue(cancelled.contains("Interview Cancelled"));
        assertTrue(cancelled.contains("Interviewer unavailable"));

        String completed = InterviewMessageFormatter.formatCompletedMessage(application, interview);
        assertTrue(completed.contains("marked completed"));
        assertFalse(completed.contains("PRIVATE_FEEDBACK_HIDDEN_FROM_CHAT"));

        String noShow = InterviewMessageFormatter.formatNoShowMessage(application, interview);
        assertTrue(noShow.contains("no-show"));

        String declined = InterviewMessageFormatter.formatStudentDeclinedMessage(
                application, "Accepted another offer");
        assertTrue(declined.contains("Interview Declined"));
    }

    @Test
    public void employerTrackFHandlers_labelsAndAvailabilityMatchLifecycleRules() {
        EmployerMessageActionHandler messageHandler = new EmployerMessageActionHandler();
        ScheduleInterviewActionHandler scheduleHandler = new ScheduleInterviewActionHandler();
        CancelInterviewActionHandler cancelHandler = new CancelInterviewActionHandler();
        MarkInterviewDoneActionHandler doneHandler = new MarkInterviewDoneActionHandler();
        MarkNoShowActionHandler noShowHandler = new MarkNoShowActionHandler();

        assertEquals("Message", messageHandler.label());
        assertEquals("Schedule interview", scheduleHandler.label());
        assertEquals("Cancel interview", cancelHandler.label());
        assertEquals("Mark interview done", doneHandler.label());
        assertEquals("Mark no-show", noShowHandler.label());

        Application shortlisted = buildApplication(AppConstants.STATUS_SHORTLISTED);
        assertTrue(messageHandler.isAvailable(shortlisted, AppConstants.ROLE_EMPLOYER));
        assertTrue(scheduleHandler.isAvailable(shortlisted, AppConstants.ROLE_EMPLOYER));
        assertFalse(cancelHandler.isAvailable(shortlisted, AppConstants.ROLE_EMPLOYER));
        assertFalse(doneHandler.isAvailable(shortlisted, AppConstants.ROLE_EMPLOYER));
        assertFalse(noShowHandler.isAvailable(shortlisted, AppConstants.ROLE_EMPLOYER));

        Application interviewScheduled = buildApplication(AppConstants.STATUS_INTERVIEW_SCHEDULED);
        assertTrue(messageHandler.isAvailable(interviewScheduled, AppConstants.ROLE_EMPLOYER));
        assertTrue(scheduleHandler.isAvailable(interviewScheduled, AppConstants.ROLE_EMPLOYER));
        assertTrue(cancelHandler.isAvailable(interviewScheduled, AppConstants.ROLE_EMPLOYER));
        assertTrue(doneHandler.isAvailable(interviewScheduled, AppConstants.ROLE_EMPLOYER));
        assertTrue(noShowHandler.isAvailable(interviewScheduled, AppConstants.ROLE_EMPLOYER));

        // Wrong role must never be available
        assertFalse(scheduleHandler.isAvailable(interviewScheduled, AppConstants.ROLE_STUDENT));
        assertFalse(cancelHandler.isAvailable(interviewScheduled, AppConstants.ROLE_STUDENT));
        assertFalse(doneHandler.isAvailable(interviewScheduled, AppConstants.ROLE_STUDENT));
        assertFalse(noShowHandler.isAvailable(interviewScheduled, AppConstants.ROLE_STUDENT));

        // Final status closes messaging and interview actions
        Application rejected = buildApplication(AppConstants.STATUS_REJECTED);
        assertFalse(messageHandler.isAvailable(rejected, AppConstants.ROLE_EMPLOYER));
        assertFalse(scheduleHandler.isAvailable(rejected, AppConstants.ROLE_EMPLOYER));
    }

    @Test
    public void studentTrackFHandlers_labelsAndAvailabilityMatchLifecycleRules() {
        StudentMessageActionHandler messageHandler = new StudentMessageActionHandler();
        PickInterviewSlotActionHandler pickHandler = new PickInterviewSlotActionHandler();
        RequestRescheduleActionHandler rescheduleHandler = new RequestRescheduleActionHandler();
        DeclineInterviewActionHandler declineHandler = new DeclineInterviewActionHandler();

        assertEquals("Message", messageHandler.label());
        assertEquals("Pick interview slot", pickHandler.label());
        assertEquals("Request reschedule", rescheduleHandler.label());
        assertEquals("Decline interview", declineHandler.label());

        Application shortlisted = buildApplication(AppConstants.STATUS_SHORTLISTED);
        assertTrue(messageHandler.isAvailable(shortlisted, AppConstants.ROLE_STUDENT));
        assertFalse(pickHandler.isAvailable(shortlisted, AppConstants.ROLE_STUDENT));
        assertFalse(rescheduleHandler.isAvailable(shortlisted, AppConstants.ROLE_STUDENT));
        assertFalse(declineHandler.isAvailable(shortlisted, AppConstants.ROLE_STUDENT));

        Application interviewScheduled = buildApplication(AppConstants.STATUS_INTERVIEW_SCHEDULED);
        assertTrue(messageHandler.isAvailable(interviewScheduled, AppConstants.ROLE_STUDENT));
        assertTrue(pickHandler.isAvailable(interviewScheduled, AppConstants.ROLE_STUDENT));
        assertTrue(rescheduleHandler.isAvailable(interviewScheduled, AppConstants.ROLE_STUDENT));
        assertTrue(declineHandler.isAvailable(interviewScheduled, AppConstants.ROLE_STUDENT));

        // Wrong role
        assertFalse(pickHandler.isAvailable(interviewScheduled, AppConstants.ROLE_EMPLOYER));
        assertFalse(rescheduleHandler.isAvailable(interviewScheduled, AppConstants.ROLE_EMPLOYER));
        assertFalse(declineHandler.isAvailable(interviewScheduled, AppConstants.ROLE_EMPLOYER));

        // Final status
        Application withdrawn = buildApplication(AppConstants.STATUS_WITHDRAWN);
        assertFalse(messageHandler.isAvailable(withdrawn, AppConstants.ROLE_STUDENT));
        assertFalse(pickHandler.isAvailable(withdrawn, AppConstants.ROLE_STUDENT));
        assertFalse(declineHandler.isAvailable(withdrawn, AppConstants.ROLE_STUDENT));
    }

    @Test
    public void conversationAdapter_groupsEmployerMessagesByJobPosting() {
        Conversation c1 = new Conversation();
        c1.conversationId = "c1";
        c1.jobId = "jobA";
        c1.jobTitle = "Barista";

        Conversation c2 = new Conversation();
        c2.conversationId = "c2";
        c2.jobId = "jobB";
        c2.jobTitle = "Cashier";

        Conversation c3 = new Conversation();
        c3.conversationId = "c3";
        c3.jobId = "jobA";
        c3.jobTitle = "Barista";

        List<ConversationAdapter.ListItem> grouped = ConversationAdapter.buildGroupedItems(
                Arrays.asList(c1, c2, c3), true);
        // Header(jobA, 2), c1, c3, Header(jobB, 1), c2
        assertEquals(5, grouped.size());
        assertEquals(ConversationAdapter.VIEW_TYPE_HEADER, grouped.get(0).type);
        assertEquals("Barista", grouped.get(0).jobTitle);
        assertEquals(2, grouped.get(0).threadCount);
        assertNotNull(grouped.get(1).conversation);
        assertEquals("c1", grouped.get(1).conversation.conversationId);
        assertEquals("c3", grouped.get(2).conversation.conversationId);
        assertEquals(ConversationAdapter.VIEW_TYPE_HEADER, grouped.get(3).type);
        assertEquals("Cashier", grouped.get(3).jobTitle);
        assertEquals(1, grouped.get(3).threadCount);
        assertEquals("c2", grouped.get(4).conversation.conversationId);

        List<ConversationAdapter.ListItem> flat = ConversationAdapter.buildGroupedItems(
                Arrays.asList(c1, c2, c3), false);
        assertEquals(3, flat.size());
        assertEquals(ConversationAdapter.VIEW_TYPE_CONVERSATION, flat.get(0).type);
    }

    private static Application buildApplication(String status) {
        Application application = new Application();
        application.applicationId = "app_123";
        application.jobId = "job_456";
        application.jobTitle = "Barista";
        application.employerId = "emp_789";
        application.employerName = "Bean Hub";
        application.studentId = "stu_101";
        application.status = status;
        return application;
    }
}
