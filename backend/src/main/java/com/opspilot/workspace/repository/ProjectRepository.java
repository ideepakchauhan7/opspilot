package com.opspilot.workspace.repository;

import com.opspilot.workspace.domain.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface ProjectRepository
        extends JpaRepository<Project, UUID> {

    boolean existsByIdAndWorkspaceId(
            UUID id,
            UUID workspaceId
    );
}