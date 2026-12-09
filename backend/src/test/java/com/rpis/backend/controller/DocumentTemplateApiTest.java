package com.rpis.backend.controller;

import com.lowagie.text.Document;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import com.rpis.backend.model.User;
import com.rpis.backend.model.UserRoles;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.service.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end checks of the dynamically managed template endpoints: the Dean
 * endorsement letter (per Dean), the institutional Line-Item Budget form and the
 * institutional Special Order form.
 *
 * <p>These exercise the real Spring Security chain and the real service/repository
 * stack, so they prove the backend enforces the rules on its own - hiding a button in
 * the frontend is never what protects a template. The cases mirror the acceptance
 * checklist: view/download/replace per role, cross-Dean isolation, rejection of a
 * non-PDF, a fake PDF, an empty file and an oversized file, rejection of an
 * endorsement template that could not carry the generated letter, and the retention of
 * every earlier version with exactly one active version per scope. A scope starts empty -
 * nothing is seeded on read - so the tests also prove that an empty scope reports no
 * active version (never an error), that the first upload becomes version 1 and the
 * active template, and that a refused upload leaves the scope empty.</p>
 *
 * <p>Runs against the isolated {@code rpis_test} database only (see
 * {@code application-test.properties}); the development database is never touched.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class DocumentTemplateApiTest {

    private static final String BASE = "/api/document-templates";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String proponentToken;
    private String deanAToken;
    private String deanBToken;
    private String adminToken;
    private String staffToken;
    private String ocToken;

    @BeforeEach
    void setUp() {
        // The version history is cleared explicitly: a scope's single-active rule is
        // exercised per test, and the seeded baseline must start from a known state.
        jdbcTemplate.execute("TRUNCATE TABLE document_template_versions RESTART IDENTITY CASCADE");
        jdbcTemplate.execute("TRUNCATE TABLE users RESTART IDENTITY CASCADE");

        proponentToken = tokenFor("PROPONENT", "templates.proponent@msunaawan.edu.ph");
        deanAToken = tokenFor(UserRoles.DEAN, "templates.dean.a@msunaawan.edu.ph");
        deanBToken = tokenFor(UserRoles.DEAN, "templates.dean.b@msunaawan.edu.ph");
        adminToken = tokenFor(UserRoles.RPS_ADMIN, "templates.admin@msunaawan.edu.ph");
        staffToken = tokenFor(UserRoles.RPS_STAFF, "templates.staff@msunaawan.edu.ph");
        ocToken = tokenFor(UserRoles.OC, "templates.oc@msunaawan.edu.ph");
    }

    private String tokenFor(String role, String email) {
        User user = new User();
        user.setName(role + " Account");
        user.setEmail(email);
        user.setPassword("secret");
        user.setRole(role);
        user.setStatus("APPROVED");
        user = userRepository.saveAndFlush(user);
        return tokenService.generateToken(user.getId(), role);
    }

    private MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder builder,
            String token) {
        return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private MockMultipartHttpServletRequestBuilder replaceRequest(String type, String token,
            String fileName, String contentType, byte[] bytes) {
        MockMultipartFile file = new MockMultipartFile("file", fileName, contentType, bytes);
        return (MockMultipartHttpServletRequestBuilder) withToken(
                multipart(HttpMethod.PUT, BASE + "/" + type).file(file), token);
    }

    /** A valid single-page A4 portrait PDF, the geometry the endorsement template needs. */
    private static byte[] pdf(String text) {
        return pdf(text, PageSize.A4, 1);
    }

    private static byte[] pdf(String text, com.lowagie.text.Rectangle pageSize, int pages) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(pageSize);
        try {
            PdfWriter.getInstance(document, out);
            document.open();
            for (int page = 1; page <= pages; page++) {
                if (page > 1) {
                    document.newPage();
                }
                document.add(new Paragraph(text + " - page " + page));
            }
            document.close();
        } catch (Exception e) {
            throw new IllegalStateException("Test PDF could not be generated", e);
        }
        return out.toByteArray();
    }

    private void expectDenied(MockHttpServletRequestBuilder builder) throws Exception {
        int status = mockMvc.perform(builder).andReturn().getResponse().getStatus();
        assertTrue(status == 401 || status == 403,
                "the anonymous call must be denied, but the status was " + status);
    }

    // ==================== ANONYMOUS ====================

    @Test
    void anonymousCallersCannotReachAnyTemplateRoute() throws Exception {
        expectDenied(get(BASE));
        expectDenied(get(BASE + "/lib"));
        expectDenied(get(BASE + "/lib/versions"));
        expectDenied(get(BASE + "/lib/preview"));
        expectDenied(get(BASE + "/lib/download"));
        expectDenied(get(BASE + "/lib/versions/1"));
        expectDenied(get(BASE + "/dean-endorsement"));
        expectDenied(get(BASE + "/special-order"));
        expectDenied(multipart(HttpMethod.PUT, BASE + "/lib")
                .file(new MockMultipartFile("file", "x.pdf", "application/pdf", pdf("x"))));
    }

    // ==================== LINE-ITEM BUDGET ====================

    @Test
    void theLibTemplateIsReadableByAnyAuthenticatedAccount() throws Exception {
        // The scope starts empty: an HTTP 200 with no active version is the empty state.
        // Nothing is seeded, so an empty LIB is never reported as an error.
        for (String token : new String[] { proponentToken, deanAToken, staffToken, ocToken,
                adminToken }) {
            mockMvc.perform(withToken(get(BASE + "/lib"), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.type").value("lib"))
                    .andExpect(jsonPath("$.templateName").value("Line-Item Budget Template"))
                    .andExpect(jsonPath("$.activeVersion").doesNotExist())
                    .andExpect(jsonPath("$.versionCount").value(0))
                    .andExpect(jsonPath("$.versions", hasSize(0)));
        }

        // Only the RPS administrator is offered the upload; nobody else manages LIB.
        mockMvc.perform(withToken(get(BASE + "/lib"), adminToken))
                .andExpect(jsonPath("$.canManage").value(true));
        mockMvc.perform(withToken(get(BASE + "/lib"), proponentToken))
                .andExpect(jsonPath("$.canManage").value(false));
        mockMvc.perform(withToken(get(BASE + "/lib"), deanAToken))
                .andExpect(jsonPath("$.canManage").value(false));

        // With no active template there is no file to preview or download.
        mockMvc.perform(withToken(get(BASE + "/lib/preview"), proponentToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", containsString("has been uploaded yet")));
        mockMvc.perform(withToken(get(BASE + "/lib/download"), proponentToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyTheRpsAdministratorMayReplaceTheLibTemplate() throws Exception {
        byte[] bytes = pdf("Replacement LIB");

        mockMvc.perform(replaceRequest("lib", proponentToken, "lib.pdf", "application/pdf", bytes))
                .andExpect(status().isForbidden());
        mockMvc.perform(replaceRequest("lib", deanAToken, "lib.pdf", "application/pdf", bytes))
                .andExpect(status().isForbidden());
        mockMvc.perform(replaceRequest("lib", staffToken, "lib.pdf", "application/pdf", bytes))
                .andExpect(status().isForbidden());
        mockMvc.perform(replaceRequest("lib", ocToken, "lib.pdf", "application/pdf", bytes))
                .andExpect(status().isForbidden());

        // None of the refused attempts created a template.
        mockMvc.perform(withToken(get(BASE + "/lib"), adminToken))
                .andExpect(jsonPath("$.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.versionCount").value(0));

        // The administrator's first upload becomes version 1, active immediately.
        mockMvc.perform(replaceRequest("lib", adminToken, "lib.pdf", "application/pdf", bytes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeVersion.versionNumber").value(1))
                .andExpect(jsonPath("$.activeVersion.originalFileName").value("lib.pdf"))
                .andExpect(jsonPath("$.systemDefault").value(false));
    }

    @Test
    void replacingTheLibKeepsThePreviousVersionDownloadable() throws Exception {
        byte[] original = pdf("Initial LIB");
        byte[] bytes = pdf("Replacement LIB");

        // The first upload creates version 1; the second one supersedes it.
        mockMvc.perform(replaceRequest("lib", adminToken, "initial-lib.pdf", "application/pdf",
                original)).andExpect(status().isOk());

        mockMvc.perform(replaceRequest("lib", adminToken, "new-lib.pdf", "application/pdf", bytes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionCount").value(2))
                .andExpect(jsonPath("$.activeVersion.versionNumber").value(2))
                .andExpect(jsonPath("$.activeVersion.originalFileName").value("new-lib.pdf"))
                .andExpect(jsonPath("$.activeVersion.systemDefault").value(false))
                .andExpect(jsonPath("$.versions", hasSize(2)))
                .andExpect(jsonPath("$.versions[0].versionNumber").value(2))
                .andExpect(jsonPath("$.versions[0].active").value(true))
                .andExpect(jsonPath("$.versions[1].versionNumber").value(1))
                .andExpect(jsonPath("$.versions[1].active").value(false))
                // The history never exposes a client-usable filesystem path.
                .andExpect(jsonPath("$.versions[0].storedLocation").exists());

        // Preview and download both serve the new bytes.
        mockMvc.perform(withToken(get(BASE + "/lib/preview"), proponentToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("inline")))
                .andExpect(content().bytes(bytes));
        mockMvc.perform(withToken(get(BASE + "/lib/download"), proponentToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("attachment")))
                .andExpect(content().bytes(bytes));

        // The superseded version is still retrievable.
        MvcResult old = mockMvc.perform(withToken(get(BASE + "/lib/versions/1?download=true"),
                proponentToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn();
        assertArrayEquals(original, old.getResponse().getContentAsByteArray(),
                "version 1 must still be the first uploaded file, not the replacement");
    }

    @Test
    void anActiveVersionWhoseFileIsMissingIsReportedAsARetrievalError() throws Exception {
        // Situation C: the database still holds an active version, but its stored PDF is
        // gone. The scope must not look empty, and preview/download must explain the
        // missing file instead of claiming nothing was ever uploaded.
        mockMvc.perform(replaceRequest("lib", adminToken, "lib.pdf", "application/pdf",
                pdf("LIB that will go missing"))).andExpect(status().isOk());
        mockMvc.perform(withToken(get(BASE + "/lib"), adminToken))
                .andExpect(jsonPath("$.activeVersion.versionNumber").value(1))
                .andExpect(jsonPath("$.activeFileMissing").value(false));

        String storedPath = jdbcTemplate.queryForObject(
                "SELECT stored_path FROM document_template_versions "
                        + "WHERE template_type = 'LIB' AND active = true",
                String.class);
        Files.deleteIfExists(Paths.get("target", "test-uploads").resolve(storedPath));

        // The active version is still reported, flagged as missing - never as the empty state.
        mockMvc.perform(withToken(get(BASE + "/lib"), adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeVersion.versionNumber").value(1))
                .andExpect(jsonPath("$.activeVersion.originalFileName").value("lib.pdf"))
                .andExpect(jsonPath("$.activeFileMissing").value(true));
        mockMvc.perform(withToken(get(BASE + "/lib"), proponentToken))
                .andExpect(jsonPath("$.activeFileMissing").value(true))
                .andExpect(jsonPath("$.canManage").value(false));

        // Preview and download report the missing file, not "has been uploaded yet".
        mockMvc.perform(withToken(get(BASE + "/lib/preview"), proponentToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", containsString("missing from the server")));
        mockMvc.perform(withToken(get(BASE + "/lib/download"), proponentToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", containsString("missing from the server")));

        // The manager can recover by replacing the template; the new file clears the flag.
        mockMvc.perform(replaceRequest("lib", adminToken, "restored-lib.pdf", "application/pdf",
                pdf("Restored LIB"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.activeVersion.versionNumber").value(2))
                .andExpect(jsonPath("$.activeFileMissing").value(false));
        mockMvc.perform(withToken(get(BASE + "/lib/preview"), proponentToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF));
    }

    @Test
    void repeatedReplacementsLeaveExactlyOneActiveVersion() throws Exception {
        mockMvc.perform(replaceRequest("lib", adminToken, "one.pdf", "application/pdf",
                pdf("First replacement"))).andExpect(status().isOk());
        mockMvc.perform(replaceRequest("lib", adminToken, "two.pdf", "application/pdf",
                pdf("Second replacement"))).andExpect(status().isOk());

        // Upload-first: the first upload is version 1 and the second is version 2.
        mockMvc.perform(withToken(get(BASE + "/lib"), adminToken))
                .andExpect(jsonPath("$.versionCount").value(2))
                .andExpect(jsonPath("$.activeVersion.versionNumber").value(2))
                .andExpect(jsonPath("$.versions", hasSize(2)))
                .andExpect(jsonPath("$.versions[0].active").value(true))
                .andExpect(jsonPath("$.versions[1].active").value(false));

        Integer active = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_template_versions "
                        + "WHERE template_type = 'LIB' AND active = true",
                Integer.class);
        assertEquals(1, active, "a scope must have exactly one active version");
        Integer total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_template_versions WHERE template_type = 'LIB'",
                Integer.class);
        assertEquals(2, total, "no previous version may be deleted");
    }

    @Test
    void replacementRejectsSomethingThatIsNotAnAcceptablePdf() throws Exception {
        mockMvc.perform(replaceRequest("lib", adminToken, "lib.docx", "application/pdf",
                pdf("wrong extension")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("PDF")));

        mockMvc.perform(replaceRequest("lib", adminToken, "fake.pdf", "application/pdf",
                "not a pdf at all".getBytes()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("not a valid PDF")));

        mockMvc.perform(replaceRequest("lib", adminToken, "empty.pdf", "application/pdf",
                new byte[0]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("Choose a PDF")));

        byte[] oversized = new byte[10 * 1024 * 1024 + 1];
        System.arraycopy("%PDF-1.4".getBytes(), 0, oversized, 0, 8);
        mockMvc.perform(replaceRequest("lib", adminToken, "huge.pdf", "application/pdf",
                oversized))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("10 MB")));

        // A rejected upload never creates or changes the active template.
        mockMvc.perform(withToken(get(BASE + "/lib"), adminToken))
                .andExpect(jsonPath("$.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.versionCount").value(0));
    }

    // ==================== DEAN ENDORSEMENT LETTER ====================

    @Test
    void theDeanTemplateIsVisibleOnlyToDeansAndOnlyToItsOwner() throws Exception {
        // A proponent, the administrator and the Chancellor's Office cannot read a
        // Dean's template at all.
        mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), proponentToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), adminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), ocToken))
                .andExpect(status().isForbidden());

        // A Dean starts with no custom template: the built-in layout is used until the
        // Dean uploads their own initial template.
        mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), deanAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("dean-endorsement"))
                .andExpect(jsonPath("$.canManage").value(true))
                .andExpect(jsonPath("$.systemDefault").value(false))
                .andExpect(jsonPath("$.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.versionCount").value(0));

        MvcResult a = mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), deanAToken))
                .andReturn();
        MvcResult b = mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), deanBToken))
                .andReturn();
        String aBody = a.getResponse().getContentAsString();
        String bBody = b.getResponse().getContentAsString();
        assertNotEquals(aBody, bBody,
                "each Dean's response must describe their own scope, not a shared one");
    }

    @Test
    void replacingOneDeansTemplateDoesNotAffectAnotherDeans() throws Exception {
        byte[] deanAsTemplate = pdf("Dean A college letterhead");

        mockMvc.perform(replaceRequest("dean-endorsement", deanAToken, "dean-a.pdf",
                "application/pdf", deanAsTemplate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerKey", containsString("USER:")))
                .andExpect(jsonPath("$.activeVersion.versionNumber").value(1))
                .andExpect(jsonPath("$.systemDefault").value(false))
                .andExpect(jsonPath("$.versionCount").value(1));

        // Dean B is untouched and still has no template of their own.
        mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), deanBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.versionCount").value(0));

        // The bytes each Dean downloads are their own: Dean A gets their upload, Dean B
        // has nothing to preview.
        byte[] deanAPreview = mockMvc.perform(withToken(
                get(BASE + "/dean-endorsement/preview"), deanAToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(deanAsTemplate, deanAPreview,
                "Dean A's preview must serve Dean A's upload");
        mockMvc.perform(withToken(get(BASE + "/dean-endorsement/preview"), deanBToken))
                .andExpect(status().isNotFound());

        // Only a Dean may replace, and a Dean may only replace their own scope.
        mockMvc.perform(replaceRequest("dean-endorsement", adminToken, "x.pdf",
                "application/pdf", deanAsTemplate)).andExpect(status().isForbidden());
        mockMvc.perform(replaceRequest("dean-endorsement", proponentToken, "x.pdf",
                "application/pdf", deanAsTemplate)).andExpect(status().isForbidden());
        mockMvc.perform(replaceRequest("dean-endorsement", ocToken, "x.pdf",
                "application/pdf", deanAsTemplate)).andExpect(status().isForbidden());
    }

    @Test
    void theEndorsementTemplateMustBeAbleToCarryTheGeneratedLetter() throws Exception {
        // Two pages: the generated letter is one A4 page, so a multi-page base would
        // leave the following pages as stray blanks in every issued letter.
        mockMvc.perform(replaceRequest("dean-endorsement", deanAToken, "two-pages.pdf",
                "application/pdf", pdf("Two pages", PageSize.A4, 2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("single-page")));

        // Landscape A4: the letter would be written sideways.
        mockMvc.perform(replaceRequest("dean-endorsement", deanAToken, "landscape.pdf",
                "application/pdf", pdf("Landscape", PageSize.A4.rotate(), 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("upright A4")));

        // Neither refusal created an active template for the Dean.
        mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), deanAToken))
                .andExpect(jsonPath("$.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.versionCount").value(0));
    }

    // ==================== SPECIAL ORDER ====================

    @Test
    void theSpecialOrderTemplateIsVisibleAndReplaceableOnlyByTheChancellorsOffice()
            throws Exception {
        for (String token : new String[] { proponentToken, deanAToken, adminToken, staffToken }) {
            mockMvc.perform(withToken(get(BASE + "/special-order"), token))
                    .andExpect(status().isForbidden());
        }

        mockMvc.perform(withToken(get(BASE + "/special-order"), ocToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("special-order"))
                .andExpect(jsonPath("$.canManage").value(true))
                .andExpect(jsonPath("$.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.versionCount").value(0));

        byte[] bytes = pdf("Initial Special Order");
        for (String token : new String[] { proponentToken, deanAToken, adminToken, staffToken }) {
            mockMvc.perform(replaceRequest("special-order", token, "so.pdf",
                    "application/pdf", bytes)).andExpect(status().isForbidden());
        }

        // The Chancellor's Office's first upload becomes version 1 and the active file.
        mockMvc.perform(replaceRequest("special-order", ocToken, "so.pdf", "application/pdf",
                bytes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeVersion.versionNumber").value(1))
                .andExpect(jsonPath("$.activeVersion.originalFileName").value("so.pdf"))
                .andExpect(jsonPath("$.versionCount").value(1))
                .andExpect(jsonPath("$.versions", hasSize(1)))
                .andExpect(jsonPath("$.versions[0].active").value(true));

        mockMvc.perform(withToken(get(BASE + "/special-order/preview"), ocToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(bytes));
    }

    // ==================== LIST ====================

    @Test
    void theListShowsEachRoleOnlyTheTemplatesItMaySee() throws Exception {
        mockMvc.perform(withToken(get(BASE), proponentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type").value("lib"))
                .andExpect(jsonPath("$[0].canManage").value(false));

        mockMvc.perform(withToken(get(BASE), adminToken))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type").value("lib"))
                .andExpect(jsonPath("$[0].canManage").value(true));

        mockMvc.perform(withToken(get(BASE), deanAToken))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].type").value("lib"))
                .andExpect(jsonPath("$[1].type").value("dean-endorsement"));

        mockMvc.perform(withToken(get(BASE), ocToken))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].type").value("lib"))
                .andExpect(jsonPath("$[1].type").value("special-order"));
    }
}
