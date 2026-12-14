package com.rpis.backend.model;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Structured "MSUN Internally Funded Project Terminal Report" (reporting stage 4),
 * stored as JSON in the {@code terminal_report_json} column of the parent
 * {@link QuarterlyProgressReport}.
 *
 * <p>Follows the official MSUN-Naawan terminal report format: cover page, front
 * matter, numbered body sections 1-7 and RPIS sections 8-10 (Problems Encountered,
 * Output, Utilization). Only what the proponent entered is stored; the system
 * prefills project information it already holds but never invents institutional
 * names, budget figures, tables or results.</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TerminalReportData {

    private String programTitle;
    private String projectTitle;
    /** Study title, when the terminal report covers a specific study. */
    private String studyTitle;
    /** Project team, printed as the authors of the report on the cover page. */
    private String projectTeam;
    private String collaborators;
    private String implementingAgencies;
    private String fundingAgencies;
    /** Month and year of submission, e.g. "MARCH 2023". */
    private String submissionMonthYear;

    /** "Project Information" table rows (label / detail). */
    private List<TerminalReportEntry> summaryRows = new ArrayList<>();
    /** Caption printed above the objectives table of the summary sheet. */
    private String summaryAccomplishmentsTitle;
    /** "Objectives / Accomplishments" rows. */
    private List<TerminalReportObjective> summaryObjectives = new ArrayList<>();
    /** "Financial Information" table. */
    private String summaryTotalBudget;
    private String summarySourceOfFunds;

    /** Abstract (one page, single spaced, at most 350 words). */
    private String abstractText;
    private String keywords;
    private String acknowledgment;
    private List<TerminalReportEntry> tableOfContents = new ArrayList<>();
    private List<TerminalReportEntry> listOfTables = new ArrayList<>();
    private List<TerminalReportEntry> listOfFigures = new ArrayList<>();
    private List<TerminalReportEntry> listOfGraphs = new ArrayList<>();
    private List<TerminalReportEntry> listOfAppendices = new ArrayList<>();
    private List<TerminalReportEntry> listOfAcronyms = new ArrayList<>();

    @JsonDeserialize(using = TerminalReportSectionDeserializer.class)
    private TerminalReportSection introduction = new TerminalReportSection();
    @JsonDeserialize(using = TerminalReportSectionDeserializer.class)
    private TerminalReportSection reviewOfLiterature = new TerminalReportSection();
    @JsonDeserialize(using = TerminalReportSectionDeserializer.class)
    private TerminalReportSection methodology = new TerminalReportSection();
    @JsonDeserialize(using = TerminalReportSectionDeserializer.class)
    private TerminalReportSection resultsAndDiscussion = new TerminalReportSection();
    @JsonDeserialize(using = TerminalReportSectionDeserializer.class)
    private TerminalReportSection conclusions = new TerminalReportSection();

    private List<TerminalReportReference> literatureCited = new ArrayList<>();

    private List<TerminalReportAppendix> appendices = new ArrayList<>();
    /** Tables of the appendix (numbered Table A1, A2 ... by the document renderer). */
    private List<TerminalReportTable> appendixTables = new ArrayList<>();

    @JsonDeserialize(using = TerminalReportSectionDeserializer.class)
    private TerminalReportSection problems = new TerminalReportSection();
    @JsonDeserialize(using = TerminalReportSectionDeserializer.class)
    private TerminalReportSection outputs = new TerminalReportSection();
    @JsonDeserialize(using = TerminalReportSectionDeserializer.class)
    private TerminalReportSection utilization = new TerminalReportSection();
}
