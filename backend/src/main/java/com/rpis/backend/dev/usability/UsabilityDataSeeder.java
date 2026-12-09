package com.rpis.backend.dev.usability;

import com.rpis.backend.model.*;
import com.rpis.backend.service.InstitutionalCredentialsService;
import com.rpis.backend.service.PasswordService;
import com.rpis.backend.service.QuarterlyProgressReportService;
import com.rpis.backend.util.NotificationTypes;
import com.rpis.backend.util.PostgresAdvisoryLock;
import com.rpis.backend.util.ProposalStatus;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.TreeMap;

/**
 * Populates {@code rpis_usability} with the synthetic Filipino accounts, calls for
 * proposals and interconnected proposals the local usability test needs.
 *
 * <p>Everything is written through JPA inside one transaction and registered in
 * {@link UsabilitySeedStore}'s bookkeeping tables, so a failure leaves no rows behind and
 * the cleanup can delete exactly this batch. The class only exists under the
 * {@code usability} profile, refuses any database other than {@code rpis_usability}, and
 * still requires {@code RPIS_SEED_USABILITY=true} before it does anything.</p>
 *
 * <p>The data mirrors the implemented workflow documentation: only statuses the
 * application actually stores are used, reporting rows exist only where the UI exposes
 * them, and a project is only {@code COMPLETED} when its quarterly and terminal reports
 * exist as well.</p>
 */
