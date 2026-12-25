package com.opspilot.workspace.repository;

import com.opspilot.workspace.domain.Workspace;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface WorkspaceRepository
        extends JpaRepository<Workspace, UUID> {
}