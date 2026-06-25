package com.cvautomation.web.repository;

import com.cvautomation.web.model.CandidateCV;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CVRepository extends JpaRepository<CandidateCV, Long> {

    boolean existsByEmailAddressIgnoreCase(String emailAddress);
    boolean existsByPhoneNumber(String phoneNumber);
    boolean existsByCandidateNameIgnoreCase(String candidateName);
    Optional<CandidateCV> findByEmailAddressIgnoreCase(String emailAddress);
    Optional<CandidateCV> findByPhoneNumber(String phoneNumber);
    Optional<CandidateCV> findByCandidateNameIgnoreCase(String candidateName);
    List<CandidateCV> findByTrackIgnoreCase(String track, Pageable pageable);
    long countByTrackIgnoreCase(String track);
    @Query("""
            select candidate from CandidateCV candidate
            where lower(coalesce(candidate.track, '')) like lower(concat('%', :keyword, '%'))
               or lower(coalesce(candidate.matchedKeywords, '')) like lower(concat('%', :keyword, '%'))
            order by candidate.processedAt desc
            """)
    List<CandidateCV> searchByKeyword(String keyword, Pageable pageable);
    @Query("""
            select count(candidate) from CandidateCV candidate
            where lower(coalesce(candidate.track, '')) like lower(concat('%', :keyword, '%'))
               or lower(coalesce(candidate.matchedKeywords, '')) like lower(concat('%', :keyword, '%'))
            """)
    long countByKeyword(String keyword);
    @Query("""
            select candidate from CandidateCV candidate
            where (:keyword = '' or lower(coalesce(candidate.track, '')) like lower(concat('%', :keyword, '%'))
               or lower(coalesce(candidate.matchedKeywords, '')) like lower(concat('%', :keyword, '%')))
              and (:track = '' or lower(coalesce(candidate.track, '')) like lower(concat('%', :track, '%')))
              and (:processedFrom is null or candidate.processedAt >= :processedFrom)
              and (:processedToExclusive is null or candidate.processedAt < :processedToExclusive)
            """)
    List<CandidateCV> searchByPortalFilters(String keyword,
                                             String track,
                                             java.time.LocalDateTime processedFrom,
                                             java.time.LocalDateTime processedToExclusive,
                                             Pageable pageable);
    @Query("""
            select count(candidate) from CandidateCV candidate
            where (:keyword = '' or lower(coalesce(candidate.track, '')) like lower(concat('%', :keyword, '%'))
               or lower(coalesce(candidate.matchedKeywords, '')) like lower(concat('%', :keyword, '%')))
              and (:track = '' or lower(coalesce(candidate.track, '')) like lower(concat('%', :track, '%')))
              and (:processedFrom is null or candidate.processedAt >= :processedFrom)
              and (:processedToExclusive is null or candidate.processedAt < :processedToExclusive)
            """)
    long countByPortalFilters(String keyword,
                              String track,
                              java.time.LocalDateTime processedFrom,
                              java.time.LocalDateTime processedToExclusive);
    @Query("""
            select candidate from CandidateCV candidate
            where candidate.id in :candidateIds
              and (:keyword = '' or lower(coalesce(candidate.track, '')) like lower(concat('%', :keyword, '%'))
               or lower(coalesce(candidate.matchedKeywords, '')) like lower(concat('%', :keyword, '%')))
              and (:track = '' or lower(coalesce(candidate.track, '')) like lower(concat('%', :track, '%')))
              and (:processedFrom is null or candidate.processedAt >= :processedFrom)
              and (:processedToExclusive is null or candidate.processedAt < :processedToExclusive)
            """)
    List<CandidateCV> searchByPortalFiltersAndCandidateIds(String keyword,
                                                           String track,
                                                           java.time.LocalDateTime processedFrom,
                                                           java.time.LocalDateTime processedToExclusive,
                                                           java.util.Set<Long> candidateIds,
                                                           Pageable pageable);
    @Query("""
            select count(candidate) from CandidateCV candidate
            where candidate.id in :candidateIds
              and (:keyword = '' or lower(coalesce(candidate.track, '')) like lower(concat('%', :keyword, '%'))
               or lower(coalesce(candidate.matchedKeywords, '')) like lower(concat('%', :keyword, '%')))
              and (:track = '' or lower(coalesce(candidate.track, '')) like lower(concat('%', :track, '%')))
              and (:processedFrom is null or candidate.processedAt >= :processedFrom)
              and (:processedToExclusive is null or candidate.processedAt < :processedToExclusive)
            """)
    long countByPortalFiltersAndCandidateIds(String keyword,
                                             String track,
                                             java.time.LocalDateTime processedFrom,
                                             java.time.LocalDateTime processedToExclusive,
                                             java.util.Set<Long> candidateIds);
    List<CandidateCV> findAllByOrderByProcessedAtDesc();
}
