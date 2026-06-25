package com.cvautomation.web.api;

import com.cvautomation.web.model.CandidateCV;
import com.cvautomation.web.model.CandidatePurchase;
import com.cvautomation.web.model.ClientSavedCandidate;
import com.cvautomation.web.api.CandidateApiService.CandidateSearchRequest;
import com.cvautomation.web.repository.CVRepository;
import com.cvautomation.web.repository.CandidatePurchaseRepository;
import com.cvautomation.web.repository.ClientSavedCandidateRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CandidateApiServiceTest {

    @Test
    void viewCandidateSkipsPurchaseInsertWhenAlreadyViewed() {
        CVRepository cvRepository = mock(CVRepository.class);
        CandidatePurchaseRepository purchaseRepository = mock(CandidatePurchaseRepository.class);
        CandidateCV candidate = new CandidateCV();
        candidate.setId(101L);
        candidate.setCandidateName("Karim Abdallah");
        when(cvRepository.findById(101L)).thenReturn(Optional.of(candidate));
        when(purchaseRepository.existsByClientIdAndCandidateId(5L, 101L)).thenReturn(true);

        CandidateApiService service = new CandidateApiService(cvRepository, purchaseRepository, mock(ClientSavedCandidateRepository.class));

        assertThat(service.viewCandidate(5L, 101L)).isPresent();
        verify(purchaseRepository, never()).saveAndFlush(any(CandidatePurchase.class));
    }

    @Test
    void viewCandidateInsertsPurchaseWhenNotAlreadyViewed() {
        CVRepository cvRepository = mock(CVRepository.class);
        CandidatePurchaseRepository purchaseRepository = mock(CandidatePurchaseRepository.class);
        CandidateCV candidate = new CandidateCV();
        candidate.setId(101L);
        candidate.setCandidateName("Karim Abdallah");
        when(cvRepository.findById(101L)).thenReturn(Optional.of(candidate));
        when(purchaseRepository.existsByClientIdAndCandidateId(5L, 101L)).thenReturn(false);

        CandidateApiService service = new CandidateApiService(cvRepository, purchaseRepository, mock(ClientSavedCandidateRepository.class));

        assertThat(service.viewCandidate(5L, 101L)).isPresent();
        verify(purchaseRepository).saveAndFlush(any(CandidatePurchase.class));
    }

    @Test
    void downloadGateRejectsCandidateWithoutPriorView() {
        CVRepository cvRepository = mock(CVRepository.class);
        CandidatePurchaseRepository purchaseRepository = mock(CandidatePurchaseRepository.class);
        CandidateCV candidate = new CandidateCV();
        candidate.setId(101L);
        when(cvRepository.findById(101L)).thenReturn(Optional.of(candidate));
        when(purchaseRepository.existsByClientIdAndCandidateId(5L, 101L)).thenReturn(false);

        CandidateApiService service = new CandidateApiService(cvRepository, purchaseRepository, mock(ClientSavedCandidateRepository.class));

        assertThat(service.findDownloadableCandidate(5L, 101L)).isEmpty();
    }

    @Test
    void downloadGateAllowsCandidateAfterPriorView() {
        CVRepository cvRepository = mock(CVRepository.class);
        CandidatePurchaseRepository purchaseRepository = mock(CandidatePurchaseRepository.class);
        CandidateCV candidate = new CandidateCV();
        candidate.setId(101L);
        when(cvRepository.findById(101L)).thenReturn(Optional.of(candidate));
        when(purchaseRepository.existsByClientIdAndCandidateId(5L, 101L)).thenReturn(true);

        CandidateApiService service = new CandidateApiService(cvRepository, purchaseRepository, mock(ClientSavedCandidateRepository.class));

        assertThat(service.findDownloadableCandidate(5L, 101L)).contains(candidate);
    }

    @Test
    void searchCandidatesUsesKeywordSearchForTrackOrMatchedKeywords() {
        CVRepository cvRepository = mock(CVRepository.class);
        CandidatePurchaseRepository purchaseRepository = mock(CandidatePurchaseRepository.class);
        CandidateCV candidate = new CandidateCV();
        candidate.setId(202L);
        candidate.setCandidateName("Maya Haddad");
        candidate.setMatchedKeywords("Java, Spring Boot, REST APIs");
        candidate.setProcessedAt(LocalDateTime.now());
        when(cvRepository.searchByKeyword(eq("java"), any(Pageable.class))).thenReturn(List.of(candidate));
        when(cvRepository.countByKeyword("java")).thenReturn(1L);

        CandidateApiService service = new CandidateApiService(cvRepository, purchaseRepository, mock(ClientSavedCandidateRepository.class));

        var response = service.searchCandidates(" java ", 0, 20);

        assertThat(response.track()).isEqualTo("java");
        assertThat(response.totalCount()).isEqualTo(1);
        assertThat(response.candidates()).hasSize(1);
        assertThat(response.candidates().get(0).matchSnippet()).isEqualTo("Matched keywords: Java, Spring Boot, REST APIs");
        verify(cvRepository).searchByKeyword(eq("java"), any(Pageable.class));
    }

    @Test
    void searchCandidatesNormalizesKeywordCase() {
        CVRepository cvRepository = mock(CVRepository.class);
        CandidatePurchaseRepository purchaseRepository = mock(CandidatePurchaseRepository.class);
        when(cvRepository.searchByKeyword(eq("java"), any(Pageable.class))).thenReturn(List.of());

        CandidateApiService service = new CandidateApiService(cvRepository, purchaseRepository, mock(ClientSavedCandidateRepository.class));

        var response = service.searchCandidates(" JAVA ", 0, 20);

        assertThat(response.track()).isEqualTo("java");
        verify(cvRepository).searchByKeyword(eq("java"), any(Pageable.class));
        verify(cvRepository).countByKeyword("java");
    }

    @Test
    void listCandidatesNormalizesTrackCase() {
        CVRepository cvRepository = mock(CVRepository.class);
        CandidatePurchaseRepository purchaseRepository = mock(CandidatePurchaseRepository.class);
        when(cvRepository.findByTrackIgnoreCase(eq("sb"), any(Pageable.class))).thenReturn(List.of());

        CandidateApiService service = new CandidateApiService(cvRepository, purchaseRepository, mock(ClientSavedCandidateRepository.class));

        var response = service.listCandidates(" SB ", 0, 20);

        assertThat(response.track()).isEqualTo("sb");
        verify(cvRepository).findByTrackIgnoreCase(eq("sb"), any(Pageable.class));
        verify(cvRepository).countByTrackIgnoreCase("sb");
    }

    @Test
    void portalSearchCanFilterToSavedAndUnlockedCandidates() {
        CVRepository cvRepository = mock(CVRepository.class);
        CandidatePurchaseRepository purchaseRepository = mock(CandidatePurchaseRepository.class);
        ClientSavedCandidateRepository savedRepository = mock(ClientSavedCandidateRepository.class);
        ClientSavedCandidate saved = new ClientSavedCandidate();
        saved.setCandidateId(202L);
        CandidatePurchase purchase = new CandidatePurchase();
        purchase.setCandidateId(202L);
        CandidateCV candidate = new CandidateCV();
        candidate.setId(202L);
        candidate.setCandidateName("Maya Haddad");
        candidate.setTrack("backend");
        when(savedRepository.findAllByClientId(5L)).thenReturn(List.of(saved));
        when(purchaseRepository.findAllByClientIdOrderByViewedAtDesc(5L)).thenReturn(List.of(purchase));
        when(cvRepository.searchByPortalFiltersAndCandidateIds(
                eq("java"),
                eq("backend"),
                any(),
                any(),
                eq(java.util.Set.of(202L)),
                any(Pageable.class))).thenReturn(List.of(candidate));
        when(cvRepository.countByPortalFiltersAndCandidateIds(
                eq("java"),
                eq("backend"),
                any(),
                any(),
                eq(java.util.Set.of(202L)))).thenReturn(1L);

        CandidateApiService service = new CandidateApiService(cvRepository, purchaseRepository, savedRepository);

        var response = service.searchCandidates(new CandidateSearchRequest(
                5L,
                "java",
                "backend",
                LocalDateTime.now().minusDays(7),
                LocalDateTime.now().plusDays(1),
                true,
                true,
                "newest",
                0,
                20));

        assertThat(response.totalCount()).isEqualTo(1);
        assertThat(response.candidates()).hasSize(1);
        assertThat(response.candidates().get(0).matchSnippet()).isEqualTo("Track: backend");
        verify(cvRepository).searchByPortalFiltersAndCandidateIds(
                eq("java"),
                eq("backend"),
                any(),
                any(),
                eq(java.util.Set.of(202L)),
                any(Pageable.class));
    }
}