@Component
@Profile("usability")
@Order(100)
public class UsabilityDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UsabilityDataSeeder.class);

    /** One password for every synthetic account; written to the local credential sheet. */
    static final String SHARED_PASSWORD = "Usability#2026";

    private static final long RANDOM_SEED = 20261201L;
    private static final int PROPONENT_COUNT = 100;
    private static final int APPROVED_PROPONENTS = 84;
    private static final int PROPOSAL_COUNT = 150;
    private static final int DEAN_SLOT = 100;
    private static final int RPS_ADMIN_SLOT = 105;

    private static final String DRAFT = ProposalStatus.DRAFT;
    private static final String FOR_REVIEW = ProposalStatus.FOR_REVIEW;
    private static final String ENDORSED = "ENDORSED";
    private static final String UNDER_REVIEW = "UNDER_REVIEW";
    private static final String REC_APPROVED = "REC_APPROVED";
    private static final String FOR_OC_APPROVAL = "FOR_OC_APPROVAL";
    private static final String FOR_OVCAF_APPROVAL = "FOR_OVCAF_APPROVAL";
    private static final String READY_FOR_RELEASE = "READY_FOR_RELEASE";
    private static final String APPROVED = "APPROVED";
    private static final String COMPLETED = "COMPLETED";
    private static final String RETURNED_TO_RPS = "RETURNED_TO_RPS";
    private static final String RPS_RETURNED = "RPS_RETURNED";
    private static final String REVISION = "REVISION";
    private static final String PENDING_REVISION = "PENDING_REVISION";
    private static final String REJECTED = "REJECTED";

    private static final String TERMINAL_PERIOD = "TERMINAL";
    private static final String PROGRAM_TITLE = "Institutional Research Grant Program";
    private static final String FUNDING_AGENCY = "MSU Naawan - Internal Fund";

    private static final DateTimeFormatter LONG_DATE =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH_YEAR =
            DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final List<String> OBJECTIVES = List.of(
            "Assess the baseline conditions of the target sites and stakeholders",
            "Develop and pilot the intervention described in the approved workplan",
            "Document results and prepare recommendations for the partner local government unit");

    private static final String ABSTRACT_TEXT = """
            This study examined the conditions surrounding the project's target sites and the
            institutions that serve them. Baseline data were gathered through site visits,
            key-informant interviews and a review of municipal records. The results describe the
            current practices, the resources available to the community and the gaps that the
            project addresses. The project team then piloted the intervention set out in the
            approved workplan, documenting each activity, the participants and the immediate
            results. Outputs were validated with the partner barangay and municipal offices.
            Findings show that the intervention improved local capacity and produced the intended
            outputs within the approved budget and timeline. The terminal report recommends
            sustaining the activities through local ordinances and continued university extension
            support.""";

    private final UsabilitySeedStore store;
    private final UsabilitySeedSafety safety;
    private final UsabilityDocumentFactory documents;
    private final PasswordService passwordService;
    private final InstitutionalCredentialsService institutionalCredentialsService;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final DataSource dataSource;
    private final boolean enabled;

    private SeedState state;

    UsabilityDataSeeder(UsabilitySeedStore store, UsabilitySeedSafety safety,
            UsabilityDocumentFactory documents, PasswordService passwordService,
            InstitutionalCredentialsService institutionalCredentialsService,
            EntityManager entityManager, JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate, DataSource dataSource,
            @Value("${rpis.seed.usability.enabled:false}") boolean enabled) {
        this.store = store;
        this.safety = safety;
        this.documents = documents;
        this.passwordService = passwordService;
        this.institutionalCredentialsService = institutionalCredentialsService;
        this.entityManager = entityManager;
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.dataSource = dataSource;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.debug("Usability seeding is disabled (RPIS_SEED_USABILITY is not true).");
            return;
        }

        String database = safety.requireIsolatedDatabase("seed usability data");
        log.info("Usability seed starting against {} ({})", database, safety.describeTarget());

        Optional<PostgresAdvisoryLock> acquired;
        try {
            acquired = PostgresAdvisoryLock.tryAcquire(dataSource,
                    PostgresAdvisoryLock.PURPOSE_SYNTHETIC_SEED,
                    "usability synthetic data generation");
        } catch (RuntimeException exception) {
            throw new IllegalStateException(
                    "Could not acquire the usability seed advisory lock.", exception);
        }
        if (acquired.isEmpty()) {
            log.warn("Skipping the usability seed: another seed appears to be running.");
            return;
        }

        try (PostgresAdvisoryLock held = acquired.get()) {
            store.ensureSchema();
            if (store.alreadySeeded()) {
                log.info("Usability seed skipped: batch {} is already recorded.",
                        UsabilitySeedStore.BATCH_KEY);
                return;
            }

            verifyReferenceDataAndEmptyTarget();
            ensureSequences();

            this.state = new SeedState();
            SeedReport report;
            try {
                report = transactionTemplate.execute(status -> seedInTransaction());
            } catch (RuntimeException exception) {
                deleteOrphanFiles();
                throw new IllegalStateException(
                        "Usability seeding failed and was rolled back; no rows or files were kept.",
                        exception);
            }

            writeArtefacts(report);
            log.info("Usability seed complete: {} accounts, {} proposals, {} files.",
                    report.accountCount(), report.proposalCount(), store.files().size());
            log.info("Credential sheet: {}", store.credentialsLocation());
            log.info("Seed report:     {}", store.reportLocation());
        }
    }

    // --- Guards ---------------------------------------------------------------

    private void verifyReferenceDataAndEmptyTarget() {
        List<String> expected = List.of(DRAFT, FOR_REVIEW, ENDORSED, UNDER_REVIEW, REC_APPROVED,
                FOR_OC_APPROVAL, FOR_OVCAF_APPROVAL, READY_FOR_RELEASE, APPROVED, COMPLETED,
                RETURNED_TO_RPS, RPS_RETURNED, REVISION, PENDING_REVISION, REJECTED);
        List<String> present = jdbcTemplate.queryForList("SELECT code FROM proposal_statuses",
                String.class);
        List<String> missing = expected.stream().filter(code -> !present.contains(code)).toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("rpis_usability is missing proposal statuses "
                    + missing + "; run scripts/setup-usability-db.ps1 first.");
        }

        Integer agencies = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM cooperating_agencies", Integer.class);
        if (agencies == null || agencies == 0) {
            throw new IllegalStateException(
                    "cooperating_agencies is empty; the reference data copy did not run.");
        }
        Integer agendas = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM priority_agendas", Integer.class);
        if (agendas == null || agendas == 0) {
            throw new IllegalStateException(
                    "priority_agendas is empty; the reference data copy did not run.");
        }

        for (String table : List.of("users", "proposals", "proposal_announcements",
                "endorsement_requests", "certifications", "quarterly_progress_reports")) {
            Integer rows = jdbcTemplate.queryForObject("SELECT count(*) FROM " + table,
                    Integer.class);
            if (rows != null && rows > 0) {
                throw new IllegalStateException("rpis_usability." + table + " already contains "
                        + rows + " rows; the seeder only runs against an empty target.");
            }
        }
    }

    private void ensureSequences() {
        jdbcTemplate.execute("CREATE SEQUENCE IF NOT EXISTS proposal_code_seq START 1");
        jdbcTemplate.execute("CREATE SEQUENCE IF NOT EXISTS endorsement_code_seq START 1");
    }

    // --- Transaction ----------------------------------------------------------

    private SeedReport seedInTransaction() {
        SeedActors actors = seedAccounts();
        List<ProposalAnnouncement> calls = seedAnnouncements();
        List<SeedProposal> proposals = seedProposals(actors, calls);
        seedEndorsements(actors, proposals);
        seedVersionsAndReviews(actors, proposals);
        seedOvcafValidations(actors, proposals);
        seedReports(proposals);
        seedNotifications(actors, proposals, calls);
        seedActivityLogs(actors, calls);

        entityManager.flush();
        entityManager.clear();
        patchTimestamps();
        advanceSequences();
        store.flushRegistrations();
        store.recordBatch(summary(proposals));

        return new SeedReport(state.credentials, buildReport(proposals),
                state.credentials.size(), proposals.size());
    }

    // --- Accounts -------------------------------------------------------------

    private SeedActors seedAccounts() {
        state.passwordHash = passwordService.hash(SHARED_PASSWORD);

        List<SeedProponent> proponents = new ArrayList<>();
        for (int i = 0; i < PROPONENT_COUNT; i++) {
            String status = proponentStatus(i);
            String college = UsabilityCatalog.college(i);
            String department = UsabilityCatalog.department(college, i);
            User user = createUser(i, "PROPONENT", status, null, department,
                    UsabilityCatalog.designation(i), UsabilityCatalog.specialization(college, i),
                    420 - i * 3);
            proponents.add(new SeedProponent(user, college, department, i));
            state.credentials.add(new UsabilitySeedStore.Credential("PROPONENT", status,
                    user.getName(), user.getEmail(), SHARED_PASSWORD,
                    "Synthetic " + college + " proponent."));
        }
        List<SeedProponent> approved = proponents.stream()
                .filter(p -> "APPROVED".equals(p.user().getStatus()))
                .toList();
        if (approved.size() != APPROVED_PROPONENTS) {
            throw new IllegalStateException("Expected " + APPROVED_PROPONENTS
                    + " approved proponents, built " + approved.size() + ".");
        }

        List<User> deans = new ArrayList<>();
        for (int i = 0; i < UsabilityCatalog.COLLEGES.size(); i++) {
            int slot = DEAN_SLOT + i;
            String college = UsabilityCatalog.college(slot);
            User dean = createUser(slot, "DEAN", "APPROVED", college,
                    "Office of the Dean", "Dean", "Research administration", 480);
            dean.setDeanStatus("ACTIVE");
            String path = documents.signature(dean.getName());
            state.createdFiles.add(path);
            store.registerFile(path);
            dean.setSignatureFileName("signature.png");
            dean.setSignatureFilePath(path);
            entityManager.flush();
            registerUser(dean);
            state.credentials.add(new UsabilitySeedStore.Credential("DEAN", "APPROVED",
                    dean.getName(), dean.getEmail(), SHARED_PASSWORD,
                    "Dean of " + college + "."));
            deans.add(dean);
        }

        User rpsAdmin = createUser(RPS_ADMIN_SLOT, "RPS_ADMIN", "APPROVED", null,
                "Office of Research and Publication Services",
                "Director, Research and Publication Services", "Research administration", 520);
        User rpsStaffOne = createUser(106, "RPS_STAFF", "APPROVED", null,
                "Office of Research and Publication Services", "Research Staff",
                "Proposal review and grants administration", 500);
        User rpsStaffTwo = createUser(107, "RPS_STAFF", "APPROVED", null,
                "Office of Research and Publication Services", "Senior Research Staff",
                "Proposal review and grants administration", 500);
        User ovcrige = createUser(108, "OVCRIGE", "APPROVED", null,
                "Office of the Vice Chancellor for Research, Innovation and Extension",
                "Vice Chancellor for Research, Innovation and Extension",
                "Research and extension governance", 540);
        User rec = createUser(109, "REC", "APPROVED", null, "Research Ethics Committee",
                "Chairperson, Research Ethics Committee", "Research ethics review", 530);
        User ovcaf = createUser(110, "OVCAF", "APPROVED", null,
                "Office of the Vice Chancellor for Administration and Finance",
                "Vice Chancellor for Administration and Finance",
                "Budget and finance administration", 540);
        User oc = createUser(111, "OC", "APPROVED", null, "Office of the Chancellor",
                "Chancellor", "University governance", 560);

        for (User user : List.of(rpsAdmin, rpsStaffOne, rpsStaffTwo, ovcrige, rec, ovcaf, oc)) {
            state.credentials.add(new UsabilitySeedStore.Credential(user.getRole(), "APPROVED",
                    user.getName(), user.getEmail(), SHARED_PASSWORD,
                    user.getDesignation() + "."));
        }

        Map<String, User> deanByCollege = new LinkedHashMap<>();
        deans.forEach(dean -> deanByCollege.put(dean.getAssignedCollege(), dean));

        for (User dean : deans) {
            DeanAssignment assignment = new DeanAssignment();
            assignment.setUserId(dean.getId());
            assignment.setDeanName(dean.getName());
            assignment.setDeanEmail(dean.getEmail());
            assignment.setAssignedCollege(dean.getAssignedCollege());
            assignment.setDesignation(dean.getDesignation());
            assignment.setStatus(DeanAssignment.STATUS_ACTIVE);
            assignment.setDateAssigned(LocalDateTime.now().minusDays(470)
                    .withHour(9).withMinute(15));
            assignment.setCreatedBy(rpsAdmin.getId());
            assignment.setCreatedByName(rpsAdmin.getName());
            entityManager.persist(assignment);
            register("dean_assignments", assignment.getId());
            state.activeAssignments++;
        }

        return new SeedActors(rpsAdmin, List.of(rpsStaffOne, rpsStaffTwo), ovcrige, rec, ovcaf,
                oc, deans, deanByCollege, proponents, approved);
    }

    /**
     * 84 approved, 10 awaiting approval and 6 rejected. The application defines no
     * inactive state for proponents and refuses to log in any account that is not
     * approved, so no other status is used.
     */
    private String proponentStatus(int index) {
        if (index < 10) {
            return "PENDING";
        }
        if (index < 16) {
            return "REJECTED";
        }
        return "APPROVED";
    }

    private User createUser(int slot, String role, String status, String college, String department,
            String designation, String specialization, int daysAgo) {
        User user = new User();
        String name = UsabilityCatalog.personName(slot);
        user.setName(name);
        user.setEmail(institutionalCredentialsService.availableEmailFor(name));
        user.setPassword(state.passwordHash);
        user.setRole(role);
        user.setStatus(status);
        user.setEmailVerified("APPROVED".equals(status));
        user.setMustChangePassword(false);
        user.setDepartmentOffice(department);
        user.setDesignation(designation);
        user.setSpecialization(specialization);
        user.setContactNumber("09" + (170000000L + slot * 37L));
        user.setDateRegistered(LocalDate.now().minusDays(Math.max(30, daysAgo)));
        if (college != null) {
            user.setAssignedCollege(college);
        }
        entityManager.persist(user);
        entityManager.flush();
        registerUser(user);
        return user;
    }

    private void registerUser(User user) {
        register("users", user.getId());
    }

    // --- Calls for proposals --------------------------------------------------

    private List<ProposalAnnouncement> seedAnnouncements() {
        LocalDate today = LocalDate.now();
        record Call(String name, LocalDate start, LocalDate end, String status) {
        }
        List<Call> calls = List.of(
                new Call("Institutional Research Grant Program 2026",
                        today.minusDays(300), today.minusDays(200), ProposalAnnouncement.STATUS_CLOSED),
                new Call("Coastal and Marine Research Call 2026",
                        today.minusDays(200), today.minusDays(110), ProposalAnnouncement.STATUS_CLOSED),
                new Call("Community Extension Research Call 2026",
                        today.minusDays(350), today.minusDays(250), ProposalAnnouncement.STATUS_CLOSED),
                new Call("Basic Education Research Call 2026",
                        today.minusDays(120), today.minusDays(60), ProposalAnnouncement.STATUS_CLOSED),
                new Call("Priority Agenda Research Call 2027",
                        today.minusDays(45), today.plusDays(45), ProposalAnnouncement.STATUS_ACTIVE),
                new Call("Fisheries Innovation Call 2027",
                        today.minusDays(30), today.plusDays(60), ProposalAnnouncement.STATUS_ACTIVE),
                new Call("Environmental Resilience Call 2027",
                        today.minusDays(20), today.plusDays(70), ProposalAnnouncement.STATUS_ACTIVE),
                new Call("Digital Transformation Research Call 2027",
                        today.minusDays(10), today.plusDays(80), ProposalAnnouncement.STATUS_ACTIVE),
                new Call("Agribusiness and Enterprise Call 2027",
                        today.minusDays(5), today.plusDays(90), ProposalAnnouncement.STATUS_ACTIVE),
                new Call("Indigenous Knowledge Research Call 2027",
                        today.plusDays(20), today.plusDays(120), ProposalAnnouncement.STATUS_DRAFT));

        List<ProposalAnnouncement> result = new ArrayList<>();
        for (int i = 0; i < calls.size(); i++) {
            Call call = calls.get(i);
            ProposalAnnouncement announcement = new ProposalAnnouncement();
            announcement.setName(call.name());
            announcement.setStartDate(call.start());
            announcement.setEndDate(call.end());
            announcement.setStatus(call.status());
            announcement.setFundingProgram(ProposalAnnouncement.FUNDING_PROGRAM_IFP);
            announcement.setPriorityAgendas(List.of(
                    UsabilityCatalog.AGENDA_KEYS.get(i % UsabilityCatalog.AGENDA_KEYS.size()),
                    UsabilityCatalog.AGENDA_KEYS.get((i + 2) % UsabilityCatalog.AGENDA_KEYS.size())));
            announcement.setAdditionalAnnouncement(
                    "Proposals are accepted through the RPIS portal. Please review the"
                            + " university research agenda and the submission checklist before"
                            + " filing.");
            entityManager.persist(announcement);
            register("proposal_announcements", announcement.getId());
            LocalDateTime createdAt = callCreatedAt(announcement);
            patch("proposal_announcements", "created_at", announcement.getId(), createdAt);
            patch("proposal_announcements", "updated_at", announcement.getId(), createdAt);
            state.callCreated.put(announcement, call.status());
            result.add(announcement);
        }
        entityManager.flush();
        return result;
    }

    /**
     * A call is created roughly ten days before it opens. The draft call opens in the
     * future, so its creation is clamped to yesterday: a call cannot be created after the
     * moment it is being read, and its CALL_CREATED activity entry must not be in the future.
     */
    private static LocalDateTime callCreatedAt(ProposalAnnouncement call) {
        LocalDateTime createdAt = call.getStartDate().minusDays(10).atTime(10, 0);
        LocalDateTime latestPast = LocalDateTime.now().minusDays(1)
                .withHour(10).withMinute(0).withSecond(0).withNano(0);
        return createdAt.isAfter(latestPast) ? latestPast : createdAt;
    }

    // --- Proposals ------------------------------------------------------------

    private List<SeedProposal> seedProposals(SeedActors actors, List<ProposalAnnouncement> calls) {
        List<String> statuses = new ArrayList<>();
        add(statuses, DRAFT, 12);
        add(statuses, FOR_REVIEW, 18);
        add(statuses, ENDORSED, 14);
        add(statuses, UNDER_REVIEW, 14);
        add(statuses, REC_APPROVED, 10);
        add(statuses, FOR_OC_APPROVAL, 10);
        add(statuses, FOR_OVCAF_APPROVAL, 10);
        add(statuses, APPROVED, 28);
        add(statuses, COMPLETED, 14);
        add(statuses, RETURNED_TO_RPS, 6);
        add(statuses, RPS_RETURNED, 4);
        add(statuses, REVISION, 4);
        add(statuses, PENDING_REVISION, 3);
        add(statuses, REJECTED, 3);
        Collections.shuffle(statuses, state.random);

        List<ProposalAnnouncement> usableCalls = calls.stream()
                .filter(call -> !ProposalAnnouncement.STATUS_DRAFT.equals(call.getStatus()))
                .toList();
        List<CooperatingAgency> agencies = entityManager.createQuery(
                "SELECT a FROM CooperatingAgency a ORDER BY a.id", CooperatingAgency.class)
                .getResultList();

        List<SeedProposal> result = new ArrayList<>();
        for (int i = 0; i < PROPOSAL_COUNT; i++) {
            String status = statuses.get(i);
            SeedProponent owner = actors.approvedProponents()
                    .get(i % actors.approvedProponents().size());
            ProposalAnnouncement call = usableCalls.get(i % usableCalls.size());
            String title = UsabilityCatalog.projectTitle(i);
            UsabilityCatalog.Site site = UsabilityCatalog.site(i);
            User dean = actors.deanByCollege().get(owner.college());

            int revision = REVISION.equals(status) || PENDING_REVISION.equals(status) ? 1 : 0;
            int ageBase = ageBase(status);
            int spread = state.random.nextInt(Math.max(1, ageBase / 3));
            LocalDateTime createdAt = LocalDateTime.now().minusDays(ageBase + spread)
                    .withHour(8 + state.random.nextInt(9))
                    .withMinute(state.random.nextInt(60))
                    .withSecond(0).withNano(0);
            LocalDateTime lastActivity = COMPLETED.equals(status)
                    ? LocalDateTime.now().minusDays(90 + state.random.nextInt(60))
                    : LocalDateTime.now().minusHours(6).minusDays(state.random.nextInt(5));
            if (!lastActivity.isAfter(createdAt.plusDays(1))) {
                lastActivity = createdAt.plusDays(1);
            }

            // Both routing paths are represented: OVCRIGE sends some proposals through
            // OVCAF for budget validation and others straight to the Chancellor's Office.
            boolean viaOvcaf = routesViaOvcaf(status, i);
            List<String> chain = chainFor(status, viaOvcaf);
            LocalDateTime[] times = timeline(createdAt, lastActivity, chain.size());
            LocalDateTime submittedAt = firstTime(chain, times, FOR_REVIEW);
            LocalDateTime endorsedAt = firstTime(chain, times, ENDORSED);

            LocalDate startDate = COMPLETED.equals(status)
                    ? createdAt.toLocalDate().plusDays(45)
                    : createdAt.toLocalDate().plusDays(20);
            LocalDate endDate;
            int durationMonths;
            if (COMPLETED.equals(status)) {
                endDate = LocalDate.now().minusDays(45);
                durationMonths = (int) Math.max(6, ChronoUnit.MONTHS.between(startDate, endDate));
            } else {
                durationMonths = 6 + state.random.nextInt(4) * 6;
                endDate = startDate.plusMonths(durationMonths);
            }

            Proposal proposal = new Proposal();
            proposal.setProposalCode(String.format("%03d", i + 1));
            proposal.setRevisionNumber(revision);
            proposal.setDocumentId(String.format("MSUN-ORPS-DA-%03d-%d-REV%02d",
                    i + 1, createdAt.getYear(), revision));
            proposal.setProponent(owner.user());
            proposal.setProposalAnnouncementId(call.getId());
            proposal.setProgramTitle(PROGRAM_TITLE);
            proposal.setProjectTitle(title);
            proposal.setProjectLeader(owner.user().getName());
            proposal.setDuration(String.valueOf(durationMonths));
            proposal.setStartDate(startDate);
            proposal.setEndDate(endDate);
            proposal.setCollege(owner.college());
            proposal.setAddress(site.barangay() + ", " + site.municipality() + ", "
                    + site.province());
            proposal.setAddressCountry("Philippines");
            proposal.setAddressRegion("Region X - Northern Mindanao");
            proposal.setAddressProvince(site.province());
            proposal.setAddressDistrict("2nd District");
            proposal.setAddressMunicipality(site.municipality());
            proposal.setAddressBarangay(site.barangay());
            proposal.setContactType("EMAIL_ADDRESS");
            proposal.setContactValue(owner.user().getEmail());
            proposal.setResearchType(i % 2 == 0 ? "Basic" : "Applied");
            proposal.setInnovationGoals(UsabilityCatalog.QUALIFIERS.get(i % 6));
            proposal.setSectorRelevance("Fisheries, environment, education and local enterprise");
            proposal.setSdg(List.of(sdgFor(i)));
            proposal.setExecutiveSummary("This proposal addresses the priority needs of "
                    + site.municipality() + " through " + UsabilityCatalog.topic(i)
                    + ". It combines baseline assessment, pilot implementation and"
                    + " documentation of results with the partner local government unit.");
            proposal.setRationale("Local stakeholders identified this concern in the"
                    + " municipal research agenda. The project responds to that agenda and to"
                    + " the university's extension mandate.");
            proposal.setFramework("The project follows a participatory action research design"
                    + " with baseline, implementation and evaluation phases.");
            proposal.setObjectivesGeneral("To improve local capacity through "
                    + UsabilityCatalog.topic(i) + " in " + site.municipality() + ".");
            proposal.setObjectivesSpecific(String.join("\n",
                    "- " + OBJECTIVES.get(0),
                    "- " + OBJECTIVES.get(1),
                    "- " + OBJECTIVES.get(2)));
            proposal.setReview("Proposal reviewed at the college level.");
            proposal.setProjectLeaderSex(owner.index() % 2 == 0 ? "Female" : "Male");
            proposal.setMethodology("Mixed-methods design using surveys, focus group discussions,"
                    + " site observation and secondary data from municipal records.");
            proposal.setTechnologyTrl("3");
            proposal.setOutputs("Baseline report, workplan, quarterly progress reports and a"
                    + " terminal report with policy recommendations.");
            proposal.setOutcomes("Improved local capacity and documented evidence for local"
                    + " planning.");
            proposal.setImpactEconomic("Additional household income from improved practices.");
            proposal.setImpactSocial("Stronger community participation and local partnerships.");
            proposal.setBeneficiaries("Residents, local government unit staff and partner"
                    + " people's organizations.");
            proposal.setSustainability("Activities are turned over to the partner barangay and"
                    + " municipal office with university extension support.");
            proposal.setReferencesText("Municipal profile and research agenda, partner barangay"
                    + " records, and related studies.");
            proposal.setOtherProjectsNumber("1");
            // needsBudget records OVCRIGE's routing decision: TRUE when it forwarded the
            // proposal to OVCAF for budget validation, FALSE when it forwarded it straight
            // to the Chancellor's Office, and null while routing has not happened yet.
            proposal.setNeedsBudget(needsBudgetFor(chain));

            if (submittedAt != null) {
                proposal.setSubmittedAt(submittedAt);
                proposal.setSubmittedByDate(LONG_DATE.format(submittedAt.toLocalDate()));
            }
            proposal.setSubmittedByName(owner.user().getName());
            proposal.setSubmittedByDesignation(owner.user().getDesignation());
            if (endorsedAt != null) {
                proposal.setEndorsedAt(endorsedAt);
                proposal.setEndorsedByDate(LONG_DATE.format(endorsedAt.toLocalDate()));
                proposal.setEndorsedByName(dean.getName());
                proposal.setEndorsedByDesignation("Dean");
            }

            applyReturnFields(proposal, status, actors, times[times.length - 1]);
            applyReviewFields(proposal, status, actors);

            if (List.of(APPROVED, COMPLETED).contains(status)) {
                LocalDate issued = times[times.length - 1].toLocalDate().minusDays(1);
                String soNumber = String.format("SO No. %02d, s. %d", i + 1,
                        times[times.length - 1].getYear());
                String path = documents.specialOrder(soNumber, title, owner.user().getName(),
                        owner.college(), issued);
                state.createdFiles.add(path);
                store.registerFile(path);
                proposal.setSoNumber(soNumber);
                proposal.setSoFileName("special-order.pdf");
                proposal.setSoFilePath(path);
                proposal.setSoUploadedAt(times[times.length - 1].plusHours(2));
            }

            proposal.setStatus(status);
            addChildren(proposal, site);
            entityManager.persist(proposal);
            register("proposals", proposal.getId());
            // Hibernate's @CreationTimestamp/@UpdateTimestamp overwrite in-memory values, so
            // the back-dated timeline is applied with a direct SQL patch after the flush.
            patch("proposals", "created_at", proposal.getId(), createdAt);
            patch("proposals", "updated_at", proposal.getId(), times[times.length - 1]);

            attachCooperatingAgencies(proposal, agencies, i);
            List<ProposalStatusHistory> history = new ArrayList<>();
            for (int step = 0; step < chain.size(); step++) {
                ProposalStatusHistory row = new ProposalStatusHistory();
                row.setProposal(proposal);
                row.setFromStatus(step == 0 ? null : chain.get(step - 1));
                row.setToStatus(chain.get(step));
                User actor = actorFor(chain.get(step), actors, owner.user(), dean, viaOvcaf);
                row.setActorUserId(actor.getId());
                row.setActorRole(actor.getRole());
                row.setActorName(actor.getName());
                row.setRemarks(historyRemarks(chain.get(step), viaOvcaf));
                row.setChangedAt(times[step]);
                row.setSource(ProposalStatusHistory.SOURCE_APPLICATION);
                entityManager.persist(row);
                register("proposal_status_history", row.getId());
                history.add(row);
            }

            result.add(new SeedProposal(proposal, status, owner, dean, chain, times, createdAt,
                    times[times.length - 1], submittedAt, endorsedAt, i, call));
        }

        entityManager.flush();
        return result;
    }

    private static void add(List<String> target, String status, int count) {
        for (int i = 0; i < count; i++) {
            target.add(status);
        }
    }

    private static LocalDateTime[] timeline(LocalDateTime createdAt, LocalDateTime lastActivity,
            int steps) {
        LocalDateTime[] times = new LocalDateTime[steps];
        if (steps == 1) {
            times[0] = createdAt;
            return times;
        }
        Duration span = Duration.between(createdAt, lastActivity);
        for (int step = 0; step < steps; step++) {
            times[step] = createdAt.plus(span.multipliedBy(step).dividedBy(steps - 1));
        }
        return times;
    }

    private static LocalDateTime firstTime(List<String> chain, LocalDateTime[] times,
            String status) {
        for (int i = 0; i < chain.size(); i++) {
            if (status.equals(chain.get(i))) {
                return times[i];
            }
        }
        return null;
    }

    /**
     * The status chain a seeded proposal travelled. After REC approval the second
     * OVCRIGE review decides the route: through OVCAF for budget validation and then to
     * the Chancellor's Office, or straight to the Chancellor's Office.
     */
    private static List<String> chainFor(String status, boolean viaOvcaf) {
        return switch (status) {
            case DRAFT -> List.of(DRAFT);
            case FOR_REVIEW -> List.of(DRAFT, FOR_REVIEW);
            case ENDORSED -> List.of(DRAFT, FOR_REVIEW, ENDORSED);
            case UNDER_REVIEW -> List.of(DRAFT, FOR_REVIEW, ENDORSED, UNDER_REVIEW);
            case REC_APPROVED -> List.of(DRAFT, FOR_REVIEW, ENDORSED, UNDER_REVIEW, REC_APPROVED);
            case FOR_OVCAF_APPROVAL -> List.of(DRAFT, FOR_REVIEW, ENDORSED, UNDER_REVIEW,
                    REC_APPROVED, FOR_OVCAF_APPROVAL);
            case FOR_OC_APPROVAL -> routedChain(viaOvcaf, FOR_OC_APPROVAL);
            case APPROVED -> routedChain(viaOvcaf, FOR_OC_APPROVAL, APPROVED);
            case COMPLETED -> routedChain(viaOvcaf, FOR_OC_APPROVAL, APPROVED, COMPLETED);
            case RETURNED_TO_RPS -> List.of(DRAFT, FOR_REVIEW, ENDORSED, UNDER_REVIEW,
                    RETURNED_TO_RPS);
            case RPS_RETURNED -> List.of(DRAFT, FOR_REVIEW, RPS_RETURNED);
            case REVISION -> List.of(DRAFT, FOR_REVIEW, ENDORSED, UNDER_REVIEW, REVISION);
            case PENDING_REVISION -> routedChain(viaOvcaf, FOR_OC_APPROVAL, PENDING_REVISION);
            case REJECTED -> List.of(DRAFT, FOR_REVIEW, ENDORSED, UNDER_REVIEW, REJECTED);
            default -> throw new IllegalStateException("Unsupported seed status: " + status);
        };
    }

    /** The chain through REC approval, OVCAF when routed there, and the given tail. */
    private static List<String> routedChain(boolean viaOvcaf, String... tail) {
        List<String> chain = new ArrayList<>(List.of(DRAFT, FOR_REVIEW, ENDORSED,
                UNDER_REVIEW, REC_APPROVED));
        if (viaOvcaf) chain.add(FOR_OVCAF_APPROVAL);
        chain.addAll(List.of(tail));
        return chain;
    }

    /**
     * Whether the seeded record shows OVCRIGE routing through OVCAF. Every proposal that
     * reached OVCAF must have been routed there, and the later stages alternate so both
     * paths are represented in the dashboard queues.
     */
    private static boolean routesViaOvcaf(String status, int index) {
        return switch (status) {
            case FOR_OVCAF_APPROVAL, PENDING_REVISION -> true;
            case FOR_OC_APPROVAL, APPROVED, COMPLETED -> index % 2 == 0;
            default -> true;
        };
    }

    /** OVCRIGE's recorded routing decision, or null while routing has not happened. */
    private static Boolean needsBudgetFor(List<String> chain) {
        if (chain.contains(FOR_OVCAF_APPROVAL)) return Boolean.TRUE;
        if (chain.contains(FOR_OC_APPROVAL)) return Boolean.FALSE;
        return null;
    }

    private static int ageBase(String status) {
        return switch (status) {
            case DRAFT -> 10;
            case FOR_REVIEW -> 25;
            case ENDORSED -> 40;
            case UNDER_REVIEW -> 55;
            case REC_APPROVED -> 70;
            case FOR_OVCAF_APPROVAL -> 85;
            case FOR_OC_APPROVAL -> 100;
            case APPROVED -> 150;
            case COMPLETED -> 480;
            case RETURNED_TO_RPS -> 60;
            case RPS_RETURNED -> 35;
            case REVISION -> 95;
            case PENDING_REVISION -> 110;
            case REJECTED -> 50;
            default -> 60;
        };
    }

    private static boolean chainIncludes(List<String> chain, String status) {
        return chain.contains(status);
    }

    private void applyReturnFields(Proposal proposal, String status, SeedActors actors,
            LocalDateTime lastActivity) {
        switch (status) {
            case RETURNED_TO_RPS -> {
                proposal.setReturnedByOffice("REC");
                proposal.setReturnKind("REJECTION");
                proposal.setReturnedByName(actors.rec().getName());
                proposal.setReturnedByUserId(actors.rec().getId());
                proposal.setReturnedAt(lastActivity.minusDays(2));
                proposal.setReturnRemarks("Returned to ORPS for consolidation of the review"
                        + " comments before the next committee deliberation.");
            }
            case RPS_RETURNED -> {
                proposal.setReturnedByOffice("RPS");
                proposal.setReturnKind("REVISION");
                proposal.setReturnedByName(actors.rpsStaff().get(0).getName());
                proposal.setReturnedByUserId(actors.rpsStaff().get(0).getId());
                proposal.setReturnedAt(lastActivity.minusDays(2));
                proposal.setReturnRemarks("Please complete the missing budget details and"
                        + " resubmit the proposal.");
                proposal.setRevisionDeadline(LocalDateTime.now().plusDays(14));
            }
            case REVISION -> {
                proposal.setReturnedByOffice("REC");
                proposal.setReturnKind("REVISION");
                proposal.setReturnedByName(actors.rec().getName());
                proposal.setReturnedByUserId(actors.rec().getId());
                proposal.setReturnedAt(lastActivity.minusDays(3));
                proposal.setReturnRemarks("The committee requires a revised methodology and an"
                        + " updated informed-consent procedure.");
                proposal.setRevisionDeadline(LocalDateTime.now().plusDays(10));
            }
            case PENDING_REVISION -> {
                proposal.setReturnedByOffice("OC");
                proposal.setReturnKind("REVISION");
                proposal.setReturnedByName(actors.oc().getName());
                proposal.setReturnedByUserId(actors.oc().getId());
                proposal.setReturnedAt(lastActivity.minusDays(4));
                proposal.setReturnRemarks("Please clarify the counterpart funding and resubmit"
                        + " for final approval.");
                proposal.setRevisionDeadline(LocalDateTime.now().plusDays(15));
            }
            case REJECTED -> {
                proposal.setReturnedByOffice("REC");
                proposal.setReturnKind("REJECTION");
                proposal.setReturnedByName(actors.rec().getName());
                proposal.setReturnedByUserId(actors.rec().getId());
                proposal.setReturnedAt(lastActivity.minusDays(2));
                proposal.setReturnRemarks("The proposal was not approved in its current form;"
                        + " the submitted data could not support the stated objectives.");
            }
            default -> {
                // No return fields for proposals that were never returned.
            }
        }
    }

    private static void applyReviewFields(Proposal proposal, String status, SeedActors actors) {
        if (List.of(REC_APPROVED, FOR_OC_APPROVAL, FOR_OVCAF_APPROVAL,
                APPROVED, COMPLETED, PENDING_REVISION).contains(status)) {
            proposal.setReviewedBy(actors.rec().getName());
            proposal.setReviewedByPosition("Chairperson, Research Ethics Committee");
            proposal.setRemarks("Reviewed by the Research Ethics Committee.");
        } else if (List.of(UNDER_REVIEW, RETURNED_TO_RPS, REJECTED, REVISION).contains(status)) {
            proposal.setReviewedBy(actors.rpsStaff().get(0).getName());
            proposal.setReviewedByPosition("Research Staff");
            proposal.setRemarks("Under review by the Office of Research and Publication"
                    + " Services.");
        }
    }

    private void addChildren(Proposal proposal, UsabilityCatalog.Site site) {
        ProposalSite proposalSite = new ProposalSite();
        proposalSite.setProposal(proposal);
        proposalSite.setCountry("Philippines");
        proposalSite.setRegion("Region X - Northern Mindanao");
        proposalSite.setProvince(site.province());
        proposalSite.setDistrict("2nd District");
        proposalSite.setMunicipality(site.municipality());
        proposalSite.setBarangay(site.barangay());
        proposal.getSites().add(proposalSite);

        ProposalPersonnel leader = new ProposalPersonnel();
        leader.setProposal(proposal);
        leader.setPosition("Project Leader");
        leader.setTimeDevoted("100%");
        leader.setResponsibilities("Overall coordination, technical supervision and reporting.");
        proposal.getPersonnel().add(leader);

        ProposalPersonnel assistant = new ProposalPersonnel();
        assistant.setProposal(proposal);
        assistant.setPosition("Research Assistant");
        assistant.setTimeDevoted("50%");
        assistant.setResponsibilities("Field data collection, encoding and documentation.");
        proposal.getPersonnel().add(assistant);

        ProposalBudget budget = new ProposalBudget();
        budget.setProposal(proposal);
        budget.setAgency(FUNDING_AGENCY);
        BigDecimal ps = new BigDecimal(120000);
        BigDecimal mooe = new BigDecimal(90000);
        BigDecimal eo = new BigDecimal(40000);
        budget.setPs(ps.toPlainString());
        budget.setMooe(mooe.toPlainString());
        budget.setEo(eo.toPlainString());
        budget.setTotal(ps.add(mooe).add(eo).toPlainString());
        proposal.getBudget().add(budget);

        ProposalLogFrame logFrame = new ProposalLogFrame();
        logFrame.setProposal(proposal);
        logFrame.setOutcome("Improved local capacity and documented evidence for planning.");
        logFrame.setOutput("Baseline report, pilot implementation and terminal report.");
        proposal.getLogFrames().add(logFrame);

        ProposalOtherProject other = new ProposalOtherProject();
        other.setProposal(proposal);
        other.setTitle("Municipal research agenda support project");
        other.setAgency("Partner municipal government");
        other.setInvolvement("Completed");
        proposal.getOtherProjects().add(other);

        for (int i = 0; i < 2; i++) {
            ProposalPriorityAgenda agenda = new ProposalPriorityAgenda();
            agenda.setProposal(proposal);
            agenda.setAgendaKey(UsabilityCatalog.AGENDA_KEYS.get(i));
            agenda.setSelected(true);
            agenda.setValue("Aligned with the " + UsabilityCatalog.AGENDA_KEYS.get(i)
                    + " priority agenda.");
            proposal.getPriorityAgendas().add(agenda);
        }

        ProposalLimitation limitation = new ProposalLimitation();
        limitation.setProposal(proposal);
        limitation.setLimitation("Field work is limited to the selected barangays.");
        limitation.setRemarks("Sites were chosen with the partner local government unit.");
        proposal.getLimitations().add(limitation);
    }

    private void attachCooperatingAgencies(Proposal proposal, List<CooperatingAgency> agencies,
            int index) {
        if (agencies.isEmpty()) {
            return;
        }
        int first = index % agencies.size();
        int second = (index + 3) % agencies.size();
        List<CooperatingAgency> selected = first == second
                ? List.of(agencies.get(first))
                : List.of(agencies.get(first), agencies.get(second));
        List<String> names = new ArrayList<>();
        for (CooperatingAgency agency : selected) {
            ProposalCooperatingAgency link = new ProposalCooperatingAgency();
            link.setProposal(proposal);
            link.setAgency(agency);
            entityManager.persist(link);
            register("proposal_cooperating_agencies", link.getId());
            names.add(agency.getName());
        }
        proposal.setCooperatingAgencies(String.join(", ", names));
    }

    /**
     * The office that performed each transition. After the REC approval, the second
     * OVCRIGE review routes the proposal: to OVCAF when budget validation is needed, or
     * straight to the Chancellor's Office.
     */
    private User actorFor(String chainStatus, SeedActors actors, User owner, User dean,
            boolean viaOvcaf) {
        return switch (chainStatus) {
            case DRAFT, FOR_REVIEW, COMPLETED -> owner;
            case ENDORSED -> dean;
            case UNDER_REVIEW, RPS_RETURNED -> actors.rpsStaff().get(0);
            case REC_APPROVED, REJECTED, RETURNED_TO_RPS, REVISION -> actors.rec();
            case FOR_OVCAF_APPROVAL -> actors.ovcrige();
            case FOR_OC_APPROVAL -> viaOvcaf ? actors.ovcaf() : actors.ovcrige();
            case PENDING_REVISION, APPROVED -> actors.oc();
            default -> owner;
        };
    }

    private static String historyRemarks(String chainStatus, boolean viaOvcaf) {
        return switch (chainStatus) {
            case DRAFT -> "Proposal drafted by the proponent.";
            case FOR_REVIEW -> "Proposal submitted to the Office of Research and Publication"
                    + " Services.";
            case ENDORSED -> "Endorsed by the college dean.";
            case UNDER_REVIEW -> "Received by ORPS for review.";
            case REC_APPROVED -> "Approved by the Research Ethics Committee.";
            case FOR_OC_APPROVAL -> viaOvcaf
                    ? "Budget approved by OVCAF; forwarded to the Office of the Chancellor."
                    : "Routed by OVCRIGE directly to the Office of the Chancellor.";
            case FOR_OVCAF_APPROVAL -> "Routed by OVCRIGE to the Office of the Vice Chancellor"
                    + " for Administration and Finance for budget validation.";
            case APPROVED -> "Approved for implementation.";
            case COMPLETED -> "Project marked completed.";
            case RETURNED_TO_RPS -> "Returned to ORPS.";
            case RPS_RETURNED -> "Returned to the proponent for revision.";
            case REVISION -> "Revision required by the Research Ethics Committee.";
            case PENDING_REVISION -> "Revision requested by the Office of the Chancellor.";
            case REJECTED -> "Not approved.";
            default -> "Status changed.";
        };
    }

    private static String sdgFor(int index) {
        return switch (index % 5) {
            case 0 -> "SDG 14 - Life Below Water";
            case 1 -> "SDG 15 - Life on Land";
            case 2 -> "SDG 4 - Quality Education";
            case 3 -> "SDG 8 - Decent Work and Economic Growth";
            default -> "SDG 11 - Sustainable Cities and Communities";
        };
    }

    // --- Endorsements ---------------------------------------------------------

    private void seedEndorsements(SeedActors actors, List<SeedProposal> proposals) {
        for (SeedProposal sp : proposals) {
            Proposal proposal = sp.proposal();
            if (chainIncludes(sp.chain(), ENDORSED)) {
                EndorsementRequest request = newEndorsementRequest(sp);
                String reference = request.getReferenceNumber();
                LocalDate decisionDate = sp.endorsedAt().toLocalDate();
                String path = documents.endorsementLetter(reference, sp.dean().getName(), "Dean",
                        sp.owner().college(), sp.owner().user().getName(),
                        proposal.getProjectTitle(), decisionDate);
                state.createdFiles.add(path);
                store.registerFile(path);

                request.setStatus(EndorsementRequest.STATUS_APPROVED);
                request.setDecidedByUserId(sp.dean().getId());
                request.setDecidedByName(sp.dean().getName());
                request.setDecidedByDesignation("Dean");
                request.setDecidedAt(sp.endorsedAt());
                request.setEndorsementDate(decisionDate);
                request.setLetterDocumentCode("END-" + reference);
                request.setLetterFileName("endorsement-letter.pdf");
                request.setLetterFilePath(path);
                request.setLetterVersion(1);
                request.setLetterGeneratedAt(sp.endorsedAt());
                request.setProposalId(proposal.getId());
                entityManager.persist(request);
                // Kept in memory for seedNotifications: the ENDORSEMENT notification stores
                // the endorsement request id in proposal_id, exactly like
                // EndorsementRequestService.notifyUser. Reading it straight back from the
                // database can miss rows that are persisted but not yet visible to a JPQL
                // query, which would leave the notification pointing at the proposal id.
                state.endorsementRequestIds.put(proposal.getId(), request.getId());
                register("endorsement_requests", request.getId());
                patch("endorsement_requests", "created_at", request.getId(), sp.createdAt());
                patch("endorsement_requests", "updated_at", request.getId(), sp.endorsedAt());
                state.endorsementApproved++;

                EndorsementLetterVersion version = new EndorsementLetterVersion();
                version.setEndorsementRequestId(request.getId());
                version.setVersionNumber(1);
                version.setDocumentCode(request.getLetterDocumentCode());
                version.setFileName("endorsement-letter.pdf");
                version.setFilePath(path);
                version.setGeneratedAt(sp.endorsedAt());
                version.setGeneratedByUserId(sp.dean().getId());
                version.setGeneratedByName(sp.dean().getName());
                entityManager.persist(version);
                register("endorsement_letter_versions", version.getId());
                patch("endorsement_letter_versions", "created_at", version.getId(),
                        sp.endorsedAt());
                event(request, EndorsementRequestEvent.TYPE_CREATED, actors, sp.owner().user(),
                        "PROPONENT", sp.createdAt());
                event(request, EndorsementRequestEvent.TYPE_APPROVED, actors, sp.dean(), "DEAN",
                        sp.endorsedAt());

                Certification certification = new Certification();
                certification.setProponent(sp.owner().user());
                certification.setEndorsementRequestId(request.getId());
                certification.setProposalId(proposal.getId());
                certification.setDocumentType(Certification.DOCUMENT_TYPE_ENDORSEMENT_LETTER);
                certification.setTitle("Endorsement Letter - " + proposal.getProjectTitle());
                certification.setFileName("endorsement-letter.pdf");
                certification.setFilePath(path);
                certification.setEndorsementDate(decisionDate);
                certification.setIssuingDeanName(sp.dean().getName());
                certification.setStatus(Certification.STATUS_ISSUED);
                entityManager.persist(certification);
                register("certifications", certification.getId());
                patch("certifications", "created_at", certification.getId(), sp.endorsedAt());

                request.setCertificationId(certification.getId());
                proposal.setEndorsementRequestId(request.getId());
            } else if (FOR_REVIEW.equals(sp.status())) {
                EndorsementRequest request = newEndorsementRequest(sp);
                request.setStatus(EndorsementRequest.STATUS_PENDING);
                entityManager.persist(request);
                register("endorsement_requests", request.getId());
                patch("endorsement_requests", "created_at", request.getId(), sp.submittedAt());
                patch("endorsement_requests", "updated_at", request.getId(), sp.submittedAt());
                event(request, EndorsementRequestEvent.TYPE_CREATED, actors, sp.owner().user(),
                        "PROPONENT", sp.submittedAt());
                state.endorsementPending++;
            }
        }

        // A few endorsement requests are still waiting with a dean, or were declined before
        // a proposal was created. They keep the dean's endorsement queue realistic.
        List<SeedProposal> donors = proposals.stream()
                .filter(sp -> FOR_REVIEW.equals(sp.status())).limit(6).toList();
        for (int i = 0; i < donors.size(); i++) {
            SeedProposal donor = donors.get(i);
            EndorsementRequest request = newEndorsementRequest(donor);
            if (i < 4) {
                request.setStatus(EndorsementRequest.STATUS_PENDING);
                state.endorsementPending++;
            } else {
                request.setStatus(EndorsementRequest.STATUS_REJECTED);
                request.setDecidedByUserId(donor.dean().getId());
                request.setDecidedByName(donor.dean().getName());
                request.setDecidedByDesignation("Dean");
                request.setDecidedAt(donor.createdAt().plusDays(4));
                request.setRejectionReason("The draft was withdrawn by the proponent before"
                        + " the college endorsement was completed.");
                state.endorsementRejected++;
            }
            entityManager.persist(request);
            register("endorsement_requests", request.getId());
            patch("endorsement_requests", "created_at", request.getId(),
                    donor.createdAt().plusDays(1));
            patch("endorsement_requests", "updated_at", request.getId(),
                    request.getDecidedAt() == null ? donor.createdAt().plusDays(1)
                            : request.getDecidedAt());
            event(request, EndorsementRequestEvent.TYPE_CREATED, actors, donor.owner().user(),
                    "PROPONENT", donor.createdAt().plusDays(1));
        }
        entityManager.flush();
    }

    private EndorsementRequest newEndorsementRequest(SeedProposal sp) {
        Long number = jdbcTemplate.queryForObject("SELECT nextval('endorsement_code_seq')",
                Long.class);
        EndorsementRequest request = new EndorsementRequest();
        request.setReferenceNumber(String.format("MSUN-ORPS-END-%03d-%d", number,
                sp.createdAt().getYear()));
        request.setProponent(sp.owner().user());
        request.setAssignedDean(sp.dean());
        request.setCollege(sp.owner().college());
        request.setDepartment(sp.owner().department());
        request.setProgramTitle(PROGRAM_TITLE);
        request.setProjectTitle(sp.proposal().getProjectTitle());
        request.setProposalAnnouncementId(sp.call().getId());
        request.setResearchSummary("Synthetic research summary for local usability testing.");
        request.setNotes("Submitted through the RPIS portal.");
        request.setSignatureFileName("signature.png");
        request.setSignatureFilePath(sp.dean().getSignatureFilePath());
        state.endorsementNumber = number;
        return request;
    }

    private void event(EndorsementRequest request, String type, SeedActors actors, User actor,
            String actorRole, LocalDateTime at) {
        EndorsementRequestEvent event = new EndorsementRequestEvent();
        event.setEndorsementRequestId(request.getId());
        event.setEventType(type);
        event.setActorId(actor.getId());
        event.setActorName(actor.getName());
        event.setActorRole(actorRole);
        event.setDetail("Synthetic endorsement event recorded for local usability testing.");
        event.setCreatedAt(at);
        entityManager.persist(event);
        register("endorsement_request_events", event.getId());
        patch("endorsement_request_events", "created_at", event.getId(), at);
    }

    // --- Versions and reviews -------------------------------------------------

    private void seedVersionsAndReviews(SeedActors actors, List<SeedProposal> proposals) {
        for (SeedProposal sp : proposals) {
            Proposal proposal = sp.proposal();
            LocalDateTime submission = sp.submittedAt() == null ? sp.createdAt()
                    : sp.submittedAt();

            ProposalVersion first = new ProposalVersion();
            first.setProposal(proposal);
            first.setVersionNumber(1);
            first.setDocumentId(proposal.getDocumentId());
            first.setStatus(FOR_REVIEW);
            first.setSubmittedBy(sp.owner().user());
            first.setSubmittedByName(sp.owner().user().getName());
            first.setSubmissionDate(submission);
            entityManager.persist(first);
            register("proposal_versions", first.getId());
            patch("proposal_versions", "created_at", first.getId(), submission);

            boolean revised = List.of(REVISION, PENDING_REVISION).contains(sp.status());
            if (revised) {
                first.setIsCurrent(false);
                ProposalVersion second = new ProposalVersion();
                second.setProposal(proposal);
                second.setVersionNumber(2);
                second.setDocumentId(proposal.getDocumentId());
                second.setStatus(sp.status());
                second.setSubmittedBy(sp.owner().user());
                second.setSubmittedByName(sp.owner().user().getName());
                second.setSubmissionDate(submission);
                second.setRevisionDate(sp.updatedAt());
                second.setRevisionRemarks("Revised per the reviewer's comments.");
                second.setIsCurrent(true);
                entityManager.persist(second);
                register("proposal_versions", second.getId());
                patch("proposal_versions", "created_at", second.getId(), sp.updatedAt());
            } else {
                first.setIsCurrent(true);
            }

            if (chainIncludes(sp.chain(), UNDER_REVIEW)) {
                String decision = RPS_RETURNED.equals(sp.status())
                        ? "REVISION_REQUIRED" : "APPROVED";
                review(actors.rpsStaff().get(0), "RPS_STAFF", sp, decision,
                        "Reviewed for completeness, budget soundness and alignment with the"
                                + " research agenda.");
            }
            if (chainIncludes(sp.chain(), REC_APPROVED)) {
                String decision = switch (sp.status()) {
                    case RETURNED_TO_RPS, REJECTED -> "REJECTED";
                    case REVISION -> "REVISION_REQUIRED";
                    default -> "APPROVED";
                };
                review(actors.rec(), "REC", sp, decision,
                        "Ethics review completed; comments recorded in the committee minutes.");
            }
            if (chainIncludes(sp.chain(), FOR_OC_APPROVAL)) {
                String decision = PENDING_REVISION.equals(sp.status())
                        ? "REVISION_REQUIRED" : "APPROVED";
                review(actors.oc(), "OC", sp, decision,
                        "Reviewed for institutional alignment and budget implications.");
            }
        }
        entityManager.flush();
    }

    private void review(User reviewer, String role, SeedProposal sp, String decision,
            String comments) {
        ProposalReview review = new ProposalReview();
        review.setProposal(sp.proposal());
        review.setReviewer(reviewer);
        review.setReviewerRole(role);
        review.setSoundnessSectorNeedScore(score());
        review.setSoundnessEffectiveSolutionScore(score());
        review.setSoundnessReasonableBudgetScore(score());
        review.setSoundnessDoableWorkplanScore(score());
        review.setSuitabilityCostEffectiveScore(score());
        review.setSuitabilityPartnersIdentifiedScore(score());
        review.setSuitabilityCommercializationScore(score());
        review.setSuitabilityTimelyUtilizationScore(score());
        review.setSignificanceEconomicImpactScore(score());
        review.setSignificanceSocialImpactScore(score());
        review.setSignificanceEnvironmentalImpactScore(score());
        review.setSignificanceSustainabilityScore(score());
        review.setCompetenceAlignmentScore(score());
        review.setCompetenceCollaborationScore(score());
        review.setCompetenceDeliverablesUnderstandingScore(score());
        review.setOverallComments(comments);
        review.setDecision(decision);
        LocalDateTime at = sp.submittedAt() == null ? sp.createdAt()
                : sp.submittedAt().plusDays(5);
        entityManager.persist(review);
        register("proposal_reviews", review.getId());
        patch("proposal_reviews", "created_at", review.getId(), at);
        state.reviews++;
    }

    private int score() {
        return 3 + state.random.nextInt(3);
    }

    // --- OVCAF ----------------------------------------------------------------

    private void seedOvcafValidations(SeedActors actors, List<SeedProposal> proposals) {
        for (SeedProposal sp : proposals) {
            if (!chainIncludes(sp.chain(), FOR_OVCAF_APPROVAL)) {
                continue;
            }
            OvcafValidation validation = new OvcafValidation();
            validation.setProposal(sp.proposal());
            validation.setValidatedBy(actors.ovcaf());
            validation.setValidatedAt(sp.updatedAt().minusDays(2));
            validation.setDecision("APPROVED_ENDORSED");
            validation.setRemarks("Budget documents are complete and the funding source is"
                    + " identified.");
            validation.setBudgetComplete(true);
            validation.setBudgetComputationCorrect(true);
            validation.setSupportingDocsComplete(true);
            validation.setExpensesReasonable(true);
            validation.setFundingSourceIdentified(true);
            validation.setComplianceVerified(true);
            if (List.of(APPROVED, COMPLETED).contains(sp.status())) {
                validation.setBudgetEndorsed(true);
                validation.setBudgetEndorsedAt(sp.updatedAt().minusDays(20));
                validation.setBudgetAuthorized(true);
                validation.setBudgetAuthorizedAt(sp.updatedAt().minusDays(15));
                validation.setFundsReleased(true);
                validation.setFundsReleasedAt(sp.updatedAt().minusDays(10));
                validation.setReleasedBy(actors.ovcaf().getId());
            }
            entityManager.persist(validation);
            register("ovcaf_validations", validation.getId());
            patch("ovcaf_validations", "created_at", validation.getId(),
                    sp.updatedAt().minusDays(3));
            state.ovcaf++;
        }
        entityManager.flush();
    }

    // --- Quarterly and terminal reports ---------------------------------------

    private void seedReports(List<SeedProposal> proposals) {
        int approvedWithSecondQuarter = 0;
        for (SeedProposal sp : proposals) {
            List<String> periods = new ArrayList<>();
            if (COMPLETED.equals(sp.status())) {
                periods.addAll(List.of("Q1", "Q2", "Q3", TERMINAL_PERIOD));
            } else if (APPROVED.equals(sp.status())) {
                periods.add("Q1");
                if (approvedWithSecondQuarter < 10) {
                    periods.add("Q2");
                    approvedWithSecondQuarter++;
                }
            }
            for (String period : periods) {
                seedReport(sp, period);
            }
        }
        if (approvedWithSecondQuarter != 10) {
            throw new IllegalStateException("Expected ten approved proposals with a second"
                    + " quarter report, built " + approvedWithSecondQuarter + ".");
        }
        entityManager.flush();
    }

    private void seedReport(SeedProposal sp, String period) {
        boolean terminal = TERMINAL_PERIOD.equals(period);
        Proposal proposal = sp.proposal();
        UsabilityCatalog.Site site = UsabilityCatalog.site(sp.index());
        LocalDate start = proposal.getStartDate();
        LocalDate end = proposal.getEndDate();
        LocalDate filed = switch (period) {
            case "Q1" -> start.plusDays(90);
            case "Q2" -> start.plusDays(180);
            case "Q3" -> start.plusDays(270);
            default -> end.plusDays(15);
        };
        LocalDateTime submittedAt = filed.atTime(15, 30);
        if (submittedAt.isAfter(LocalDateTime.now().minusDays(2))) {
            submittedAt = LocalDateTime.now().minusDays(2).withHour(15).withMinute(30);
        }

        QuarterlyProgressReport report = new QuarterlyProgressReport();
        report.setProposalId(proposal.getId());
        report.setPeriod(period);
        report.setYear(submittedAt.getYear());
        report.setStatus("SUBMITTED");
        report.setReportType(terminal
                ? QuarterlyProgressReportService.TYPE_TERMINAL
                : QuarterlyProgressReportService.TYPE_QUARTERLY);
        report.setProjectTitle(proposal.getProjectTitle());
        report.setProjectLeader(proposal.getProjectLeader());
        report.setLeaderGender(sp.owner().index() % 2 == 0 ? "Female" : "Male");
        report.setBaseStation("MSU at Naawan, Naawan, Misamis Oriental");
        report.setSitesOfImplementation(site.barangay() + ", " + site.municipality() + ", "
                + site.province());
        report.setProjectDuration(proposal.getDuration() + " months");
        report.setProjectStartDate(start);
        report.setProjectEndDate(end);
        report.setCatchUpPlan("Activities that slipped were moved to the next reporting"
                + " period with the agreement of the partner local government unit.");
        report.setProblemsConcerns("Weather disturbances delayed two field activities.");
        report.setSuggestedSolutions("Field schedules were adjusted and local enumerators were"
                + " engaged to recover the lost days.");
        report.setObjectives(objectivesFor(period));
        report.setOutputs(outputsFor(period));
        report.setCreatedBy(sp.owner().user().getId());
        report.setSubmittedBy(sp.owner().user().getId());
        report.setSubmittedAt(submittedAt);
        report.setProposalStatus(sp.status());

        String reference = "QPR-" + proposal.getProposalCode() + "-" + period;
        String workplanPath = documents.reportAttachment("PROJECT WORKPLAN", reference,
                proposal.getProjectTitle(), period, filed,
                "Workplan and accomplishment summary for the " + period + " reporting period.");
        state.createdFiles.add(workplanPath);
        store.registerFile(workplanPath);
        report.setWorkplanFileName("project-workplan.pdf");
        report.setWorkplanFilePath(workplanPath);
        report.setWorkplan(workplan(proposal, filed));

        if (terminal) {
            String terminalPath = documents.reportAttachment("TERMINAL REPORT", reference,
                    proposal.getProjectTitle(), TERMINAL_PERIOD, filed, ABSTRACT_TEXT);
            state.createdFiles.add(terminalPath);
            store.registerFile(terminalPath);
            report.setTerminalReportFileName("terminal-report.pdf");
            report.setTerminalReportFilePath(terminalPath);
            report.setTerminalReport(terminalReport(proposal, end));
            state.terminalReports++;
        } else {
            state.quarterlyReports++;
        }

        entityManager.persist(report);
        register("quarterly_progress_reports", report.getId());
        patch("quarterly_progress_reports", "created_at", report.getId(), submittedAt);
        patch("quarterly_progress_reports", "updated_at", report.getId(), submittedAt);
    }

    private static List<QuarterlyObjective> objectivesFor(String period) {
        List<QuarterlyObjective> objectives = new ArrayList<>();
        for (int i = 0; i < OBJECTIVES.size(); i++) {
            QuarterlyObjective objective = new QuarterlyObjective();
            objective.setObjective(OBJECTIVES.get(i));
            int target = 100 * (i + 1);
            int actual = 70 + i * 10;
            objective.setTarget(String.valueOf(target));
            objective.setActual(String.valueOf(actual));
            objective.setPercentagePeriod(String.valueOf(actual));
            objective.setPercentageCumulative(String.valueOf(Math.min(100, actual + 5)));
            objectives.add(objective);
        }
        return objectives;
    }

    private static List<QuarterlyOutput> outputsFor(String period) {
        List<QuarterlyOutput> outputs = new ArrayList<>();
        QuarterlyOutput first = new QuarterlyOutput();
        first.setOutputType("Technical report");
        first.setExpectedOutput("Baseline and progress report for " + period);
        first.setActualOutput("Progress report filed with ORPS");
        outputs.add(first);
        QuarterlyOutput second = new QuarterlyOutput();
        second.setOutputType("Community activity");
        second.setExpectedOutput("Two field activities per quarter");
        second.setActualOutput("Two field activities completed");
        outputs.add(second);
        return outputs;
    }

    private static WorkplanData workplan(Proposal proposal, LocalDate asOf) {
        WorkplanData data = new WorkplanData();
        data.setAsOf(asOf.toString());
        data.setProjectTitle(proposal.getProjectTitle());
        data.setProjectLeader(proposal.getProjectLeader());
        data.setProjectDuration(proposal.getDuration() + " months");
        List<WorkplanObjective> objectives = new ArrayList<>();
        for (int i = 0; i < OBJECTIVES.size(); i++) {
            WorkplanObjective objective = new WorkplanObjective();
            objective.setObjective(OBJECTIVES.get(i));
            List<String> months = new ArrayList<>();
            for (int month = 1; month <= 12; month++) {
                boolean active = month > i * 3 && month <= i * 3 + 6;
                months.add(active ? "X" : "");
            }
            objective.setMonths(months);
            objective.setTotal(String.valueOf(6));
            objectives.add(objective);
        }
        data.setObjectives(objectives);
        data.setRemarks("Workplan follows the approved proposal and the special order.");
        return data;
    }

    private static TerminalReportData terminalReport(Proposal proposal, LocalDate end) {
        TerminalReportData data = new TerminalReportData();
        data.setProgramTitle(PROGRAM_TITLE);
        data.setProjectTitle(proposal.getProjectTitle());
        data.setStudyTitle(proposal.getProjectTitle());
        data.setProjectTeam(proposal.getProjectLeader() + " and project staff");
        data.setCollaborators("Partner barangay and municipal offices");
        data.setImplementingAgencies("Mindanao State University at Naawan");
        data.setFundingAgencies(FUNDING_AGENCY);
        data.setSubmissionMonthYear(MONTH_YEAR.format(end.plusDays(15)));

        List<TerminalReportEntry> summaryRows = new ArrayList<>();
        summaryRows.add(entry("Project duration", proposal.getDuration() + " months", "1"));
        summaryRows.add(entry("Implementing college", proposal.getCollege(), "1"));
        summaryRows.add(entry("Funding source", FUNDING_AGENCY, "2"));
        data.setSummaryRows(summaryRows);
        data.setSummaryAccomplishmentsTitle("Summary of Accomplishments");

        List<TerminalReportObjective> summaryObjectives = new ArrayList<>();
        for (String objective : OBJECTIVES) {
            TerminalReportObjective item = new TerminalReportObjective();
            item.setObjective(objective);
            item.setAccomplishment("Completed and documented in the terminal report.");
            summaryObjectives.add(item);
        }
        data.setSummaryObjectives(summaryObjectives);
        data.setSummaryTotalBudget("PHP 250,000.00");
        data.setSummarySourceOfFunds(FUNDING_AGENCY);
        data.setAbstractText(ABSTRACT_TEXT);
        data.setKeywords("community research; local capacity; extension; sustainability");
        data.setAcknowledgment("The project team thanks the partner barangay and the municipal"
                + " research committee for their cooperation.");
        data.setTableOfContents(List.of(
                entry("1. Introduction", "", "1"),
                entry("2. Review of Related Literature", "", "3"),
                entry("3. Methodology", "", "5"),
                entry("4. Results and Discussion", "", "8"),
                entry("5. Conclusions and Recommendations", "", "12")));
        data.setListOfTables(List.of(
                entry("Table 1", "Summary of accomplishments", "2")));
        data.setListOfFigures(List.of(
                entry("Figure 1", "Project sites", "7")));
        data.setListOfGraphs(List.of(
                entry("Graph 1", "Participants by site", "9")));
        data.setListOfAppendices(List.of(
                entry("Appendix A", "Baseline instrument", "14")));
        data.setListOfAcronyms(List.of(
                entry("LGU", "Local Government Unit", ""),
                entry("ORPS", "Office of Research and Publication Services", "")));
        data.setIntroduction(section("The project was implemented to address the priority"
                + " needs identified by the partner local government unit."));
        data.setReviewOfLiterature(section("Related studies on community-based research and"
                + " local capacity building informed the design."));
        data.setMethodology(section("A mixed-methods design combined surveys, interviews, site"
                + " observation and document review."));
        data.setResultsAndDiscussion(section("The intervention produced the intended outputs"
                + " and improved local capacity across the partner sites."));
        data.setConclusions(section("The project met its objectives. Sustaining the activities"
                + " through local ordinances is recommended."));
        data.setProblems(section("Weather disturbances and scheduling conflicts affected two"
                + " field activities, which were rescheduled."));
        data.setOutputs(section("Baseline report, workplan, quarterly reports and this"
                + " terminal report."));
        data.setUtilization(section("Results are used by the partner local government unit in"
                + " its annual planning and by the university in its extension agenda."));

        TerminalReportReference reference = new TerminalReportReference();
        reference.setAuthor("Project Team");
        reference.setYear(String.valueOf(end.getYear() - 1));
        reference.setTitle("Municipal research agenda and baseline profile");
        reference.setPlace("Naawan, Misamis Oriental");
        reference.setPages("1-40");
        data.setLiteratureCited(List.of(reference));

        TerminalReportAppendix appendix = new TerminalReportAppendix();
        appendix.setTitle("Appendix A. Baseline instrument");
        appendix.setText("Survey questionnaire and interview guide used during the baseline"
                + " assessment.");
        data.setAppendices(List.of(appendix));

        TerminalReportTable table = new TerminalReportTable();
        table.setCaption("Table 1. Summary of accomplishments");
        table.setNote("Synthetic data for local usability testing.");
        table.setColumns(List.of("Objective", "Accomplishment"));
        table.setRows(List.of(List.of(OBJECTIVES.get(0), "Completed"),
                List.of(OBJECTIVES.get(1), "Completed"),
                List.of(OBJECTIVES.get(2), "Completed")));
        data.setAppendixTables(List.of(table));
        return data;
    }

    private static TerminalReportEntry entry(String label, String detail, String page) {
        TerminalReportEntry entry = new TerminalReportEntry();
        entry.setLabel(label);
        entry.setDetail(detail);
        entry.setPage(page);
        return entry;
    }

    private static TerminalReportSection section(String text) {
        TerminalReportSection section = new TerminalReportSection();
        section.setText(text);
        section.setSubsections(new ArrayList<>());
        section.setTables(new ArrayList<>());
        return section;
    }

    // --- Notifications and activity logs --------------------------------------

    private void seedNotifications(SeedActors actors, List<SeedProposal> proposals,
            List<ProposalAnnouncement> calls) {
        for (SeedProposal sp : proposals) {
            if (DRAFT.equals(sp.status())) {
                continue;
            }
            Notification notification = new Notification();
            notification.setUser(sp.owner().user());
            notification.setMessage(proposalStatusMessage(sp.status()));
            notification.setTitle("Proposal status updated");
            notification.setType(notificationTypeFor(sp.status()));
            notification.setRecipientRole("PROPONENT");
            notification.setProposalId(sp.proposal().getId());
            notification.setProposalDocumentId(sp.proposal().getDocumentId());
            notification.setLinkedProposalId(sp.proposal().getId());
            notification.setIsRead(state.random.nextInt(100) < 60);
            entityManager.persist(notification);
            register("notifications", notification.getId());
            patch("notifications", "created_at", notification.getId(), sp.updatedAt());
            state.notifications++;
        }

        // An ENDORSEMENT notification stores the endorsement request id in proposal_id, the
        // same way EndorsementRequestService.notifyUser does, so clicking it opens that
        // request's review page for the Dean. seedEndorsements recorded the ids as it
        // persisted the requests.
        for (SeedProposal sp : proposals) {
            if (!chainIncludes(sp.chain(), ENDORSED)) {
                continue;
            }
            Long endorsementRequestId = state.endorsementRequestIds
                    .getOrDefault(sp.proposal().getId(), sp.proposal().getId());
            Notification notification = new Notification();
            notification.setUser(sp.dean());
            notification.setMessage("A proposal from " + sp.owner().user().getName()
                    + " is awaiting your endorsement.");
            notification.setTitle("Endorsement request");
            notification.setType(NotificationTypes.ENDORSEMENT);
            notification.setRecipientRole("DEAN");
            notification.setProposalId(endorsementRequestId);
            notification.setProposalDocumentId(sp.proposal().getDocumentId());
            notification.setLinkedProposalId(sp.proposal().getId());
            notification.setIsRead(true);
            entityManager.persist(notification);
            register("notifications", notification.getId());
            patch("notifications", "created_at", notification.getId(),
                    sp.createdAt().plusDays(1));
            state.notifications++;
        }

        for (SeedProposal sp : proposals) {
            if (!COMPLETED.equals(sp.status())) {
                continue;
            }
            Notification notification = new Notification();
            notification.setUser(actors.ovcrige());
            notification.setMessage("The project \"" + sp.proposal().getProjectTitle()
                    + "\" has submitted its terminal report and is marked completed.");
            notification.setTitle("Project completed");
            notification.setType(NotificationTypes.PROJECT_COMPLETION);
            notification.setRecipientRole("OVCRIGE");
            notification.setProposalId(sp.proposal().getId());
            notification.setLinkedProposalId(sp.proposal().getId());
            notification.setIsRead(false);
            entityManager.persist(notification);
            register("notifications", notification.getId());
            patch("notifications", "created_at", notification.getId(), sp.updatedAt());
            state.notifications++;
        }

        for (SeedProposal sp : proposals) {
            LocalDateTime forwardedAt = firstTime(sp.chain(), sp.times(), FOR_OC_APPROVAL);
            if (forwardedAt == null) {
                continue;
            }
            // OVCRIGE routed the proposal either through OVCAF for budget validation or
            // straight to the Chancellor's Office; the message names the office that sent it.
            boolean viaOvcaf = chainIncludes(sp.chain(), FOR_OVCAF_APPROVAL);
            Notification notification = new Notification();
            notification.setUser(actors.oc());
            notification.setMessage(viaOvcaf
                    ? "OVCAF approved the budget for \"" + sp.proposal().getProjectTitle()
                            + "\" and forwarded it for your final approval."
                    : "OVCRIGE forwarded \"" + sp.proposal().getProjectTitle()
                            + "\" to you for final approval.");
            notification.setTitle("Final Approval Required");
            notification.setType(NotificationTypes.APPROVAL);
            notification.setRecipientRole("OC");
            notification.setProposalId(sp.proposal().getId());
            notification.setProposalDocumentId(sp.proposal().getDocumentId());
            notification.setLinkedProposalId(sp.proposal().getId());
            // Only proposals still waiting at the OC are actionable; the rest were already
            // acted on when the seeded workflow moved them to a later stage.
            notification.setIsRead(!FOR_OC_APPROVAL.equals(sp.status()));
            entityManager.persist(notification);
            register("notifications", notification.getId());
            patch("notifications", "created_at", notification.getId(), forwardedAt);
            state.notifications++;
        }

        List<SeedProponent> approved = actors.approvedProponents();
        for (int i = 0; i < calls.size(); i++) {
            ProposalAnnouncement call = calls.get(i);
            if (ProposalAnnouncement.STATUS_DRAFT.equals(call.getStatus())) {
                // A draft call is not yet published, so proponents are not notified of it.
                continue;
            }
            Notification notification = new Notification();
            notification.setUser(approved.get(i % approved.size()).user());
            notification.setMessage("A new Call for Proposals is available: "
                    + call.getName() + ".");
            notification.setTitle("Call for Proposals");
            notification.setType(NotificationTypes.PROPOSAL_ANNOUNCEMENT);
            notification.setRecipientRole("PROPONENT");
            notification.setProposalAnnouncementId(call.getId());
            notification.setProposalAnnouncementName(call.getName());
            notification.setProposalAnnouncementStatus(call.getStatus());
            notification.setIsRead(i % 2 == 0);
            entityManager.persist(notification);
            register("notifications", notification.getId());
            patch("notifications", "created_at", notification.getId(),
                    callCreatedAt(call).plusHours(1));
            state.notifications++;
        }

        for (SeedProposal sp : proposals) {
            if (!COMPLETED.equals(sp.status())) {
                continue;
            }
            Notification notification = new Notification();
            notification.setUser(sp.owner().user());
            notification.setMessage("Your quarterly progress reports for \""
                    + sp.proposal().getProjectTitle() + "\" were received by ORPS.");
            notification.setTitle("Quarterly report received");
            notification.setType(NotificationTypes.QUARTERLY_REPORT);
            notification.setRecipientRole("PROPONENT");
            notification.setProposalId(sp.proposal().getId());
            notification.setLinkedProposalId(sp.proposal().getId());
            notification.setIsRead(true);
            entityManager.persist(notification);
            register("notifications", notification.getId());
            patch("notifications", "created_at", notification.getId(),
                    sp.updatedAt().minusDays(30));
            state.notifications++;
        }
        entityManager.flush();
    }

    private static String notificationTypeFor(String status) {
        return switch (status) {
            case ENDORSED -> NotificationTypes.ENDORSEMENT;
            case RETURNED_TO_RPS, RPS_RETURNED, REVISION, PENDING_REVISION ->
                    NotificationTypes.REVISION;
            case REJECTED -> NotificationTypes.REJECTION;
            case APPROVED -> NotificationTypes.APPROVAL;
            case COMPLETED -> NotificationTypes.PROJECT_COMPLETION;
            default -> NotificationTypes.PROPOSAL_UPDATE;
        };
    }

    private static String proposalStatusMessage(String status) {
        return switch (status) {
            case FOR_REVIEW -> "Your proposal was submitted to the Office of Research and"
                    + " Publication Services.";
            case ENDORSED -> "Your college dean endorsed your proposal.";
            case UNDER_REVIEW -> "Your proposal is now under review by the Office of Research"
                    + " and Publication Services.";
            case REC_APPROVED -> "Your proposal was approved by the Research Ethics Committee.";
            case FOR_OC_APPROVAL -> "Your proposal is awaiting approval by the Office of the"
                    + " Chancellor.";
            case FOR_OVCAF_APPROVAL -> "Your proposal is with the Office of the Vice Chancellor"
                    + " for Administration and Finance.";
            case APPROVED -> "Your proposal has been approved for implementation.";
            case COMPLETED -> "Your project has been marked completed.";
            case RETURNED_TO_RPS -> "Your proposal was returned to ORPS for consolidation.";
            case RPS_RETURNED -> "Your proposal was returned to you for revision.";
            case REVISION -> "Your proposal requires revision.";
            case PENDING_REVISION -> "Your proposal is pending revision.";
            case REJECTED -> "Your proposal was not approved.";
            default -> "Your proposal status changed to " + status + ".";
        };
    }

    private void seedActivityLogs(SeedActors actors, List<ProposalAnnouncement> calls) {
        for (SeedProponent proponent : actors.proponents()) {
            ActivityLog log = new ActivityLog();
            log.setUserId(actors.rpsAdmin().getId());
            log.setUserName(actors.rpsAdmin().getName());
            log.setAction(ActivityLog.ACTION_ACCOUNT_CREATED);
            log.setDescription("Account created for " + proponent.user().getName()
                    + " (" + proponent.user().getStatus() + ") by the local usability seeder.");
            log.setModule(ActivityLog.MODULE_USER_ACCOUNTS);
            log.setDetails("email=" + proponent.user().getEmail()
                    + "; role=PROPONENT; college=" + proponent.college());
            log.setStatus(ActivityLog.STATUS_SUCCESS);
            entityManager.persist(log);
            register("activity_logs", log.getId());
            patch("activity_logs", "created_at", log.getId(),
                    proponent.user().getDateRegistered().atTime(9, 30));
            state.activityLogs++;
        }
        for (User dean : actors.deans()) {
            ActivityLog log = new ActivityLog();
            log.setUserId(actors.rpsAdmin().getId());
            log.setUserName(actors.rpsAdmin().getName());
            log.setAction(ActivityLog.ACTION_DEAN_ASSIGNED);
            log.setDescription("Dean assigned to " + dean.getAssignedCollege() + ".");
            log.setModule(ActivityLog.MODULE_DEAN_ROLE_MANAGEMENT);
            log.setDetails("email=" + dean.getEmail());
            log.setStatus(ActivityLog.STATUS_SUCCESS);
            entityManager.persist(log);
            register("activity_logs", log.getId());
            patch("activity_logs", "created_at", log.getId(),
                    LocalDateTime.now().minusDays(470).withHour(9).withMinute(15));
            state.activityLogs++;
        }
        for (ProposalAnnouncement call : calls) {
            String status = state.callCreated.get(call);
            ActivityLog created = new ActivityLog();
            created.setUserId(actors.rpsAdmin().getId());
            created.setUserName(actors.rpsAdmin().getName());
            created.setAction(ActivityLog.ACTION_CALL_CREATED);
            created.setDescription("Call for Proposals created: " + call.getName() + ".");
            created.setModule(ActivityLog.MODULE_CALLS_FOR_PROPOSAL);
            created.setDetails("status=" + status);
            created.setStatus(ActivityLog.STATUS_SUCCESS);
            entityManager.persist(created);
            register("activity_logs", created.getId());
            patch("activity_logs", "created_at", created.getId(),
                    callCreatedAt(call));
            state.activityLogs++;

            if (ProposalAnnouncement.STATUS_ACTIVE.equals(status)) {
                ActivityLog opened = new ActivityLog();
                opened.setUserId(actors.rpsAdmin().getId());
                opened.setUserName(actors.rpsAdmin().getName());
                opened.setAction(ActivityLog.ACTION_CALL_OPENED);
                opened.setDescription("Call for Proposals opened: " + call.getName() + ".");
                opened.setModule(ActivityLog.MODULE_CALLS_FOR_PROPOSAL);
                opened.setStatus(ActivityLog.STATUS_SUCCESS);
                entityManager.persist(opened);
                register("activity_logs", opened.getId());
                patch("activity_logs", "created_at", opened.getId(),
                        call.getStartDate().atTime(8, 0));
                state.activityLogs++;
            } else if (ProposalAnnouncement.STATUS_CLOSED.equals(status)) {
                ActivityLog closed = new ActivityLog();
                closed.setUserId(actors.rpsAdmin().getId());
                closed.setUserName(actors.rpsAdmin().getName());
                closed.setAction(ActivityLog.ACTION_CALL_CLOSED);
                closed.setDescription("Call for Proposals closed: " + call.getName() + ".");
                closed.setModule(ActivityLog.MODULE_CALLS_FOR_PROPOSAL);
                closed.setStatus(ActivityLog.STATUS_SUCCESS);
                entityManager.persist(closed);
                register("activity_logs", closed.getId());
                patch("activity_logs", "created_at", closed.getId(),
                        call.getEndDate().atTime(17, 0));
                state.activityLogs++;
            }
        }
        entityManager.flush();
    }

    // --- Timestamps, sequences, registry --------------------------------------

    private void patch(String table, String column, Long id, LocalDateTime value) {
        if (id != null && value != null) {
            state.patches.add(new Patch(table, column, id, value));
        }
    }

    private void patchTimestamps() {
        Map<String, List<Object[]>> grouped = new LinkedHashMap<>();
        for (Patch patch : state.patches) {
            grouped.computeIfAbsent(patch.table() + "|" + patch.column(), key -> new ArrayList<>())
                    .add(new Object[] {patch.value(), patch.id()});
        }
        grouped.forEach((key, rows) -> {
            String[] parts = key.split("\\|");
            jdbcTemplate.batchUpdate("UPDATE " + parts[0] + " SET " + parts[1]
                    + " = ? WHERE id = ?", rows);
        });
    }

    private void advanceSequences() {
        jdbcTemplate.queryForObject("SELECT setval('proposal_code_seq', ?, true)", Long.class,
                (long) PROPOSAL_COUNT);
        jdbcTemplate.queryForObject("SELECT setval('endorsement_code_seq', ?, true)", Long.class,
                Math.max(1L, state.endorsementNumber));
    }

    private void register(String entity, Long id) {
        if (id != null) {
            store.registerRow(entity, id);
        }
    }

    private String summary(List<SeedProposal> proposals) {
        Map<String, Integer> statuses = statusCounts(proposals);
        return "accounts=" + state.credentials.size()
                + "; proposals=" + proposals.size()
                + "; endorsements=" + state.endorsementNumber
                + "; reports=" + (state.quarterlyReports + state.terminalReports)
                + "; notifications=" + state.notifications
                + "; activityLogs=" + state.activityLogs
                + "; statuses=" + statuses;
    }

    private static Map<String, Integer> statusCounts(List<SeedProposal> proposals) {
        Map<String, Integer> counts = new TreeMap<>();
        proposals.forEach(sp -> counts.merge(sp.status(), 1, Integer::sum));
        return counts;
    }

    private Map<String, Object> buildReport(List<SeedProposal> proposals) {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("batchKey", UsabilitySeedStore.BATCH_KEY);
        report.put("generatedAt", TIMESTAMP.format(LocalDateTime.now()));
        report.put("database", UsabilitySeedSafety.DATABASE_NAME);
        report.put("target", safety.describeTarget());
        report.put("sharedPassword", SHARED_PASSWORD);
        report.put("accounts", state.credentials.size());
        report.put("proponents", PROPONENT_COUNT);
        report.put("proposals", proposals.size());
        report.put("proposalStatuses", statusCounts(proposals));
        report.put("endorsementRequests", state.endorsementNumber);
        report.put("endorsementsApproved", state.endorsementApproved);
        report.put("endorsementsPending", state.endorsementPending);
        report.put("endorsementsRejected", state.endorsementRejected);
        report.put("reviews", state.reviews);
        report.put("ovcafValidations", state.ovcaf);
        report.put("quarterlyReports", state.quarterlyReports);
        report.put("terminalReports", state.terminalReports);
        report.put("notifications", state.notifications);
        report.put("activityLogs", state.activityLogs);
        report.put("deanAssignments", state.activeAssignments);
        report.put("files", store.files().size());
        report.put("tables", store.rowCounts());
        report.put("credentialsFile", store.credentialsLocation());
        report.put("reportFile", store.reportLocation());
        return report;
    }

    private void writeArtefacts(SeedReport report) {
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("Database", UsabilitySeedSafety.DATABASE_NAME);
        header.put("Target", safety.describeTarget());
        header.put("Generated", TIMESTAMP.format(LocalDateTime.now()));
        header.put("Shared password", SHARED_PASSWORD);
        header.put("Accounts", report.accountCount());
        try {
            store.writeCredentials(header, report.credentials());
            store.writeReport(report.report());
        } catch (IOException exception) {
            throw new IllegalStateException("The usability data was committed but the"
                    + " credential sheet or seed report could not be written. Run the cleanup"
                    + " before seeding again.", exception);
        }
    }

    private void deleteOrphanFiles() {
        for (String path : state.createdFiles) {
            try {
                store.deleteRegisteredFile(path);
            } catch (RuntimeException ignored) {
                log.warn("Could not delete an orphaned synthetic file: {}", path);
            }
        }
    }

    // --- Small types ----------------------------------------------------------

    record SeedProponent(User user, String college, String department, int index) {
    }

    record SeedActors(User rpsAdmin, List<User> rpsStaff, User ovcrige, User rec, User ovcaf,
            User oc, List<User> deans, Map<String, User> deanByCollege,
            List<SeedProponent> proponents, List<SeedProponent> approvedProponents) {
    }

    record SeedProposal(Proposal proposal, String status, SeedProponent owner, User dean,
            List<String> chain, LocalDateTime[] times, LocalDateTime createdAt,
            LocalDateTime updatedAt, LocalDateTime submittedAt, LocalDateTime endorsedAt,
            int index, ProposalAnnouncement call) {
    }

    record Patch(String table, String column, Long id, LocalDateTime value) {
    }

    record SeedReport(List<UsabilitySeedStore.Credential> credentials, Map<String, Object> report,
            int accountCount, int proposalCount) {
    }

    private static final class SeedState {
        private final Random random = new Random(RANDOM_SEED);
        private final List<String> createdFiles = new ArrayList<>();
        private final List<Patch> patches = new ArrayList<>();
        private final List<UsabilitySeedStore.Credential> credentials = new ArrayList<>();
        private final Map<ProposalAnnouncement, String> callCreated = new LinkedHashMap<>();
        private final Map<Long, Long> endorsementRequestIds = new HashMap<>();
        private String passwordHash;
        private long endorsementNumber;
        private int endorsementApproved;
        private int endorsementPending;
        private int endorsementRejected;
        private int reviews;
        private int ovcaf;
        private int quarterlyReports;
        private int terminalReports;
        private int notifications;
        private int activityLogs;
        private int activeAssignments;
    }
}
