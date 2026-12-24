package io.github.jframe.autoconfigure;

import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdkBuilder;
import io.quarkus.opentelemetry.runtime.AutoConfiguredOpenTelemetrySdkBuilderCustomizer;
import lombok.extern.slf4j.Slf4j;

import java.util.HashMap;
import java.util.Map;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * Applies the runtime {@code jframe.otlp.{traces,metrics,logs}.enabled} toggles to the OTel SDK.
 *
 * <p>Disabled signals get {@code otel.{signal}.exporter=none}, overriding Quarkus' {@code cdi} because the last
 * property supplier wins. The {@code quarkus.otel.*.enabled} properties are build-time only.
 */
@Slf4j
@ApplicationScoped
public class OtlpSignalExporterCustomizer implements AutoConfiguredOpenTelemetrySdkBuilderCustomizer {

    private static final String EXPORTER_NONE = "none";

    private final OpenTelemetryConfig otlpConfig;

    /**
     * CDI injection constructor.
     *
     * @param otlpConfig the jframe OTLP configuration bean
     */
    @Inject
    OtlpSignalExporterCustomizer(final OpenTelemetryConfig otlpConfig) {
        this.otlpConfig = otlpConfig;
    }

    /**
     * CDI proxy constructor — do not use directly.
     */
    OtlpSignalExporterCustomizer() {
        this(null);
    }

    @Override
    public void customize(final AutoConfiguredOpenTelemetrySdkBuilder builder) {
        final Map<String, String> overrides = buildExporterOverrides();
        if (!overrides.isEmpty()) {
            log.debug("Disabling OTel signal exporters: {}", overrides.keySet());
            builder.addPropertiesSupplier(() -> overrides);
        }
    }

    private Map<String, String> buildExporterOverrides() {
        final Map<String, String> overrides = new HashMap<>();
        if (!otlpConfig.tracesEnabled()) {
            overrides.put("otel.traces.exporter", EXPORTER_NONE);
        }
        if (!otlpConfig.metricsEnabled()) {
            overrides.put("otel.metrics.exporter", EXPORTER_NONE);
        }
        if (!otlpConfig.logsEnabled()) {
            overrides.put("otel.logs.exporter", EXPORTER_NONE);
        }
        return overrides;
    }
}
