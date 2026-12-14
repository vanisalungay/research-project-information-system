package com.rpis.backend.dto;

import com.rpis.backend.model.Proposal;
import lombok.Data;

import java.util.List;

@Data
public class ProposalPageResponse {

    private List<Proposal> items;
    private int page;
    private int size;
    private long totalItems;
    private int totalPages;
    /** Distinct colleges present in the filtered category, for the filter dropdown. */
    private List<String> colleges;
}
