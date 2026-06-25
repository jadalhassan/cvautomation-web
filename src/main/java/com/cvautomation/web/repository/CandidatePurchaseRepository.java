package com.cvautomation.web.repository;

import com.cvautomation.web.model.CandidatePurchase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CandidatePurchaseRepository extends JpaRepository<CandidatePurchase, Long> {

    boolean existsByClientIdAndCandidateId(Long clientId, Long candidateId);
    List<CandidatePurchase> findAllByOrderByViewedAtDesc();
    List<CandidatePurchase> findAllByClientIdOrderByViewedAtDesc(Long clientId);
    void deleteByClientId(Long clientId);
}
