package com.rpis.backend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One entry of the Terminal Report's "Literature Cited" section. Only what the proponent
 * entered is stored; the system never guesses missing bibliographic data.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TerminalReportReference {

    /** Author(s) - the entry is listed alphabetically by this value. */
    private String author;

    private String year;
    private String title;
    private String edition;
    private String place;
    private String journal;
    private String pages;
}
