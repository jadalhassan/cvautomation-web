package com.cvautomation.web.api;

import com.cvautomation.web.api.dto.CandidateDetailResponse;
import com.cvautomation.web.api.dto.CandidateListItemResponse;
import com.cvautomation.web.api.dto.CandidateListResponse;
import com.cvautomation.web.model.CandidateCV;
import com.cvautomation.web.model.CandidatePurchase;
import com.cvautomation.web.model.ClientSavedCandidate;
import com.cvautomation.web.repository.CVRepository;
import com.cvautomation.web.repository.CandidatePurchaseRepository;
import com.cvautomation.web.repository.ClientSavedCandidateRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class CandidateApiService {

    private static final Logger logger = LoggerFactory.getLogger(CandidateApiService.class);

    private final CVRepository cvRepository;
    private final CandidatePurchaseRepository candidatePurchaseRepository;
    private final ClientSavedCandidateRepository clientSavedCandidateRepository;

    public CandidateApiService(CVRepository cvRepository,
                               CandidatePurchaseRepository candidatePurchaseRepository,
                               ClientSavedCandidateRepository clientSavedCandidateRepository) {
        this.cvRepository = cvRepository;
        this.candidatePurchaseRepository = candidatePurchaseRepository;
        this.clientSavedCandidateRepository = clientSavedCandidateRepository;
    }

    public CandidateListResponse listCandidates(String track, int page, int size) {
        String normalizedTrack = normalizeSearchTerm(track);
        Pageable pageable = PageRequest.of(page, size);
        List<CandidateListItemResponse> candidates = cvRepository.findByTrackIgnoreCase(normalizedTrack, pageable)
                .stream()
                .map(candidate -> new CandidateListItemResponse(
                        candidate.getId(),
                        NameMaskingUtil.mask(candidate.getCandidateName()),
                        candidate.getProcessedAt(),
                        "Track: " + nullSafe(candidate.getTrack())))
                .toList();

        return new CandidateListResponse(
                normalizedTrack,
                page,
                size,
                cvRepository.countByTrackIgnoreCase(normalizedTrack),
                candidates);
    }

    public CandidateListResponse searchCandidates(String keyword, int page, int size) {
        String normalizedKeyword = normalizeSearchTerm(keyword);
        Pageable pageable = PageRequest.of(page, size);
        List<CandidateListItemResponse> candidates = cvRepository.searchByKeyword(normalizedKeyword, pageable)
                .stream()
                .map(candidate -> new CandidateListItemResponse(
                        candidate.getId(),
                        NameMaskingUtil.mask(candidate.getCandidateName()),
                        candidate.getProcessedAt(),
                        buildMatchSnippet(candidate, normalizedKeyword, "")))
                .toList();

        return new CandidateListResponse(
                normalizedKeyword,
                page,
                size,
                cvRepository.countByKeyword(normalizedKeyword),
                candidates);
    }

    public CandidateListResponse searchCandidates(CandidateSearchRequest request) {
        String keyword = trim(request.keyword());
        String track = trim(request.track());
        LocalDateTime processedFrom = request.processedFrom();
        LocalDateTime processedToExclusive = request.processedToExclusive();
        Pageable pageable = PageRequest.of(request.page(), request.size(), sortFor(request.sort()));
        Optional<Set<Long>> candidateIds = filteredCandidateIds(request.clientId(), request.savedOnly(), request.unlockedOnly());

        if (candidateIds.isPresent() && candidateIds.get().isEmpty()) {
            return new CandidateListResponse(keyword, request.page(), request.size(), 0, List.of());
        }

        List<CandidateCV> foundCandidates = candidateIds
                .map(ids -> cvRepository.searchByPortalFiltersAndCandidateIds(
                        keyword,
                        track,
                        processedFrom,
                        processedToExclusive,
                        ids,
                        pageable))
                .orElseGet(() -> cvRepository.searchByPortalFilters(
                        keyword,
                        track,
                        processedFrom,
                        processedToExclusive,
                        pageable));
        long count = candidateIds
                .map(ids -> cvRepository.countByPortalFiltersAndCandidateIds(
                        keyword,
                        track,
                        processedFrom,
                        processedToExclusive,
                        ids))
                .orElseGet(() -> cvRepository.countByPortalFilters(
                        keyword,
                        track,
                        processedFrom,
                        processedToExclusive));

        return new CandidateListResponse(
                keyword,
                request.page(),
                request.size(),
                count,
                foundCandidates.stream()
                        .map(candidate -> new CandidateListItemResponse(
                                candidate.getId(),
                                NameMaskingUtil.mask(candidate.getCandidateName()),
                                candidate.getProcessedAt(),
                                buildMatchSnippet(candidate, keyword, track)))
                        .toList());
    }

    public Optional<CandidateDetailResponse> viewCandidate(Long clientId, Long candidateId) {
        return cvRepository.findById(candidateId).map(candidate -> {
            insertPurchaseIfNeeded(clientId, candidateId);
            return toDetailResponse(candidate);
        });
    }

    public Optional<CandidateCV> findDownloadableCandidate(Long clientId, Long candidateId) {
        Optional<CandidateCV> candidate = cvRepository.findById(candidateId);
        if (candidate.isEmpty()) {
            return Optional.empty();
        }

        if (!candidatePurchaseRepository.existsByClientIdAndCandidateId(clientId, candidateId)) {
            return Optional.empty();
        }

        return candidate;
    }

    public Optional<CandidateCV> findCandidate(Long candidateId) {
        return cvRepository.findById(candidateId);
    }

    public boolean hasViewedCandidate(Long clientId, Long candidateId) {
        return candidatePurchaseRepository.existsByClientIdAndCandidateId(clientId, candidateId);
    }

    public Optional<SavedCandidateResponse> saveCandidate(Long clientId, Long candidateId) {
        Optional<CandidateCV> candidate = cvRepository.findById(candidateId);
        if (candidate.isEmpty()) {
            return Optional.empty();
        }

        ClientSavedCandidate savedCandidate = new ClientSavedCandidate();
        savedCandidate.setClientId(clientId);
        savedCandidate.setCandidateId(candidateId);
        savedCandidate.setSavedAt(LocalDateTime.now());
        try {
            clientSavedCandidateRepository.saveAndFlush(savedCandidate);
        } catch (DataIntegrityViolationException exception) {
            logger.debug("Client {} already saved candidate {}", clientId, candidateId);
            savedCandidate = clientSavedCandidateRepository.findByClientIdAndCandidateId(clientId, candidateId)
                    .orElse(savedCandidate);
        }
        return Optional.of(toSavedCandidateResponse(clientId, candidate.get(), savedCandidate.getSavedAt()));
    }

    @Transactional
    public boolean unsaveCandidate(Long clientId, Long candidateId) {
        if (cvRepository.findById(candidateId).isEmpty()) {
            return false;
        }
        clientSavedCandidateRepository.deleteByClientIdAndCandidateId(clientId, candidateId);
        return true;
    }

    public List<SavedCandidateResponse> listSavedCandidates(Long clientId) {
        return clientSavedCandidateRepository.findAllByClientIdOrderBySavedAtDesc(clientId)
                .stream()
                .map(saved -> cvRepository.findById(saved.getCandidateId())
                        .map(candidate -> toSavedCandidateResponse(clientId, candidate, saved.getSavedAt())))
                .flatMap(Optional::stream)
                .toList();
    }

    public List<ViewedCandidateResponse> listViewedCandidates(Long clientId) {
        return candidatePurchaseRepository.findAllByClientIdOrderByViewedAtDesc(clientId)
                .stream()
                .map(purchase -> cvRepository.findById(purchase.getCandidateId())
                        .map(candidate -> new ViewedCandidateResponse(
                                candidate.getId(),
                                candidate.getCandidateName(),
                                candidate.getEmailAddress(),
                                candidate.getPhoneNumber(),
                                candidate.getTrack(),
                                candidate.getProcessedAt(),
                                purchase.getViewedAt())))
                .flatMap(Optional::stream)
                .toList();
    }

    private void insertPurchaseIfNeeded(Long clientId, Long candidateId) {
        if (candidatePurchaseRepository.existsByClientIdAndCandidateId(clientId, candidateId)) {
            logger.debug("Client {} already viewed candidate {}", clientId, candidateId);
            return;
        }

        CandidatePurchase purchase = new CandidatePurchase();
        purchase.setClientId(clientId);
        purchase.setCandidateId(candidateId);
        purchase.setViewedAt(LocalDateTime.now());
        candidatePurchaseRepository.saveAndFlush(purchase);
    }

    private CandidateDetailResponse toDetailResponse(CandidateCV candidate) {
        return new CandidateDetailResponse(
                candidate.getId(),
                candidate.getCandidateName(),
                candidate.getEmailAddress(),
                candidate.getPhoneNumber(),
                candidate.getTrack(),
                candidate.getMatchedKeywords(),
                candidate.getProcessedAt());
    }

    private SavedCandidateResponse toSavedCandidateResponse(Long clientId, CandidateCV candidate, LocalDateTime savedAt) {
        boolean viewed = hasViewedCandidate(clientId, candidate.getId());
        return new SavedCandidateResponse(
                candidate.getId(),
                viewed ? candidate.getCandidateName() : NameMaskingUtil.mask(candidate.getCandidateName()),
                candidate.getTrack(),
                candidate.getProcessedAt(),
                savedAt,
                viewed);
    }

    private Optional<Set<Long>> filteredCandidateIds(Long clientId, boolean savedOnly, boolean unlockedOnly) {
        if (!savedOnly && !unlockedOnly) {
            return Optional.empty();
        }

        Set<Long> ids = savedOnly
                ? clientSavedCandidateRepository.findAllByClientId(clientId)
                        .stream()
                        .map(ClientSavedCandidate::getCandidateId)
                        .collect(Collectors.toSet())
                : null;
        if (savedOnly && !unlockedOnly) {
            return Optional.of(ids);
        }

        Set<Long> unlockedIds = candidatePurchaseRepository.findAllByClientIdOrderByViewedAtDesc(clientId)
                .stream()
                .map(CandidatePurchase::getCandidateId)
                .collect(Collectors.toSet());
        if (ids == null) {
            ids = unlockedIds;
        } else {
            ids.retainAll(unlockedIds);
        }
        return Optional.of(ids);
    }

    private Sort sortFor(String sort) {
        return switch (sort == null ? "" : sort) {
            case "oldest" -> Sort.by(Sort.Direction.ASC, "processedAt");
            case "name" -> Sort.by(Sort.Direction.ASC, "candidateName");
            default -> Sort.by(Sort.Direction.DESC, "processedAt");
        };
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private String normalizeSearchTerm(String value) {
        return trim(value).toLowerCase(Locale.ROOT);
    }

    private String buildMatchSnippet(CandidateCV candidate, String keyword, String trackFilter) {
        String trimmedKeyword = trim(keyword).toLowerCase();
        String trimmedTrack = trim(trackFilter).toLowerCase();

        if (hasText(trimmedTrack) && contains(candidate.getTrack(), trimmedTrack)) {
            return "Track: " + candidate.getTrack();
        }
        if (hasText(trimmedKeyword)) {
            if (contains(candidate.getTrack(), trimmedKeyword)) {
                return "Track: " + candidate.getTrack();
            }
            if (contains(candidate.getMatchedKeywords(), trimmedKeyword)) {
                return "Matched keywords: " + shorten(candidate.getMatchedKeywords());
            }
        }
        if (hasText(candidate.getTrack())) {
            return "Track: " + candidate.getTrack();
        }
        if (hasText(candidate.getMatchedKeywords())) {
            return "Matched keywords: " + shorten(candidate.getMatchedKeywords());
        }
        return "";
    }

    private boolean contains(String value, String needle) {
        return value != null && value.toLowerCase().contains(needle);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }

    private String shorten(String value) {
        if (value == null) {
            return "";
        }
        String normalized = value.replaceAll("\\s+", " ").trim();
        if (normalized.length() <= 120) {
            return normalized;
        }
        return normalized.substring(0, 117) + "...";
    }

    public record CandidateSearchRequest(Long clientId,
                                         String keyword,
                                         String track,
                                         LocalDateTime processedFrom,
                                         LocalDateTime processedToExclusive,
                                         boolean savedOnly,
                                         boolean unlockedOnly,
                                         String sort,
                                         int page,
                                         int size) {
    }

    public record SavedCandidateResponse(Long candidateId,
                                         String displayName,
                                         String track,
                                         LocalDateTime processedAt,
                                         LocalDateTime savedAt,
                                         boolean viewed) {
    }

    public record ViewedCandidateResponse(Long candidateId,
                                          String candidateName,
                                          String emailAddress,
                                          String phoneNumber,
                                          String track,
                                          LocalDateTime processedAt,
                                          LocalDateTime viewedAt) {
    }
}
