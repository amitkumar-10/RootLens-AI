package com.rootlens.backend.authentication.repository;

import com.rootlens.backend.authentication.entity.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository
        extends JpaRepository<RefreshToken, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE RefreshToken r
        SET r.revoked = true
        WHERE r.familyId = :familyId
        AND r.revoked = false
        """)
    int revokeByFamilyId(@Param("familyId") UUID familyId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE RefreshToken r
        SET r.revoked = true
        WHERE r.user.id = :userId
        AND r.revoked = false
        """)
    int revokeAllByUserId(@Param("userId") UUID userId);
}