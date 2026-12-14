package com.rpis.backend.dto;

import com.rpis.backend.model.GadChecklistData;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Data
public class ProposalRequest {
    private Long proponentId;
    private String programTitle;
    private String projectTitle;
    private String projectLeader;
    private String projectLeaderSex;
    private String duration;
    private String startDate; // Keep as String to avoid parsing exceptions, convert in service
    private String endDate;
    private String college;
    private String address;
    // Structured address of the "Address *" section (Create Proposal form,
    // section 01). Sent only by clients that have the split fields - a client
    // that predates them leaves them null and the saved address is preserved.
    private String addressCountry;
    private String addressRegion;
    private String addressProvince;
    private String addressDistrict;
    private String addressMunicipality;
    private String addressBarangay;
    // "Contact *" section: the chosen contact type (CONTACT_NUMBER or
    // EMAIL_ADDRESS) and its value.
    private String contactType;
    private String contactValue;
    // "Cooperating Agencies" section: the free-text value (kept for clients that
    // predate the checklist) and the ids of the agencies selected from the shared
    // directory. Null ids mean "this client does not use the directory" and leave
    // the stored selection untouched.
    private String cooperatingAgencies;
    private List<Long> cooperatingAgencyIds;
    private List<SiteDTO> sites;
    private String researchType;
    private Map<String, PriorityAgendaDTO> priorityAgenda;
    private String innovationGoals;
    private String sectorRelevance;
    private List<String> sdg;
    private String executiveSummary;
    private String rationale;
    private String framework;
    private String objectivesGeneral;
    private String objectivesSpecific;
    private String review;
    private String reviewFileName;
    private String methodology;
    private String roadmapFileName;
    private String technologyTrl;
    private String outputs;
    private String outcomes;
    private String impactEconomic;
    private String impactSocial;
    private String beneficiaries;
    private String beneficiariesFileName;
    /**
     * Display name of the endorsement document. The bytes are uploaded separately to
     * POST /api/proposals/{id}/endorsement-document; null leaves the stored name untouched.
     */
    private String endorsementFileName;
    // "Submitted By" / "Endorsed By": only typed values travel here (files use their own
    // endpoints). Null leaves the stored value untouched.
    private String submittedByName;
    private String submittedByDesignation;
    private String submittedByDate;
    private String endorsedByName;
    private String endorsedByDesignation;
    private String endorsedByDate;
    private String sustainability;
    private BigDecimal gadScore;
    private String gadFileName;
    // Section 19 (GAD Checklist 2): the responses and comments the proponent entered. The
    // backend recalculates the total, its interpretation and the completion state from the
    // responses, so this field is never trusted for the score. Null means "this client does
    // not edit the checklist" (e.g. a legacy client) and leaves the stored value untouched.
    private GadChecklistData gadChecklist;
    private List<LimitationDTO> limitationsTable;
    private String limitationsText;
    private String risks;
    // Section 21 (Risk Management Plan): structured risk entries. Null leaves stored rows
    // untouched; the legacy `risks` text is derived from these entries when present.
    private List<RiskManagementDTO> riskManagement;
    private List<LogFrameDTO> logFrame;
    // Section 23 (Literature Cited): plain-text rendering plus structured JSON for
    // reopening the reference builder. Null leaves the stored value untouched.
    private String referencesText;
    private String referencesJson;
    private List<ReferenceDTO> references;
    private List<PersonnelDTO> personnel;
    private List<BudgetDTO> budget;
    private String otherProjectsNumber;
    private List<OtherProjectDTO> otherProjects;
    // Call for Proposal selected in step 1. When sent, the proposal attaches only to
    // that call; null falls back to the currently active announcement.
    private Long proposalAnnouncementId;
    private String status;

    @Data
    public static class SiteDTO {
        private String country;
        private String region;
        private String province;
        private String district;
        private String municipality;
        private String barangay;
    }

    @Data
    public static class PriorityAgendaDTO {
        private Boolean selected;
        private String value;
    }

    @Data
    public static class LimitationDTO {
        private String limitation;
        private String remarks;
    }

    /**
     * One row of the structured Risk Management Plan (section 21). {@code likelihood} and
     * {@code impact} carry one of High / Medium / Low; blank text fields and out-of-range
     * levels are rejected by {@code ProposalService#validateRiskManagement}, never stored.
     */
    @Data
    public static class RiskManagementDTO {
        private String identifiedRisks;
        private String likelihood;
        private String impact;
        private String mitigationMeasure;
    }

    @Data
    public static class LogFrameDTO {
        private String outcome;
        private String output;
    }

    @Data
    public static class ReferenceDTO {
        private String author;
        private String title;
        private String year;
    }

    @Data
    public static class PersonnelDTO {
        private String position;
        private String time;
        private String responsibilities;
    }

    @Data
    public static class BudgetDTO {
        private String agency;
        private String ps;
        private String mooe;
        private String eo;
        private String total;
    }

    @Data
    public static class OtherProjectDTO {
        private String title;
        private String agency;
        private String involvement;
    }
}
