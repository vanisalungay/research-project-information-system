package com.rpis.backend.controller;

import com.rpis.backend.model.Notification;
import com.rpis.backend.model.ProposalAnnouncement;
import com.rpis.backend.model.ProposalAnnouncementUpdate;
import com.rpis.backend.model.User;
import com.rpis.backend.repository.NotificationRepository;
import com.rpis.backend.repository.ProposalAnnouncementRepository;
import com.rpis.backend.repository.ProposalAnnouncementUpdateRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.service.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP-level tests for the restricted update of a Call for Proposal: creation requires
 * an announcement name; update accepts only the submission window and status, keeping
 * the name, RIIDE priority agenda, reminders, and additional announcement stored, and
 * keeping stored values for permitted fields the update omits. Runs against the isolated
 * {@code rpis_test} database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProposalAnnouncementUpdateRestrictionApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private ProposalAnnouncementRepository announcementRepository;
    @Autowired
    private ProposalAnnouncementUpdateRepository updateRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User proponent;
    private User rpsAdmin;
    private String proponentToken;
    private String rpsAdminToken;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE proposal_announcement_updates RESTART IDENTITY CASCADE");
        jdbcTemplate.execute("TRUNCATE TABLE notifications RESTART IDENTITY CASCADE");
        jdbcTemplate.execute("TRUNCATE TABLE proposal_announcements RESTART IDENTITY CASCADE");
        jdbcTemplate.execute("TRUNCATE TABLE users RESTART IDENTITY CASCADE");

        proponent = createUser("proponent@msunaawan.edu.ph", "PROPONENT", "APPROVED");
        rpsAdmin = createUser("rpsadmin@msunaawan.edu.ph", "RPS_ADMIN", "APPROVED");
        proponentToken = tokenService.generateToken(proponent.getId(), proponent.getRole());
        rpsAdminToken = tokenService.generateToken(rpsAdmin.getId(), rpsAdmin.getRole());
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

    private Long createCall(String name, String start, String end, String status) throws Exception {
        String body = "{\"name\":\"" + name + "\",\"startDate\":\"" + start + "\",\"endDate\":\""
                + end + "\",\"status\":\"" + status + "\""
                + ",\"priorityAgendas\":[\"dagat\"]"
                + ",\"reminderIds\":[\"research-plan\"]"
                + ",\"additionalAnnouncement\":\"Original body.\"}";
        mockMvc.perform(post("/api/proposal-announcements")
                        .header("Authorization", "Bearer " + rpsAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());
        return jdbcTemplate.queryForObject(
                "SELECT id FROM proposal_announcements WHERE name = ?", Long.class, name);
    }

    private void updateCall(Long id, String body) throws Exception {
        mockMvc.perform(put("/api/proposal-announcements/" + id)
                        .header("Authorization", "Bearer " + rpsAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    private ProposalAnnouncement stored(Long id) {
        return announcementRepository.findById(id).orElseThrow();
    }

    @Test
    void creatingACallWithoutANameIsStillRejected() throws Exception {
        String body = "{\"startDate\":\"" + daysFromToday(-1) + "\",\"endDate\":\""
                + daysFromToday(5) + "\",\"status\":\"ACTIVE\"}";

        mockMvc.perform(post("/api/proposal-announcements")
                        .header("Authorization", "Bearer " + rpsAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Announcement name is required."));

        assertEquals(0, announcementRepository.count(), "nothing was created");
    }

    @Test
    void creatingACallWithABlankNameIsStillRejected() throws Exception {
        String body = "{\"name\":\"   \",\"startDate\":\"" + daysFromToday(-1)
                + "\",\"endDate\":\"" + daysFromToday(5) + "\",\"status\":\"ACTIVE\"}";

        mockMvc.perform(post("/api/proposal-announcements")
                        .header("Authorization", "Bearer " + rpsAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Announcement name is required."));
    }

    @Test
    void updatingOnlyTheStartDateSucceeds() throws Exception {
        Long id = createCall("Opening Call", daysFromToday(-1), daysFromToday(10), "ACTIVE");

        updateCall(id, "{\"startDate\":\"" + daysFromToday(-3) + "\"}");

        ProposalAnnouncement saved = stored(id);
        assertEquals(LocalDate.parse(daysFromToday(-3)), saved.getStartDate());
        assertEquals(LocalDate.parse(daysFromToday(10)), saved.getEndDate(),
                "the deadline the update did not carry is kept");
        assertEquals("Opening Call", saved.getName());
    }

    @Test
    void updatingOnlyTheEndDateSucceeds() throws Exception {
        Long id = createCall("Deadline Call", daysFromToday(-1), daysFromToday(10), "ACTIVE");

        updateCall(id, "{\"endDate\":\"" + daysFromToday(25) + "\"}");

        ProposalAnnouncement saved = stored(id);
        assertEquals(LocalDate.parse(daysFromToday(-1)), saved.getStartDate(),
                "the opening date the update did not carry is kept");
        assertEquals(LocalDate.parse(daysFromToday(25)), saved.getEndDate());
        assertEquals("Deadline Call", saved.getName());
    }

    @Test
    void updatingOnlyTheStatusSucceeds() throws Exception {
        Long id = createCall("Status Call", daysFromToday(-1), daysFromToday(10), "ACTIVE");

        updateCall(id, "{\"status\":\"CLOSED\"}");

        ProposalAnnouncement saved = stored(id);
        assertEquals("CLOSED", saved.getStatus());
        assertEquals(LocalDate.parse(daysFromToday(-1)), saved.getStartDate());
        assertEquals(LocalDate.parse(daysFromToday(10)), saved.getEndDate());
    }

    @Test
    void anUpdateCannotBlankOrReplaceTheNameOrTheRestrictedFields() throws Exception {
        Long id = createCall("Restricted Call", daysFromToday(-1), daysFromToday(5), "ACTIVE");

        String body = "{\"name\":\"\",\"startDate\":\"" + daysFromToday(-1)
                + "\",\"endDate\":\"" + daysFromToday(15) + "\",\"status\":\"ACTIVE\""
                + ",\"priorityAgendas\":[]"
                + ",\"reminderIds\":[]"
                + ",\"additionalAnnouncement\":\"\""
                + ",\"updateExplanation\":\"Should never be stored.\"}";
        updateCall(id, body);

        ProposalAnnouncement saved = stored(id);
        assertEquals("Restricted Call", saved.getName(), "the stored name is kept");
        assertEquals(List.of("dagat"), saved.getPriorityAgendas());
        assertEquals(List.of("research-plan"), saved.getReminderIds());
        assertEquals("Original body.", saved.getAdditionalAnnouncement());
        assertEquals(LocalDate.parse(daysFromToday(15)), saved.getEndDate(),
                "the permitted field did change");

        updateCall(id, "{\"name\":\"Renamed Call\",\"endDate\":\"" + daysFromToday(18) + "\"}");
        assertEquals("Restricted Call", stored(id).getName());

        List<ProposalAnnouncementUpdate> history = updateRepository
                .findByAnnouncementIdOrderByCreatedAtAscIdAsc(id);
        assertTrue(history.stream().allMatch(update -> update.getExplanation() == null));
    }

    @Test
    void anUpdateRejectsAnInvalidWindow() throws Exception {
        Long id = createCall("Invalid Window Call", daysFromToday(-1), daysFromToday(10), "ACTIVE");

        mockMvc.perform(put("/api/proposal-announcements/" + id)
                        .header("Authorization", "Bearer " + rpsAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"endDate\":\"" + daysFromToday(-5) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("End date cannot be earlier than the start date."));

        assertEquals(LocalDate.parse(daysFromToday(10)), stored(id).getEndDate());
    }

    @Test
    void anUpdateRejectsAnUnknownStatus() throws Exception {
        Long id = createCall("Bad Status Call", daysFromToday(-1), daysFromToday(10), "ACTIVE");

        mockMvc.perform(put("/api/proposal-announcements/" + id)
                        .header("Authorization", "Bearer " + rpsAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PENDING\"}"))
                .andExpect(status().isBadRequest());

        assertEquals("ACTIVE", stored(id).getStatus());
    }

    @Test
    void extendingTheDeadlineStillRecordsThePreviousDeadline() throws Exception {
        Long id = createCall("Extended Call", daysFromToday(-1), daysFromToday(5), "ACTIVE");
        updateCall(id, "{\"endDate\":\"" + daysFromToday(20) + "\"}");

        List<ProposalAnnouncementUpdate> history = updateRepository
                .findByAnnouncementIdOrderByCreatedAtAscIdAsc(id);
        assertEquals(2, history.size(), "publication + one extension");
        assertEquals(ProposalAnnouncementUpdate.TYPE_DEADLINE_EXTENDED,
                history.get(1).getUpdateType());
        assertEquals(LocalDate.parse(daysFromToday(5)), history.get(1).getPreviousEndDate());
        assertEquals(LocalDate.parse(daysFromToday(20)), history.get(1).getNewEndDate());

        List<Notification> notifications =
                notificationRepository.findByUserOrderByCreatedAtDesc(proponent);
        assertTrue(notifications.stream()
                        .anyMatch(n -> "Call for Proposal Deadline Extended".equals(n.getTitle())),
                "the extension notification is still sent");
    }
}
