package com.rpis.backend.dto;

import lombok.Data;

import java.util.List;

@Data
public class OvcafProposalPageResponse {

    private List<OvcafProposalResponse> items;
    private int page;
    private int size;
    private long totalItems;
    private int totalPages;
    private OvcafProposalFilterOptions filterOptions;
}
