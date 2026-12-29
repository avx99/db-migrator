package com.avx.migration.ui;

import com.avx.migration.config.MigrationUtilsProperties;
import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.Connector;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Serves the React console on a dedicated port ({@code migration.ui.port}, default 3333) when
 * {@code migration.ui.enabled=true}.
 * <p>
 * A second Tomcat connector is added to the application's embedded server and {@link UiPortFilter}
 * isolates it: on the UI port only the UI bundle and {@code /api/migrations/**} are reachable; the
 * host application's own endpoints stay on its main port.
 */
@Slf4j
@Configuration
@ConditionalOnProperty(name = "migration.ui.enabled", havingValue = "true")
@ConditionalOnClass(name = "org.apache.catalina.startup.Tomcat")
public class UiConfiguration {

    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> dbMigratorUiConnector(MigrationUtilsProperties properties) {
        return factory -> {
            var ui = properties.getUi();
            if (factory.getPort() == ui.getPort()) {
                throw new IllegalStateException("migration.ui.port (" + ui.getPort() + ") must differ from server.port");
            }
            var connector = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
            connector.setPort(ui.getPort());
            connector.setProperty("address", ui.getAddress());
            factory.addAdditionalTomcatConnectors(connector);
            log.info("DB Migrator UI available on http://{}:{}", "0.0.0.0".equals(ui.getAddress()) ? "localhost" : ui.getAddress(),
                    ui.getPort());
        };
    }

    @Bean
    public FilterRegistrationBean<UiPortFilter> dbMigratorUiFilter(MigrationUtilsProperties properties) {
        var registration = new FilterRegistrationBean<>(new UiPortFilter(properties));
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registration.setName("dbMigratorUiFilter");
        return registration;
    }
}
