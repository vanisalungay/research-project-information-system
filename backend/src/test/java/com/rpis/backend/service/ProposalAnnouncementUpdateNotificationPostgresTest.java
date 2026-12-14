package com.rpis.backend.service;

import com.rpis.backend.dto.ProposalAnnouncementRequest;
import com.rpis.backend.dto.ProposalAnnouncementUpdateRequest;
import com.rpis.backend.model.Notification;
import com.rpis.backend.model.ProposalAnnouncement;
import com.rpis.backend.model.ProposalAnnouncementUpdate;
import com.rpis.backend.model.User;
import com.rpis.backend.repository.NotificationRepository;
import com.rpis.backend.repository.ProposalAnnouncementRepository;
import com.rpis.backend.repository.ProposalAnnouncementUpdateRepository;
import com.rpis.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * "Call for Proposals updated" notifications against {@code rpis_test}: editing an
 * Open or Closed announcement notifies approved proponents, while Scheduled and Draft
 * announcements do not; creation/activation notifications are unchanged.
 */
@SpringBootTest
@ActiveProfiles("test")
class ProposalAnnouncementUpdateNotificationPostgresTest {

    @Autowired
    private ProposalAnnouncementService service;
    @Autowired
    private ProposalAnnouncementRepository announcementRepository;
    @Autowired
    private ProposalAnnouncementUpdateRepository updateRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private NotificationService notificationService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User proponent;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE notifications RESTART IDENTITY CASCADE");
        jdbcTemplate.execute("TRUNCATE TABLE proposal_announcements RESTART IDENTITY CASCADE");
        jdbcTemplate.execute("TRUNCATE TABLE users RESTART IDENTITY CASCADE");

