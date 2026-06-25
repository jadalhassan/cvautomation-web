package com.cvautomation.web.api.dto;

import java.time.LocalDateTime;

public record CandidateDetailResponse(
        Long candidateId,
        String candidateName,
        String emailAddress,
        String phoneNumber,
        String track,
        String matchedKeywords,
        LocalDateTime processedAt
) {
}
