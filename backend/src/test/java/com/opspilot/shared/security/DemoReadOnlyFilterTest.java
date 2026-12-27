package com.opspilot.shared.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;

class DemoReadOnlyFilterTest {
    @Test
    void blocksAllWritesAndPrivateSettingsWhilePermittingReadAuthorization() throws Exception {
        for (String method : new String[]{"POST", "PUT", "PATCH", "DELETE"}) {
            for (String path : new String[]{"/api/v1/incidents", "/api/v1/integrations/services/a/events",
                    "/api/v1/workspaces", "/api/v1/incidents/a/investigate"}) {
                check(method, path, false);
            }
        }
        check("GET", "/api/v1/services/a/monitoring", false);
        check("GET", "/api/v1/projects/a/ai", false);
        check("GET", "/api/v1/workspaces/a/members", false);
        check("GET", "/api/v1/monitoring", true);
        check("GET", "/api/v1/incidents", true);
        check("GET", "/api/v1/identity/me", true);
        check("GET", "/actuator/health", true);
    }

    private void check(String method, String path, boolean allowed) throws Exception {
        var request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        var response = new MockHttpServletResponse();
        var continued = new AtomicBoolean();
        new DemoReadOnlyFilter().doFilter(request, response, (req, res) -> continued.set(true));
        assertEquals(allowed, continued.get(), method + " " + path);
        if (!allowed) assertEquals(403, response.getStatus());
    }
}
