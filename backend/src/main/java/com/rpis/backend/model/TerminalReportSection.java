package com.rpis.backend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * One numbered body section of the Terminal Report. Sections 1-7 follow the official
 * MSUN-Naawan format; sections 8-10 (Problems Encountered, Output, Utilization) are RPIS
 * additions rendered the same way.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TerminalReportSection {

    private String text;
    private List<TerminalReportSubsection> subsections = new ArrayList<>();
    private List<TerminalReportTable> tables = new ArrayList<>();

    public boolean hasText() {
        if (text != null && !text.isBlank()) {
            return true;
        }
        if (subsections != null) {
            for (TerminalReportSubsection subsection : subsections) {
                if (subsection != null && subsection.hasText()) {
                    return true;
                }
            }
        }
        return false;
    }
}

