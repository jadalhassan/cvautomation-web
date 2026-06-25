package com.cvautomation.web.repository;

import com.cvautomation.web.model.ClientSavedCandidate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ClientSavedCandidateRepository extends JpaRepository<ClientSavedCandidate, Long> {

    List<ClientSavedCandidate> findAllByClientIdOrderBySavedAtDesc(Long clientId);
    List<ClientSavedCandidate> findAllByClientId(Long clientId);
    Optional<ClientSavedCandidate> findByClientIdAndCandidateId(Long clientId, Long candidateId);
    void deleteByClientIdAndCandidateId(Long clientId, Long candidateId);
    void deleteByClientId(Long clientId);
}
