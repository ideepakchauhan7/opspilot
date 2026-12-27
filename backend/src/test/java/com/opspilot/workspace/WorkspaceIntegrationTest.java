package com.opspilot.workspace;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;

@SpringBootTest(properties = {
        "opspilot.monitoring.enabled=false",
        "opspilot.ai.enabled=false",
        "opspilot.ai.allow-openai=true"
})
@AutoConfigureMockMvc
@Testcontainers
class WorkspaceIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        String key = java.util.Base64.getEncoder().encodeToString(new java.security.SecureRandom().generateSeed(32));
        registry.add("opspilot.ai.encryption-key", () -> key);
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    private static final String ISSUER = "http://localhost:8080/realms/opspilot";

    @Autowired
    com.opspilot.investigation.application.ProviderSettings providers;

    @Test
    void projectAiSettingsArePrivateAndCredentialsCanBeReplacedAndRemoved() throws Exception {
        String admin = randomUser();
        String project = createProject(admin, createWorkspace(admin));
        String other = createProject(admin, createWorkspace(admin));
        UUID id = UUID.fromString(project);
        String path = API + "/projects/" + project + "/ai";
        String secret = UUID.randomUUID().toString();
        String body = """
                {"provider":"OPENAI","model":"test-model","apiKey":"%s"}
                """;

        mvc.perform(get(path).with(user(admin, "ENGINEER"))).andExpect(status().isForbidden());
        mvc.perform(put(path).with(user(randomUser(), "ADMIN")).contentType(JSON).content(body.formatted(secret)))
                .andExpect(status().isNotFound());
        mvc.perform(put(path).with(user(admin, "ADMIN")).contentType(JSON).content(body.formatted("")))
                .andExpect(status().isBadRequest());
        mvc.perform(put(path).with(user(admin, "ADMIN")).contentType(JSON).content(body.formatted(secret)))
                .andExpect(status().isNoContent());
        var response = mvc.perform(get(path).with(user(admin, "ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.provider").value("OPENAI"))
                .andExpect(jsonPath("$.credentialConfigured").value(true))
                .andExpect(jsonPath("$.apiKey").doesNotExist()).andReturn().getResponse();
        assertFalse(response.getContentAsString().contains(secret));
        assertNull(providers.resolve(UUID.fromString(other)));
        assertEquals(secret, providers.resolve(id).apiKey());
        assertFalse(providers.resolve(id).toString().contains(secret));
        byte[] stored = jdbc.sql("SELECT encrypted_key FROM project_ai_settings WHERE project_id = ?")
                .param(id).query(byte[].class).single();
        assertFalse(new String(stored, java.nio.charset.StandardCharsets.UTF_8).contains(secret));

        String rotated = UUID.randomUUID().toString();
        mvc.perform(put(path).with(user(admin, "ADMIN")).contentType(JSON).content(body.formatted(rotated)))
                .andExpect(status().isNoContent());
        assertEquals(rotated, providers.resolve(id).apiKey());
        mvc.perform(put(path).with(user(admin, "ADMIN")).contentType(JSON).content("""
                {"provider":"OLLAMA","model":"local:small"}
                """)).andExpect(status().isNoContent());
        assertNull(providers.resolve(id).apiKey());
        mvc.perform(put(path).with(user(admin, "ADMIN")).contentType(JSON).content("""
                {"provider":"RULES"}
                """)).andExpect(status().isNoContent());
        assertNull(providers.resolve(id).model());
        mvc.perform(delete(path).with(user(admin, "ADMIN"))).andExpect(status().isNoContent());
        assertNull(providers.resolve(id));
    }

    @Test
    void investigationsRequireAccessToTheIncidentProject() throws Exception {
        String admin = randomUser();
        String project = createProject(admin, createWorkspace(admin));
        String service = registerService(admin, project);
        String other = createProject(admin, createWorkspace(admin));
        String response = mvc.perform(post(API + "/incidents").with(user(admin, "ADMIN"))
                .header(PROJECT, project).contentType(JSON).content("""
                        {"rootServiceId":"%s","title":"Checkout unavailable",
                         "description":"Service returned errors during checkout","severity":"SEV2"}
                        """.formatted(service)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String incident = JsonPath.read(response, "$.incident.id");
        String incidents = API + "/incidents";
        mvc.perform(get(incidents).with(user(admin, "ADMIN")).header(PROJECT, other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(incidents).with(user(admin, "ADMIN")).header(PROJECT, project))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(incident));
        mvc.perform(get(incidents + "/" + incident).with(user(admin, "ADMIN")).header(PROJECT, other))
                .andExpect(status().isNotFound());
        mvc.perform(patch(incidents + "/" + incident + "/acknowledge")
                .with(user(admin, "ADMIN")).header(PROJECT, other)).andExpect(status().isNotFound());
        String path = API + "/incidents/" + incident + "/investigate";
        mvc.perform(post(path).with(user(admin, "ADMIN")).header(PROJECT, other))
                .andExpect(status().isNotFound());
        mvc.perform(post(path).with(user(randomUser(), "ADMIN")).header(PROJECT, project))
                .andExpect(status().isNotFound());
        mvc.perform(post(path).with(user(admin, "ADMIN")).header(PROJECT, project))
                .andExpect(status().isServiceUnavailable());
    }

    private static final String PROJECT = "X-OpsPilot-Project";

    private static final String API = "/api/v1";

    private static final String JSON = "application/json";

    private static String randomUser() {
        return UUID.randomUUID().toString();
    }

    private org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor user(
            String subject, String role) {

        return jwt()
                .jwt(builder -> builder
                        .issuer(ISSUER)
                        .subject(subject)
                        .claim("azp", "opspilot-ui")
                        .claim("email", subject + "@example.com")
                        .claim("email_verified", true))
                .authorities(
                        new SimpleGrantedAuthority("ROLE_" + role));
    }

    private String createWorkspace(String admin) throws Exception {

        String response = mvc.perform(
                post(API + "/workspaces")
                        .with(user(admin, "ADMIN"))
                        .contentType(JSON)
                        .content("""
                                {"name":"Engineering"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return JsonPath.read(response, "$.id");
    }

    private String createProject(
            String admin, String workspace) throws Exception {

        String response = mvc.perform(
                post(API + "/workspaces/" + workspace + "/projects")
                        .with(user(admin, "ADMIN"))
                        .contentType(JSON)
                        .content("""
                                {"name":"Production"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return JsonPath.read(response, "$.id");
    }

    private String registerService(
            String admin, String project) throws Exception {

        String response = mvc.perform(
                post(API + "/services")
                        .with(user(admin, "ADMIN"))
                        .header(PROJECT, project)
                        .contentType(JSON)
                        .content("""
                                {
                                  "serviceKey":"payment-service",
                                  "displayName":"Payment Service",
                                  "environment":"PRODUCTION"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return JsonPath.read(response, "$.id");
    }
    @Test
void anonymousUserCannotListWorkspaces() throws Exception {

    mvc.perform(get(API + "/workspaces"))
            .andExpect(status().isUnauthorized());
}
@Test
void workspaceIsInvisibleToAnotherAdministrator()
        throws Exception {

    String adminA = randomUser();
    String adminB = randomUser();

    String workspace = createWorkspace(adminA);

    mvc.perform(
            get(API + "/workspaces/" + workspace + "/projects")
                .with(user(adminB, "ADMIN"))
        )
        .andExpect(status().isNotFound());

    mvc.perform(
            get(API + "/workspaces")
                .with(user(adminB, "ADMIN"))
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
}
@Test
void servicesAreIsolatedByProject() throws Exception {

    String adminA = randomUser();
    String adminB = randomUser();

    String workspaceA = createWorkspace(adminA);
    String workspaceB = createWorkspace(adminB);

    String projectA = createProject(adminA, workspaceA);
    String projectB = createProject(adminB, workspaceB);

    String serviceA = registerService(adminA, projectA);
    String serviceB = registerService(adminB, projectB);

    assertNotEquals(serviceA, serviceB);

    mvc.perform(
            get(API + "/services/" + serviceA)
                .with(user(adminA, "ADMIN"))
                .header(PROJECT, projectA)
        )
        .andExpect(status().isOk());

    mvc.perform(
            get(API + "/services/" + serviceB)
                .with(user(adminA, "ADMIN"))
                .header(PROJECT, projectA)
        )
        .andExpect(status().isNotFound());

    mvc.perform(
            get(API + "/services")
                .with(user(adminA, "ADMIN"))
                .header(PROJECT, projectA)
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(1));

    mvc.perform(
            get(API + "/services")
                .with(user(adminA, "ADMIN"))
        )
        .andExpect(status().isBadRequest());
}
@Test
void crossProjectDependencyIsRejected()
        throws Exception {

    String admin = randomUser();
    String workspace = createWorkspace(admin);

    String projectA = createProject(admin, workspace);

    String projectResponse = mvc.perform(
            post(API + "/workspaces/" + workspace + "/projects")
                .with(user(admin, "ADMIN"))
                .contentType(JSON)
                .content("""
                    {"name":"Second Project"}
                    """)
        )
        .andExpect(status().isCreated())
        .andReturn().getResponse().getContentAsString();

    String projectB = JsonPath.read(projectResponse, "$.id");

    String serviceA = registerService(admin, projectA);
    String serviceB = registerService(admin, projectB);

    mvc.perform(
            post(API + "/services/" + serviceA + "/dependencies")
                .with(user(admin, "ADMIN"))
                .header(PROJECT, projectA)
                .contentType(JSON)
                .content("""
                    {"providerServiceId":"%s"}
                    """.formatted(serviceB))
        )
        .andExpect(status().isNotFound());

    // Verify that the database rejects it independently.
    assertThrows(
        DataIntegrityViolationException.class,
        () -> jdbc.sql("""
            INSERT INTO service_dependencies (
                consumer_service_id,
                provider_service_id,
                created_at
            )
            VALUES (:consumer, :provider, now())
            """)
            .param("consumer", UUID.fromString(serviceA))
            .param("provider", UUID.fromString(serviceB))
            .update()
    );
}
@Test
void invitationGrantsOnlySpecifiedAccess()
        throws Exception {

    String admin = randomUser();
    String viewer = randomUser();

    String workspace = createWorkspace(admin);
    String project = createProject(admin, workspace);

    registerService(admin, project);

    String invitationResponse = mvc.perform(
            post(API + "/workspaces/" + workspace + "/invitations")
                .with(user(admin, "ADMIN"))
                .contentType(JSON)
                .content("""
                    {
                      "projectId":"%s",
                      "email":"%s@example.com",
                      "role":"VIEWER"
                    }
                    """.formatted(project, viewer))
        )
        .andExpect(status().isCreated())
        .andReturn().getResponse().getContentAsString();

    String token = JsonPath.read(invitationResponse, "$.token");

    // A different account cannot consume the invitation.
    mvc.perform(
            post(API + "/invitations/accept")
                .with(user(randomUser(), "VIEWER"))
                .contentType(JSON)
                .content("""
                    {"token":"%s"}
                    """.formatted(token))
        )
        .andExpect(status().isBadRequest());

    // The intended account accepts it.
    mvc.perform(
            post(API + "/invitations/accept")
                .with(user(viewer, "VIEWER"))
                .contentType(JSON)
                .content("""
                    {"token":"%s"}
                    """.formatted(token))
        )
        .andExpect(status().isNoContent());

    // Viewer can read.
    mvc.perform(
            get(API + "/services")
                .with(user(viewer, "VIEWER"))
                .header(PROJECT, project)
        )
        .andExpect(status().isOk());

    // Viewer cannot register services.
    mvc.perform(
            post(API + "/services")
                .with(user(viewer, "VIEWER"))
                .header(PROJECT, project)
                .contentType(JSON)
                .content("""
                    {
                      "serviceKey":"new-service",
                      "displayName":"New Service",
                      "environment":"PRODUCTION"
                    }
                    """)
        )
        .andExpect(status().isForbidden());

    // Token cannot be reused.
    mvc.perform(
            post(API + "/invitations/accept")
                .with(user(viewer, "VIEWER"))
                .contentType(JSON)
                .content("""
                    {"token":"%s"}
                    """.formatted(token))
        )
        .andExpect(status().isBadRequest());

    String identityResponse = mvc.perform(
            get(API + "/identity/me")
                .with(user(viewer, "VIEWER"))
        )
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();

    String identityId = JsonPath.read(identityResponse, "$.id");

    mvc.perform(get(API + "/workspaces/" + workspace + "/members").with(user(admin, "ADMIN")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.identityId == '" + identityId + "')].projectRoles['" + project + "']")
                    .value(org.hamcrest.Matchers.contains("VIEWER")));

    mvc.perform(
            delete(API + "/workspaces/" + workspace
                    + "/members/" + identityId)
                .with(user(admin, "ADMIN"))
        )
        .andExpect(status().isNoContent());

    // Same authenticated identity; access is now denied.
    mvc.perform(
            get(API + "/services")
                .with(user(viewer, "VIEWER"))
                .header(PROJECT, project)
        )
        .andExpect(status().isNotFound());
}

    private org.springframework.test.web.servlet.request.RequestPostProcessor machine(String client) {
        return jwt().jwt(token -> token.subject("agent-subject")
                        .claim("azp", "agent").claim("client_id", client))
                .authorities(new SimpleGrantedAuthority("ROLE_INTEGRATION"));
    }

    @Test
    void pushGrantsAreScopedAndRetriesDoNotChangeThresholds() throws Exception {
        String admin = randomUser();
        String workspace = createWorkspace(admin);
        String project = createProject(admin, workspace);
        String other = createProject(admin, createWorkspace(admin));
        String id = registerService(admin, project);
        String settings = API + "/services/" + id + "/monitoring";
        String events = API + "/integrations/services/" + id + "/events";
        String grant = """
                {"clientId":"agent","subjectId":"agent-subject","granted":true}
                """;
        String policy = """
                {"mode":"PUSH","enabled":true,"intervalSeconds":10,"failureThreshold":2,"recoveryThreshold":2}
                """;

        mvc.perform(put(settings).header(PROJECT, project)
                .with(user(admin, "VIEWER")).contentType(JSON).content(policy))
                .andExpect(status().isForbidden());
        mvc.perform(put(settings).header(PROJECT, other)
                .with(user(admin, "ADMIN")).contentType(JSON).content(policy))
                .andExpect(status().isNotFound());
        mvc.perform(put(settings).header(PROJECT, project)
                .with(user(admin, "ADMIN")).contentType(JSON).content(policy))
                .andExpect(status().isNoContent());

        var start = java.time.Instant.now().minusSeconds(60);
        UUID first = UUID.randomUUID();
        String failure = event(first, start, 503);
        mvc.perform(post(events).contentType(JSON).content(failure))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(events).with(user(admin, "ADMIN")).contentType(JSON).content(failure))
                .andExpect(status().isForbidden());
        mvc.perform(post(events).with(machine("agent")).contentType(JSON).content(failure))
                .andExpect(status().isForbidden());
        mvc.perform(put(settings + "/grants").with(user(admin, "ADMIN")).header(PROJECT, project)
                .contentType(JSON).content(grant)).andExpect(status().isNoContent());
        mvc.perform(get(settings).with(user(admin, "ADMIN")).header(PROJECT, project))
                .andExpect(status().isOk()).andExpect(jsonPath("$.grants[0].clientId").value("agent"));
        mvc.perform(post(events).with(machine("agent")).contentType(JSON)
                .content(failure.replace("\"httpStatus\":503", "\"httpStatus\":200")))
                .andExpect(status().isBadRequest());
        mvc.perform(post(events).with(machine("agent")).contentType(JSON)
                .content(event(UUID.randomUUID(), start.minusSeconds(90000), 503)))
                .andExpect(status().isBadRequest());
        mvc.perform(post(events).with(machine("other")).contentType(JSON).content(failure))
                .andExpect(status().isForbidden());
        mvc.perform(post(events).with(machine("agent")).contentType(JSON).content(failure))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duplicate").value(false));
        mvc.perform(post(events).with(machine("agent")).contentType(JSON)
                .content(event(first, start.plusSeconds(1), 503)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duplicate").value(true));
        String health = API + "/monitoring/" + id;
        mvc.perform(get(health).with(user(admin, "ADMIN")).header(PROJECT, project))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalChecks").value(1));
        mvc.perform(get(health).with(user(admin, "ADMIN")).header(PROJECT, other))
                .andExpect(status().isNotFound());
        mvc.perform(get(API + "/monitoring").with(user(admin, "ADMIN")).header(PROJECT, other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));

        String[] states = {"DOWN", "DOWN", "UP"};
        for (int i = 0; i < states.length; i++) {
            mvc.perform(post(events).with(machine("agent")).contentType(JSON)
                    .content(event(UUID.randomUUID(), start.plusSeconds(2 + i), i == 0 ? 503 : 200)))
                    .andExpect(status().isOk());
            mvc.perform(get(health).with(user(admin, "ADMIN")).header(PROJECT, project))
                    .andExpect(jsonPath("$.status").value(states[i]))
                    .andExpect(jsonPath("$.lastIncidentId").isNotEmpty());
        }

        mvc.perform(put(settings + "/grants").with(user(admin, "ADMIN")).header(PROJECT, project)
                .contentType(JSON).content(grant.replace("true", "false"))).andExpect(status().isNoContent());
        mvc.perform(post(events).with(machine("agent")).contentType(JSON).content(failure))
                .andExpect(status().isForbidden());
    }

    @Test
    void simultaneousRetriesCountOnceAndDisabledPushRollsBackReceipt() throws Exception {
        String admin = randomUser();
        String project = createProject(admin, createWorkspace(admin));
        String id = registerService(admin, project);
        String settings = API + "/services/" + id + "/monitoring";
        String events = API + "/integrations/services/" + id + "/events";
        String payload = event(UUID.randomUUID(), java.time.Instant.now().minusSeconds(1), 503);
        mvc.perform(put(settings + "/grants").with(user(admin, "ADMIN")).header(PROJECT, project)
                .contentType(JSON).content("""
                        {"clientId":"agent","subjectId":"agent-subject","granted":true}
                        """)).andExpect(status().isNoContent());
        mvc.perform(post(events).with(machine("agent")).contentType(JSON).content(payload))
                .andExpect(status().isConflict());

        mvc.perform(put(settings).with(user(admin, "ADMIN")).header(PROJECT, project)
                .contentType(JSON).content("""
                        {"mode":"PUSH","enabled":true,"intervalSeconds":30,
                         "failureThreshold":1,"recoveryThreshold":2}
                        """)).andExpect(status().isNoContent());

        var start = new java.util.concurrent.CyclicBarrier(4);
        java.util.concurrent.Callable<Boolean> deliver = () -> {
            start.await(5, java.util.concurrent.TimeUnit.SECONDS);
            var response = mvc.perform(post(events).with(machine("agent")).contentType(JSON).content(payload))
                    .andExpect(status().isOk()).andReturn().getResponse();
            return JsonPath.read(response.getContentAsString(), "$.duplicate");
        };
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            int accepted = 0;
            for (var result : workers.invokeAll(java.util.Collections.nCopies(4, deliver))) {
                if (!result.get()) {
                    accepted++;
                }
            }
            assertEquals(1, accepted);
        }
        mvc.perform(get(API + "/monitoring/" + id).with(user(admin, "ADMIN")).header(PROJECT, project))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalChecks").value(1))
                .andExpect(jsonPath("$.status").value("DOWN"));
        assertEquals(1, jdbc.sql("SELECT count(*) FROM incidents WHERE root_service_id = ?")
                .param(UUID.fromString(id)).query(Integer.class).single());
    }

    private String event(UUID id, java.time.Instant time, int status) {
        return """
                {"eventId":"%s","checkedAt":"%s","outcome":"%s","httpStatus":%d,"latencyMs":12}
                """.formatted(id, time, status == 200 ? "SUCCESS" : "HTTP_ERROR", status);
    }

    @Autowired
    com.opspilot.monitoring.persistence.PolicyRepository policies;

    @Autowired
    com.opspilot.monitoring.application.PolicyService policyService;

    @Test
    void onlyApprovedEndpointsCanBeClaimedAndLateResultsAreIgnored() throws Exception {
        String admin = randomUser();
        String project = createProject(admin, createWorkspace(admin));
        String service = registerService(admin, project);
        String settings = API + "/services/" + service + "/monitoring";
        String url = "https://example.com/health";
        String response = mvc.perform(post(settings + "/endpoints").with(user(admin, "ADMIN"))
                .header(PROJECT, project).contentType(JSON).content("{\"url\":\"" + url + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String endpoint = JsonPath.read(response, "$.id");
        String policy = """
                {"mode":"PULL","endpointId":"%s","enabled":true,"intervalSeconds":10,
                 "failureThreshold":1,"recoveryThreshold":1}
                """;
        mvc.perform(put(settings).with(user(admin, "ADMIN")).header(PROJECT, project)
                .contentType(JSON).content(policy.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest());
        mvc.perform(put(settings).with(user(admin, "ADMIN")).header(PROJECT, project)
                .contentType(JSON).content(policy.formatted(endpoint))).andExpect(status().isNoContent());
        mvc.perform(get(settings).with(user(admin, "ADMIN")).header(PROJECT, project))
                .andExpect(status().isOk()).andExpect(jsonPath("$.policy.mode").value("PULL"));
        var claim = claimOnceAcrossWorkers();
        jdbc.sql("UPDATE monitoring_policies SET next_due_at = now() - interval '1 second' WHERE service_id = ?")
                .param(UUID.fromString(service)).update();
        policyService.finish(claim, new com.opspilot.monitoring.domain.HealthObservation(
                java.time.Instant.now(), com.opspilot.monitoring.domain.HealthObservation.Outcome.SUCCESS, 200, 1));
        mvc.perform(get(API + "/monitoring/" + service).with(user(admin, "ADMIN")).header(PROJECT, project))
                .andExpect(status().isNotFound());
        var replacement = policies.claim().orElseThrow();
        assertEquals(claim.serviceId(), replacement.serviceId());
        assertNotEquals(claim.claimId(), replacement.claimId());
        claim = replacement;
        policyService.finish(claim, new com.opspilot.monitoring.domain.HealthObservation(
                java.time.Instant.now().minusSeconds(5),
                com.opspilot.monitoring.domain.HealthObservation.Outcome.TIMEOUT, null, 10));
        mvc.perform(get(API + "/monitoring/" + service).with(user(admin, "ADMIN")).header(PROJECT, project))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DOWN"));
        assertTrue(policies.claim().isEmpty());
        mvc.perform(put(settings).with(user(admin, "ADMIN")).header(PROJECT, project)
                .contentType(JSON).content(policy.formatted(endpoint))).andExpect(status().isNoContent());
        claim = policies.claim().orElseThrow();
        assertEquals(url, claim.url());
        assertTrue(policies.claim().isEmpty());
        mvc.perform(put(settings).with(user(admin, "ADMIN")).header(PROJECT, project)
                .contentType(JSON).content(policy.formatted(endpoint).replace("true", "false")))
                .andExpect(status().isNoContent());
        policyService.finish(claim, new com.opspilot.monitoring.domain.HealthObservation(
                java.time.Instant.now(), com.opspilot.monitoring.domain.HealthObservation.Outcome.TIMEOUT, null, 10));
        assertTrue(policies.claim().isEmpty());
        mvc.perform(get(API + "/monitoring/" + service).with(user(admin, "ADMIN")).header(PROJECT, project))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalChecks").value(1));
    }

    private com.opspilot.monitoring.persistence.PolicyRepository.Claim claimOnceAcrossWorkers()
            throws Exception {
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var start = new java.util.concurrent.CyclicBarrier(4);
            java.util.concurrent.Callable<java.util.Optional<com.opspilot.monitoring.persistence.PolicyRepository.Claim>>
                    claim = () -> {
                        start.await(5, java.util.concurrent.TimeUnit.SECONDS);
                        return policies.claim();
                    };
            var results = workers.invokeAll(java.util.Collections.nCopies(4, claim));
            var claims = new java.util.ArrayList<com.opspilot.monitoring.persistence.PolicyRepository.Claim>();
            for (var result : results) {
                result.get().ifPresent(claims::add);
            }
            assertEquals(1, claims.size());
            return claims.getFirst();
        }
    }
}
