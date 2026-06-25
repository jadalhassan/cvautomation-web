package com.cvautomation.web.repository;

import com.cvautomation.web.model.EmailVerificationToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, Long> {

    Optional<EmailVerificationToken> findByToken(String token);

    @Modifying
    @Query("delete from EmailVerificationToken token where token.client.id = :clientId")
    void deleteByClientId(Long clientId);

    @Modifying
    @Query("delete from EmailVerificationToken token where token.used = true or token.expiresAt < :now")
    int deleteUsedOrExpired(LocalDateTime now);
}
