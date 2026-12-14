package com.rpis.backend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One line of a Terminal Report list section. {@code page} stays empty when the proponent
 * did not enter one; the system never generates page numbers.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TerminalReportEntry {

    private String label;
    private String detail;
    private String page;
}
