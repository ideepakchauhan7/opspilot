package com.opspilot.monitoring.config;

import com.opspilot.monitoring.infrastructure.HttpHealthProbe;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(MonitoringProperties.class)
public class MonitoringConfiguration {

    @Bean(
            name = "healthWorkers",
            destroyMethod = "shutdownNow"
    )
    public ExecutorService healthWorkers(
            MonitoringProperties properties
    ) {

        return Executors.newFixedThreadPool(
                properties.parallelism(),

                Thread.ofPlatform()
                        .name("health-check-", 0)
                        .factory()
        );
    }

    @Bean(destroyMethod = "close")
    public HttpHealthProbe staticProbe(MonitoringProperties properties) {
        return HttpHealthProbe.forStaticTargets(properties.connectTimeout(), properties.requestTimeout());
    }

    @Bean(destroyMethod = "close")
    public HttpHealthProbe httpHealthProbe(
            MonitoringProperties properties
    ) {

        return new HttpHealthProbe(
                properties.connectTimeout(),
                properties.requestTimeout()
        );
    }
}