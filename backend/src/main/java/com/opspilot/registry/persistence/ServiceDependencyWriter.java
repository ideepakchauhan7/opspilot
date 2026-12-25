package com.opspilot.registry.persistence;

import com.opspilot.registry.domain.ServiceDependency;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ServiceDependencyWriter {

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional(
            propagation = Propagation.MANDATORY
    )
    public void insert(ServiceDependency dependency) {

        entityManager.persist(dependency);
    }
}