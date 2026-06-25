package com.cvautomation.web.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.LocalDateTime;

public record CandidateListItemResponse(
        Long candidateId,
        String maskedName,
        LocalDateTime processedAt,
        @JsonIgnore
        String matchSnippet
) {
}
