package com.example.trading.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-183: this app has no authentication, and SPEC §27.5 says it listens on 127.0.0.1 only. It did
 * not: with no {@code server.address} Tomcat bound every interface, so any device on the same
 * network could call every endpoint, including the ones that write. The bind is now in
 * application.yml and pinned here.
 */
class ServerBindAddressTest {

    private static Properties yml() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties props = yaml.getObject();
        assertThat(props).isNotNull();
        return props;
    }

    @Test
    @DisplayName("Tomcat listens on the loopback address only")
    void serverBindsToLoopback() {
        assertThat(yml().getProperty("server.address")).isIn("127.0.0.1", "::1");
    }

    @Test
    @DisplayName("The port is still the one the scripts check")
    void portUnchanged() {
        String port = yml().getProperty("server.port");
        assertThat(port == null || port.equals("8080")).as("server.port is 8080 or unset").isTrue();
    }

    /**
     * The credentials file outside the repository (%USERPROFILE%\.intraday\application.yml) is
     * loaded on top of this one and could override the bind. It must never be checked in here, so
     * the bind this test pins is the one the repository controls.
     */
    @Test
    @DisplayName("No local override file lives in the repository")
    void noOverrideFileInRepo() {
        assertThat(Files.exists(Path.of(".intraday"))).isFalse();
    }
}
