package com.cvautomation.web.repository;

import com.cvautomation.web.model.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findByToken(String token);

    @Modifying
    @Query("delete from PasswordResetToken token where token.used = true or token.expiresAt < :now")
    int deleteUsedOrExpired(LocalDateTime now);

    @Modifying
    @Query("delete from PasswordResetToken token where token.client.id = :clientId")
    void deleteByClientId(Long clientId);

    long countByUsedTrue();

    @Query("select count(token) from PasswordResetToken token where token.used = false and token.expiresAt < :now")
    long countExpiredUnused(LocalDateTime now);

    @Query("select count(token) from PasswordResetToken token where token.used = false and token.expiresAt >= :now")
    long countActive(LocalDateTime now);
}
