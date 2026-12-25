package com.opspilot.registry.domain;

public enum ServiceStatus {

    ACTIVE,

    INACTIVE;

    public boolean isActive() {
        return this == ACTIVE;
    }
}