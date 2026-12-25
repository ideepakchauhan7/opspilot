package com.opspilot.workspace.domain;

public enum ProjectRole {

    VIEWER(1),
    ENGINEER(2),
    ADMIN(3);

    private final int level;

    ProjectRole(int level) {
        this.level = level;
    }

    public boolean allows(ProjectRole required) {
        return this.level >= required.level;
    }
}