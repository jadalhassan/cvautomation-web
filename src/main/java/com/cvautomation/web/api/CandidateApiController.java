package com.cvautomation.web.api;

import com.cvautomation.web.api.dto.CandidateDetailResponse;
import com.cvautomation.web.api.dto.CandidateListResponse;
import com.cvautomation.web.api.CandidateApiService.SavedCandidateResponse;
import com.cvautomation.web.api.CandidateApiService.ViewedCandidateResponse;
import com.cvautomation.web.config.OpenApiConfig;
import com.cvautomation.web.model.CandidateCV;
import com.cvautomation.web.model.Client;
import com.cvautomation.web.security.ApiKeyAuthFilter;
import com.cvautomation.web.util.CvDownloadResponseFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Candidates", description = "Browse matched candidates and download CV files.")
@SecurityRequirement(name = OpenApiConfig.API_KEY_SECURITY_SCHEME)
public class CandidateApiController {

    private static final int MAX_PAGE_SIZE = 100;

    private final CandidateApiService candidateApiService;
    private final ClientRateLimiter clientRateLimiter;

    public CandidateApiController(CandidateApiService candidateApiService,
                                  ClientRateLimiter clientRateLimiter) {
        this.candidateApiService = candidateApiService;
        this.clientRateLimiter = clientRateLimiter;
    }

    @GetMapping("/keywords/search")
    @Operation(
            summary = "Search candidates by keyword",
            description = "Returns paged candidate summaries where the candidate track or matched keywords contain the supplied keyword."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Candidates returned",
                    content = @Content(schema = @Schema(implementation = CandidateListResponse.class))),
            @ApiResponse(responseCode = "400", description = "Keyword is required",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Client rate limit exceeded",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<?> searchCandidatesByKeyword(
            @Parameter(description = "Keyword to match against candidate track or matched keywords", example = "java")
            @RequestParam String keyword,
            @Parameter(hidden = true) HttpServletRequest request) {
        Client client = authenticatedClient(request);
        if (clientRateLimiter.isRateLimited(client.getId())) {
            return rateLimitExceeded();
        }
        if (keyword == null || keyword.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "keyword is required"));
        }

        CandidateListResponse response = candidateApiService.searchCandidates(keyword, 0, MAX_PAGE_SIZE);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/tracks/{track}/candidates")
    @Operation(
            summary = "List candidates by track",
            description = "Returns paged candidate summaries for a track. The candidate name is masked in list results."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Candidates returned",
                    content = @Content(schema = @Schema(implementation = CandidateListResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Client rate limit exceeded",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<?> listCandidates(
                                            @Parameter(description = "Track key, for example sb, mb, or unknown")
                                            @PathVariable String track,
                                            @Parameter(hidden = true)
                                            HttpServletRequest request) {
        Client client = authenticatedClient(request);
        if (clientRateLimiter.isRateLimited(client.getId())) {
            return rateLimitExceeded();
        }

        CandidateListResponse response = candidateApiService.listCandidates(track, 0, MAX_PAGE_SIZE);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/candidates/{id}")
    @Operation(
            summary = "View candidate details",
            description = "Returns full candidate details and records that the authenticated client viewed this candidate."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Candidate returned",
                    content = @Content(schema = @Schema(implementation = CandidateDetailResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Candidate not found", content = @Content)
    })
    public ResponseEntity<CandidateDetailResponse> viewCandidate(@Parameter(description = "Candidate ID")
                                                                 @PathVariable Long id,
                                                                 @Parameter(hidden = true)
                                                                 HttpServletRequest request) {
        Client client = authenticatedClient(request);
        return candidateApiService.viewCandidate(client.getId(), id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/candidates/{id}/saved")
    @Operation(
            summary = "Save candidate",
            description = "Adds a candidate to the authenticated client's saved candidates list."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Candidate saved",
                    content = @Content(schema = @Schema(implementation = SavedCandidateResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Candidate not found", content = @Content)
    })
    public ResponseEntity<SavedCandidateResponse> saveCandidate(@Parameter(description = "Candidate ID")
                                                                @PathVariable Long id,
                                                                @Parameter(hidden = true)
                                                                HttpServletRequest request) {
        Client client = authenticatedClient(request);
        return candidateApiService.saveCandidate(client.getId(), id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/candidates/{id}/saved")
    @Transactional
    @Operation(
            summary = "Unsave candidate",
            description = "Removes a candidate from the authenticated client's saved candidates list."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Candidate removed from saved list", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Candidate not found", content = @Content)
    })
    public ResponseEntity<Void> unsaveCandidate(@Parameter(description = "Candidate ID")
                                                @PathVariable Long id,
                                                @Parameter(hidden = true)
                                                HttpServletRequest request) {
        Client client = authenticatedClient(request);
        if (!candidateApiService.unsaveCandidate(client.getId(), id)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/saved-candidates")
    @Operation(
            summary = "List saved candidates",
            description = "Returns candidates saved by the authenticated client. Names remain masked until viewed/unlocked."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Saved candidates returned",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = SavedCandidateResponse.class)))),
            @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<List<SavedCandidateResponse>> listSavedCandidates(@Parameter(hidden = true)
                                                                            HttpServletRequest request) {
        Client client = authenticatedClient(request);
        return ResponseEntity.ok(candidateApiService.listSavedCandidates(client.getId()));
    }

    @GetMapping("/viewed-candidates")
    @Operation(
            summary = "List viewed candidates",
            description = "Returns candidates already viewed/unlocked by the authenticated client."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Viewed candidates returned",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = ViewedCandidateResponse.class)))),
            @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<List<ViewedCandidateResponse>> listViewedCandidates(@Parameter(hidden = true)
                                                                              HttpServletRequest request) {
        Client client = authenticatedClient(request);
        return ResponseEntity.ok(candidateApiService.listViewedCandidates(client.getId()));
    }

    @GetMapping("/candidates/{id}/cv")
    @Operation(
            summary = "Download candidate CV",
            description = "Downloads the candidate CV. The client must first view the candidate detail endpoint."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "CV file",
                    content = @Content(mediaType = "application/octet-stream",
                            schema = @Schema(type = "string", format = "binary"))),
            @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Candidate must be viewed before CV download",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Candidate not found", content = @Content)
    })
    public ResponseEntity<?> downloadCv(@Parameter(description = "Candidate ID")
                                        @PathVariable Long id,
                                        @Parameter(hidden = true)
                                        HttpServletRequest request) {
        Client client = authenticatedClient(request);
        Optional<CandidateCV> candidate = candidateApiService.findCandidate(id);
        if (candidate.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        if (!candidateApiService.hasViewedCandidate(client.getId(), id)) {
            return ResponseEntity.status(403)
                    .body(Map.of("error", "candidate must be viewed via /candidates/{id} before downloading the CV"));
        }

        CandidateCV cv = candidate.get();
        return CvDownloadResponseFactory.attachment(cv);
    }

    private Client authenticatedClient(HttpServletRequest request) {
        return (Client) request.getAttribute(ApiKeyAuthFilter.CLIENT_REQUEST_ATTRIBUTE);
    }

    private ResponseEntity<Map<String, String>> rateLimitExceeded() {
        return ResponseEntity.status(429).body(Map.of("error", "rate limit exceeded"));
    }

    @Schema(name = "ApiError", description = "Standard API error response")
    public record ErrorResponse(
            @Schema(example = "invalid or missing API key")
            String error
    ) {
    }
}
