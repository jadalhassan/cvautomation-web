package com.cvautomation.web.api.dto;

import java.util.List;

public record CandidateListResponse(
        String track,
        int page,
        int size,
        long totalCount,
        List<CandidateListItemResponse> candidates
) {
}
