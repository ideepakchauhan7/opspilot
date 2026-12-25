package com.opspilot.workspace.domain;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "workspaces")
public class Workspace {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 120)
    private String name;

    protected Workspace() {
    }

    public Workspace(String name) {
        this.name = name.strip();
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
