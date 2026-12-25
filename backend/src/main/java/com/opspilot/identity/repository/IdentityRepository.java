package com.opspilot.identity.repository;

import com.opspilot.identity.domain.AppIdentity;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface IdentityRepository
        extends JpaRepository<AppIdentity, UUID> {

    Optional<AppIdentity> findByIssuerAndSubject(
            String issuer,
            String subject
    );

    @Modifying
    @Query(value = """
        INSERT INTO app_identities (id, issuer, subject)
        VALUES (:id, :issuer, :subject)
        ON CONFLICT (issuer, subject) DO NOTHING
        """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("issuer") String issuer,
            @Param("subject") String subject
    );
}