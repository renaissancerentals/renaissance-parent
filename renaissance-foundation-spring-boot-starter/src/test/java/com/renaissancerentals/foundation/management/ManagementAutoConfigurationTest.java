package com.renaissancerentals.foundation.management;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ManagementAutoConfigurationTest {

    private static final String EXPOSURE = "management.endpoints.web.exposure.include";

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(ManagementAutoConfiguration.class));

    @Test
    void onlyHealthByDefault() {
        runner.run(context ->
                assertThat(context.getEnvironment().getProperty(EXPOSURE)).isEqualTo("health"));
    }

    @Test
    void siteCanOptIn() {
        runner.withPropertyValues(EXPOSURE + "=health,prometheus")
                .run(context -> assertThat(context.getEnvironment().getProperty(EXPOSURE))
                        .isEqualTo("health,prometheus"));
    }
}
