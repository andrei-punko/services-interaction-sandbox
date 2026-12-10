package by.andd3dfx.templateapp.health;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

/**
 * Reports the state of articles-service through the facade health endpoint,
 * so the facade becomes unhealthy when its downstream dependency is unavailable.
 *
 * <p>The built-in Actuator health endpoint knows only about its own components
 * (disk space, database, ...), so a remote service has to be added as a component of
 * that endpoint. Spring Boot aggregates all {@link HealthIndicator} beans, which makes
 * this one appear as the {@code articlesService} component of {@code /actuator/health}
 * and makes the facade answer {@code 503} while articles-service is down.
 * That is what Docker Compose gating
 * ({@code depends_on} with {@code condition: service_healthy}) relies on.
 *
 * <p>The health URL is the plain HTTP management port of articles-service
 * ({@code 9083}), not its TLS business port ({@code 9082}). Container healthchecks run
 * BusyBox {@code wget}, which cannot verify the self-signed certificate used by
 * articles-service, and cannot present a client certificate if mTLS is enabled later,
 * so it cannot reach {@code https://articles-service:9082}. The management port is
 * exposed only inside the Docker network, so health details are not published to the host.
 */
@Component
@RequiredArgsConstructor
public class ArticlesServiceHealthIndicator implements HealthIndicator {

    private static final String UP = "UP";

    private final RestTemplate restTemplate;

    /**
     * Plain HTTP health endpoint of articles-service, used for the dependency check.
     * It is configured as {@code articles-service.health-url} and points to the
     * management port ({@code 9083}) of articles-service.
     */
    @Value("${articles-service.health-url}")
    private String healthUrl;

    @Override
    public Health health() {
        try {
            JsonNode response = restTemplate.getForObject(healthUrl, JsonNode.class);
            String status = response == null ? null : response.path("status").asText(null);
            if (UP.equals(status)) {
                return Health.up()
                    .withDetail("articlesService", healthUrl)
                    .build();
            }
            return Health.down()
                .withDetail("articlesService", healthUrl)
                .withDetail("status", status)
                .build();
        } catch (RestClientException ex) {
            return Health.down(ex)
                .withDetail("articlesService", healthUrl)
                .build();
        }
    }
}
