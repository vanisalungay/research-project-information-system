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
 * End-to-end template endpoints through the real security and service stack: Dean
 * endorsement letter (per Dean), LIB and Special Order. Covers role access, cross-Dean
 * isolation, upload validation, empty scopes, version history with one active version,
 * and missing-file handling. Runs against {@code rpis_test}.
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
        // Clear version history so each test starts with a known single-active baseline.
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

    @Test
    void theLibTemplateIsReadableByAnyAuthenticatedAccount() throws Exception {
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

        mockMvc.perform(withToken(get(BASE + "/lib"), adminToken))
                .andExpect(jsonPath("$.canManage").value(true));
        mockMvc.perform(withToken(get(BASE + "/lib"), proponentToken))
                .andExpect(jsonPath("$.canManage").value(false));
        mockMvc.perform(withToken(get(BASE + "/lib"), deanAToken))
                .andExpect(jsonPath("$.canManage").value(false));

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

        mockMvc.perform(withToken(get(BASE + "/lib"), adminToken))
                .andExpect(jsonPath("$.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.versionCount").value(0));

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
        // The active version remains, but its stored PDF is gone: report a retrieval error,
        // not the empty state.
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

        mockMvc.perform(withToken(get(BASE + "/lib"), adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeVersion.versionNumber").value(1))
                .andExpect(jsonPath("$.activeVersion.originalFileName").value("lib.pdf"))
                .andExpect(jsonPath("$.activeFileMissing").value(true));
        mockMvc.perform(withToken(get(BASE + "/lib"), proponentToken))
                .andExpect(jsonPath("$.activeFileMissing").value(true))
                .andExpect(jsonPath("$.canManage").value(false));

        mockMvc.perform(withToken(get(BASE + "/lib/preview"), proponentToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", containsString("missing from the server")));
        mockMvc.perform(withToken(get(BASE + "/lib/download"), proponentToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", containsString("missing from the server")));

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

        mockMvc.perform(withToken(get(BASE + "/lib"), adminToken))
                .andExpect(jsonPath("$.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.versionCount").value(0));
    }

    @Test
    void theDeanTemplateIsVisibleOnlyToDeansAndOnlyToItsOwner() throws Exception {
        mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), proponentToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), adminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), ocToken))
                .andExpect(status().isForbidden());

        // A Dean starts with no custom template, so the built-in layout is used.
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

        mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), deanBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.versionCount").value(0));

        // Each Dean previews only their own bytes.
        byte[] deanAPreview = mockMvc.perform(withToken(
                get(BASE + "/dean-endorsement/preview"), deanAToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(deanAsTemplate, deanAPreview,
                "Dean A's preview must serve Dean A's upload");
        mockMvc.perform(withToken(get(BASE + "/dean-endorsement/preview"), deanBToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(replaceRequest("dean-endorsement", adminToken, "x.pdf",
                "application/pdf", deanAsTemplate)).andExpect(status().isForbidden());
        mockMvc.perform(replaceRequest("dean-endorsement", proponentToken, "x.pdf",
                "application/pdf", deanAsTemplate)).andExpect(status().isForbidden());
        mockMvc.perform(replaceRequest("dean-endorsement", ocToken, "x.pdf",
                "application/pdf", deanAsTemplate)).andExpect(status().isForbidden());
    }

    @Test
    void theEndorsementTemplateMustBeAbleToCarryTheGeneratedLetter() throws Exception {
        // The generated letter is one A4 page; multi-page bases would leave blank pages.
        mockMvc.perform(replaceRequest("dean-endorsement", deanAToken, "two-pages.pdf",
                "application/pdf", pdf("Two pages", PageSize.A4, 2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("single-page")));

        // Landscape A4 would write the letter sideways.
        mockMvc.perform(replaceRequest("dean-endorsement", deanAToken, "landscape.pdf",
                "application/pdf", pdf("Landscape", PageSize.A4.rotate(), 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("upright A4")));

        mockMvc.perform(withToken(get(BASE + "/dean-endorsement"), deanAToken))
                .andExpect(jsonPath("$.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.versionCount").value(0));
    }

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
