package com.opspilot.monitoring.application;

import com.opspilot.monitoring.domain.HealthObservation;
import com.opspilot.monitoring.domain.MonitoringPolicy;
import com.opspilot.monitoring.persistence.PolicyRepository;
import com.opspilot.monitoring.persistence.PolicyRepository.Claim;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@Transactional
public class PolicyService {

    private final PolicyRepository policies;
    private final MonitoringService monitoring;

    public PolicyService(PolicyRepository policies, MonitoringService monitoring) {
        this.policies = policies;
        this.monitoring = monitoring;
    }

    public void save(UUID serviceId, MonitoringPolicy policy) {
        if (policy.endpointId() != null && policies.endpoints(serviceId).stream()
                .noneMatch(endpoint -> endpoint.id().equals(policy.endpointId()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Endpoint is not approved for this service");
        }
        policies.save(serviceId, policy);
    }

    public void finish(Claim claim, HealthObservation observation) {
        // A replacement policy invalidates in-flight work by clearing the claim.
        if (policies.complete(claim)) {
            var policy = policies.find(claim.serviceId()).orElseThrow();
            record(claim.serviceId(), observation, policy);
        }
    }

    public void recordStatic(UUID serviceId, HealthObservation observation) {
        if (policies.find(serviceId).isEmpty()) {
            monitoring.record(serviceId, observation);
        }
    }

    public void recordPush(UUID serviceId, HealthObservation observation) {
        var policy = policies.lockPush(serviceId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Push monitoring is disabled"));
        record(serviceId, observation, policy);
    }

    private void record(UUID serviceId, HealthObservation observation, MonitoringPolicy policy) {
        monitoring.record(serviceId, observation, policy.failureThreshold(), policy.recoveryThreshold());
    }
}