        proponent = createUser("proponent@msunaawan.edu.ph", "PROPONENT", "APPROVED");
    }

    private User createUser(String email, String role, String status) {
        User user = new User();
        user.setName("Test " + role);
        user.setEmail(email);
        user.setPassword("secret");
        user.setRole(role);
        user.setStatus(status);
        return userRepository.saveAndFlush(user);
    }

    private static String daysFromToday(long days) {
        return LocalDate.now().plusDays(days).toString();
    }

    private static String formattedDaysFromToday(long days) {
        return LocalDate.parse(daysFromToday(days))
                .format(DateTimeFormatter.ofPattern("MMMM d, yyyy"));
    }

    private ProposalAnnouncementRequest request(String name, String start, String end, String status) {
        ProposalAnnouncementRequest request = new ProposalAnnouncementRequest();
        request.setName(name);
        request.setStartDate(LocalDate.parse(start));
        request.setEndDate(LocalDate.parse(end));
        request.setStatus(status);
        return request;
    }

    private ProposalAnnouncementRequest openRequest(String name) {
        return request(name, daysFromToday(-1), daysFromToday(5), "ACTIVE");
    }

    private ProposalAnnouncementRequest scheduledRequest(String name) {
        return request(name, daysFromToday(10), daysFromToday(20), "ACTIVE");
    }

    // Only the submission window and status are settable; the other fields cannot be sent.
    private ProposalAnnouncementUpdateRequest updateRequest(String start, String end, String status) {
        ProposalAnnouncementUpdateRequest update = new ProposalAnnouncementUpdateRequest();
        update.setStartDate(LocalDate.parse(start));
        update.setEndDate(LocalDate.parse(end));
        update.setStatus(status);
        return update;
    }

    private List<Notification> notifications() {
        return notificationRepository.findByUserOrderByCreatedAtDesc(proponent);
    }

    private boolean hasNotification(String title) {
        return notifications().stream().anyMatch(n -> title.equals(n.getTitle()));
    }

    @Test
    void extendingAnOpenAnnouncementNotifiesProponents() {
        ProposalAnnouncement created = service.createAnnouncement(openRequest("Open Call"));
        assertEquals(1, notifications().size(), "creating an open call notifies once");

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(12), "ACTIVE"));

        assertEquals(2, notifications().size());
        assertTrue(hasNotification("Call for Proposal Deadline Extended"));
        Notification latest = notifications().stream()
                .filter(n -> "Call for Proposal Deadline Extended".equals(n.getTitle()))
                .findFirst()
                .orElseThrow();
        assertTrue(latest.getMessage().contains("Open Call"));
        assertTrue(latest.getMessage().contains(formattedDaysFromToday(5)),
                "the previous deadline is named in the message");
        assertTrue(latest.getMessage().contains(formattedDaysFromToday(12)),
                "the new deadline is named in the message");
        assertEquals("PROPOSAL_ANNOUNCEMENT", latest.getType());
        assertFalse(latest.getIsRead());

        ProposalAnnouncement saved = announcementRepository.findById(created.getId()).orElseThrow();
        assertEquals(LocalDate.parse(daysFromToday(12)), saved.getEndDate());
        assertEquals("ACTIVE", saved.getStatus());
    }

    @Test
    void editingAClosedAnnouncementNotifiesProponents() {
        ProposalAnnouncement created = service.createAnnouncement(
                request("Closed Call", daysFromToday(-20), daysFromToday(-10), "CLOSED"));
        assertTrue(notifications().isEmpty(), "creating a closed call notifies nobody");

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-20), daysFromToday(-2), "CLOSED"));

        assertEquals(1, notifications().size());
        assertTrue(hasNotification("Call for Proposal Deadline Extended"),
                "moving the deadline later is still announced as an extension");
        assertEquals("Closed Call",
                announcementRepository.findById(created.getId()).orElseThrow().getName(),
                "the name the call was published with is kept");
    }

    @Test
    void anUpdateKeepsTheNameTheAgendaTheRemindersAndTheAdditionalAnnouncement() {
        ProposalAnnouncementRequest create = openRequest("Original Name");
        create.setPriorityAgendas(List.of("dagat"));
        create.setReminderIds(List.of("research-plan"));
        create.setAdditionalAnnouncement("Original body.");
        ProposalAnnouncement created = service.createAnnouncement(create);

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(18), "ACTIVE"));

        ProposalAnnouncement saved = announcementRepository.findById(created.getId()).orElseThrow();
        assertEquals("Original Name", saved.getName());
        assertEquals(List.of("dagat"), saved.getPriorityAgendas());
        assertEquals(List.of("research-plan"), saved.getReminderIds());
        assertEquals("Original body.", saved.getAdditionalAnnouncement());
        assertEquals(LocalDate.parse(daysFromToday(18)), saved.getEndDate(),
                "the deadline itself is still updated");
    }

    @Test
    void closingAnOpenAnnouncementSendsTheClosedNotification() {
        ProposalAnnouncement created = service.createAnnouncement(openRequest("Closing Call"));

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(5), "CLOSED"));

        assertTrue(hasNotification("Call for Proposals Closed"));
        assertFalse(hasNotification("Call for Proposals Updated"));
        assertEquals(2, notifications().size());
    }

    @Test
    void editingAScheduledAnnouncementSendsNoUpdateNotification() {
        ProposalAnnouncement created = service.createAnnouncement(scheduledRequest("Scheduled Call"));
        // Pre-existing behaviour: creating an ACTIVE announcement notifies proponents once.
        assertEquals(1, notifications().size());

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(10), daysFromToday(30), "ACTIVE"));

        assertEquals(1, notifications().size(), "editing a scheduled call adds no update notification");
        assertFalse(hasNotification("Call for Proposals Updated"));
        assertFalse(hasNotification("Submission Deadline Updated"));
        assertFalse(hasNotification("Call for Proposals Closed"));
    }

    @Test
    void changingAScheduledAnnouncementToOpenSendsTheNowOpenNotification() {
        ProposalAnnouncement created = service.createAnnouncement(scheduledRequest("Future Call"));
        assertEquals(1, notifications().size());

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(5), "ACTIVE"));

        assertEquals(2, notifications().size(), "Scheduled -> Open adds the now-open notification");
        assertTrue(hasNotification("Call for Proposal Now Open"));
        Notification nowOpen = notifications().stream()
                .filter(n -> "Call for Proposal Now Open".equals(n.getTitle()))
                .findFirst()
                .orElseThrow();
        assertTrue(nowOpen.getMessage().contains("Future Call"));
        assertTrue(nowOpen.getMessage().contains(formattedDaysFromToday(5)),
                "the real deadline is named in the message");
        assertFalse(hasNotification("Call for Proposals Updated"));
        assertFalse(hasNotification("Submission Deadline Updated"));
    }

    @Test
    void changingAScheduledAnnouncementToClosedSendsNoUpdateNotification() {
        ProposalAnnouncement created = service.createAnnouncement(scheduledRequest("Future Call 2"));
        assertEquals(1, notifications().size());

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(10), daysFromToday(20), "CLOSED"));

        assertEquals(1, notifications().size(), "Scheduled -> Closed adds no update notification");
        assertFalse(hasNotification("Call for Proposals Closed"));
        assertFalse(hasNotification("Call for Proposals Updated"));
    }

    @Test
    void creatingANewAnnouncementSendsOnlyTheExistingOpenNotification() {
        service.createAnnouncement(openRequest("Brand New Call"));

        assertEquals(1, notifications().size());
        assertTrue(hasNotification("New Proposal Announcement Open"));
        assertFalse(hasNotification("Call for Proposals Updated"));
    }

    @Test
    void aFailedUpdateSendsNoNotification() {
        ProposalAnnouncement created = service.createAnnouncement(openRequest("Valid Call"));

        assertThrows(IllegalArgumentException.class, () -> service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(5), daysFromToday(1), "ACTIVE")));

        assertEquals(1, notifications().size(), "only the creation notification exists");
        assertFalse(hasNotification("Call for Proposals Updated"));
        assertEquals(LocalDate.parse(daysFromToday(5)),
                announcementRepository.findById(created.getId()).orElseThrow().getEndDate());
    }

    @Test
    void anUnchangedSaveSendsNoUpdateNotification() {
        ProposalAnnouncement created = service.createAnnouncement(openRequest("Unchanged Call"));
        assertEquals(1, notifications().size());

        // Exactly the same values again, as the Edit form sends when nothing was touched.
        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(5), "ACTIVE"));

        assertEquals(1, notifications().size(), "an unchanged save must not notify");
    }

    @Test
    void eachEligibleProponentReceivesExactlyOneNotificationPerUpdate() {
        User second = createUser("proponent2@msunaawan.edu.ph", "PROPONENT", "APPROVED");
        ProposalAnnouncement created = service.createAnnouncement(openRequest("Shared Call"));

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(15), "ACTIVE"));

        assertEquals(1, notifications().stream()
                .filter(n -> "Call for Proposal Deadline Extended".equals(n.getTitle())).count());
        assertEquals(1, notificationRepository.findByUserOrderByCreatedAtDesc(second).stream()
                .filter(n -> "Call for Proposal Deadline Extended".equals(n.getTitle())).count());
    }

    @Test
    void ineligibleAccountsDoNotReceiveTheUpdateNotification() {
        User pending = createUser("pending@msunaawan.edu.ph", "PROPONENT", "PENDING");
        User staff = createUser("staff@msunaawan.edu.ph", "RPS_ADMIN", "APPROVED");
        ProposalAnnouncement created = service.createAnnouncement(openRequest("Eligibility Call"));

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(9), "ACTIVE"));

        assertTrue(notificationRepository.findByUserOrderByCreatedAtDesc(pending).isEmpty());
        assertTrue(notificationRepository.findByUserOrderByCreatedAtDesc(staff).isEmpty());
        assertTrue(hasNotification("Call for Proposal Deadline Extended"),
                "the approved proponent is still notified");
    }

    @Test
    void activatingADraftAnnouncementStillSendsTheExistingOpenNotification() {
        ProposalAnnouncement created = service.createAnnouncement(
                request("Draft Call", daysFromToday(-1), daysFromToday(5), "DRAFT"));
        assertTrue(notifications().isEmpty());

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(5), "ACTIVE"));

        assertEquals(1, notifications().size());
        assertTrue(hasNotification("New Proposal Announcement Open"));
        assertFalse(hasNotification("Call for Proposals Updated"));
    }

    @Test
    void theUpdateNotificationAppearsInTheExistingNotificationListing() {
        ProposalAnnouncement created = service.createAnnouncement(openRequest("Listed Call"));

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(20), "ACTIVE"));

        List<Notification> listed = notificationService.getNotificationsForUser(proponent.getId());
        assertEquals(2, listed.size());
        Notification update = listed.stream()
                .filter(n -> "Call for Proposal Deadline Extended".equals(n.getTitle()))
                .findFirst()
                .orElseThrow();
        assertEquals("PROPOSAL_ANNOUNCEMENT", update.getType());
        assertFalse(update.getIsRead());
        assertTrue(update.getCreatedAt() != null);
        assertTrue(update.getMessage().contains("Listed Call"));
    }

    // Closed -> Open is eligible: both the opening notification and the update one are sent.
    @Test
    void reopeningAClosedAnnouncementSendsBothNotifications() {
        ProposalAnnouncement created = service.createAnnouncement(
                request("Reopen Call", daysFromToday(-20), daysFromToday(-10), "CLOSED"));
        assertTrue(notifications().isEmpty());

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(5), "ACTIVE"));

        assertEquals(2, notifications().size());
        assertTrue(hasNotification("New Proposal Announcement Open"),
                "pre-existing opening notification is preserved");
        assertTrue(hasNotification("Call for Proposal Deadline Extended"),
                "the new update notification is added");
    }

    @Test
    void changingTheStartDateOfAnOpenAnnouncementNotifiesProponents() {
        ProposalAnnouncement created = service.createAnnouncement(openRequest("Window Call"));

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-3), daysFromToday(5), "ACTIVE"));

        assertEquals(2, notifications().size());
        assertTrue(hasNotification("Call for Proposals Updated"));
        assertFalse(hasNotification("Submission Deadline Updated"));
    }

    @Test
    void changingOnlyTheOpeningDateNotifiesWithTheGeneralUpdate() {
        ProposalAnnouncement created = service.createAnnouncement(openRequest("Opening Call"));

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-4), daysFromToday(5), "ACTIVE"));

        assertEquals(2, notifications().size());
        assertTrue(hasNotification("Call for Proposals Updated"));
        assertFalse(hasNotification("Submission Deadline Updated"));
    }

    @Test
    void changingOnlyTheOpeningDateIsRecordedInTheUpdateHistory() {
        ProposalAnnouncement created = service.createAnnouncement(openRequest("Recorded Opening Call"));

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-4), daysFromToday(5), "ACTIVE"));

        List<ProposalAnnouncementUpdate> history = updateRepository
                .findByAnnouncementIdOrderByCreatedAtAscIdAsc(created.getId());
        assertEquals(2, history.size(), "publication + the window change, never a duplicate");
        assertEquals(ProposalAnnouncementUpdate.TYPE_DETAILS_UPDATED, history.get(1).getUpdateType());
        assertEquals(LocalDate.parse(daysFromToday(-1)), history.get(1).getPreviousStartDate());
        assertEquals(LocalDate.parse(daysFromToday(-4)), history.get(1).getNewStartDate());
    }

    // The update payload cannot carry the restricted fields at all.
    @Test
    void theUpdatePayloadOnlyCarriesTheWindowAndTheStatus() {
        ProposalAnnouncementRequest create = openRequest("Payload Call");
        create.setPriorityAgendas(List.of("dagat"));
        create.setReminderIds(List.of("research-plan"));
        create.setAdditionalAnnouncement("Original body.");
        ProposalAnnouncement created = service.createAnnouncement(create);
        int notificationsAfterCreate = notifications().size();

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(5), "ACTIVE"));

        assertEquals(notificationsAfterCreate, notifications().size(),
                "an update that changes nothing notifies nobody");
        ProposalAnnouncement saved = announcementRepository.findById(created.getId()).orElseThrow();
        assertEquals(List.of("dagat"), saved.getPriorityAgendas());
        assertEquals(List.of("research-plan"), saved.getReminderIds());
        assertEquals("Original body.", saved.getAdditionalAnnouncement());
    }

    // An update that omits the status keeps the stored one, not the create-time default.
    @Test
    void anUpdateWithoutAStatusKeepsTheStoredStatus() {
        ProposalAnnouncement created = service.createAnnouncement(openRequest("Status Kept Call"));

        service.updateAnnouncement(created.getId(),
                updateRequest(daysFromToday(-1), daysFromToday(11), null));

        assertEquals("ACTIVE",
                announcementRepository.findById(created.getId()).orElseThrow().getStatus());
        assertTrue(hasNotification("Call for Proposal Deadline Extended"));
    }
}
