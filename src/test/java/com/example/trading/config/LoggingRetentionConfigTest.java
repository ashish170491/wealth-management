package com.example.trading.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-008: at {@code max-history: 5} a long weekend left about two trading days of logs, too short
 * for a post-mortem. Thirty days at the measured ~0.7 MB per ordinary day is about 21 MB, well
 * inside the 100 MB cap (a heavy screening day can run to several 10 MB segments, and the cap then
 * removes the oldest archives first, which is bounded and safe).
 */
class LoggingRetentionConfigTest {

    private static Properties yml() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties props = yaml.getObject();
        assertThat(props).isNotNull();
        return props;
    }

    @Test
    @DisplayName("Logs are kept for at least 30 days")
    void keepsThirtyDays() {
        String v = yml().getProperty("logging.logback.rollingpolicy.max-history");
        assertThat(v).isNotNull();
        assertThat(Integer.parseInt(v)).isGreaterThanOrEqualTo(30);
    }

    @Test
    @DisplayName("The size cap leaves room for 30 ordinary days")
    void capLeavesRoom() {
        String cap = yml().getProperty("logging.logback.rollingpolicy.total-size-cap");
        assertThat(cap).isNotNull().endsWith("MB");
        int mb = Integer.parseInt(cap.replace("MB", "").trim());
        // ~0.7 MB per ordinary day, measured on logs/ archives in Dec 2026.
        assertThat(mb).isGreaterThanOrEqualTo((int) Math.ceil(30 * 0.7));
    }
}
