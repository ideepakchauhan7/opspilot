package com.opspilot.identity.domain;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "app_identities")
public class AppIdentity {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private String issuer;

    @Column(nullable = false, updatable = false)
    private String subject;

    protected AppIdentity() {
    }

    public UUID getId() {
        return id;
    }

    public String getIssuer() {
        return issuer;
    }

    public String getSubject() {
        return subject;
    }
}