package com.opspilot.workspace.service;

import com.opspilot.identity.service.IdentityService;
import com.opspilot.workspace.api.WorkspaceModels.*;
import com.opspilot.workspace.repository.*;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@Transactional
public class InvitationService {

    private final SecureRandom random = new SecureRandom();

    private final InvitationRepository invitations;
    private final MembershipRepository memberships;
    private final ProjectRepository projects;
    private final ProjectAccess access;
    private final IdentityService identities;

    public InvitationService(
            InvitationRepository invitations,
            MembershipRepository memberships,
            ProjectRepository projects,
            ProjectAccess access,
            IdentityService identities
    ) {
        this.invitations = invitations;
        this.memberships = memberships;
        this.projects = projects;
        this.access = access;
        this.identities = identities;
    }

    public InvitationCreated create(
            Jwt jwt,
            UUID workspaceId,
            CreateInvitation request
    ) {
        UUID creator = access.requireWorkspaceAdmin(
                jwt, workspaceId
        );

        if (!projects.existsByIdAndWorkspaceId(
                request.projectId(), workspaceId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Project not found"
            );
        }

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);

        String token = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);

        UUID id = UUID.randomUUID();
        Instant expiry = Instant.now().plus(24, ChronoUnit.HOURS);

        invitations.insert(
                id,
                workspaceId,
                request.projectId(),
                normalize(request.email()),
                request.role(),
                hash(token),
                creator,
                expiry
        );

        return new InvitationCreated(id, token, expiry);
    }

    public void accept(Jwt jwt, String token) {

        UUID identityId = identities.resolve(jwt).getId();

        String email = jwt.getClaimAsString("email");

        boolean verified = Boolean.TRUE.equals(
                jwt.getClaimAsBoolean("email_verified")
        );

        if (!verified || email == null || email.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "A verified email address is required"
            );
        }

        var invitation = invitations.lockActive(hash(token))
                .orElseThrow(this::invalidInvitation);

        if (!invitation.email().equals(normalize(email))) {
            throw invalidInvitation();
        }

        memberships.addWorkspaceMember(
                invitation.workspaceId(),
                identityId,
                "MEMBER"
        );

        memberships.addProjectMember(
                invitation.workspaceId(),
                invitation.projectId(),
                identityId,
                invitation.role()
        );

        invitations.markAccepted(
                invitation.id(), identityId
        );
    }

    public void revoke(
            Jwt jwt, UUID workspaceId, UUID invitationId
    ) {
        access.requireWorkspaceAdmin(jwt, workspaceId);

        if (invitations.revoke(workspaceId, invitationId) == 0) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Invitation not found"
            );
        }
    }

    private String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(digest);

        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private ResponseStatusException invalidInvitation() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Invalid or expired invitation"
        );
    }
}