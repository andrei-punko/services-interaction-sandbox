package by.andd3dfx.templateapp.health;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

@ExtendWith(MockitoExtension.class)
class ArticlesServiceHealthIndicatorTest {

    private static final String HEALTH_URL = "http://articles-service:9083/actuator/health";

    @Mock
    private RestTemplate restTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private ArticlesServiceHealthIndicator healthIndicator;

    @BeforeEach
    void setUp() {
        healthIndicator = new ArticlesServiceHealthIndicator(restTemplate);
        ReflectionTestUtils.setField(healthIndicator, "healthUrl", HEALTH_URL);
    }

    @Test
    void shouldBeUpWhenArticlesServiceIsUp() throws Exception {
        JsonNode response = objectMapper.readTree("{\"status\":\"UP\"}");
        when(restTemplate.getForObject(HEALTH_URL, JsonNode.class)).thenReturn(response);

        Health health = healthIndicator.health();

        assertThat(health.getStatus(), is(Status.UP));
        assertThat(health.getDetails().get("articlesService"), is(HEALTH_URL));
    }

    @Test
    void shouldBeDownWhenArticlesServiceReportsDown() throws Exception {
        JsonNode response = objectMapper.readTree("{\"status\":\"DOWN\"}");
        when(restTemplate.getForObject(HEALTH_URL, JsonNode.class)).thenReturn(response);

        Health health = healthIndicator.health();

        assertThat(health.getStatus(), is(Status.DOWN));
        assertThat(health.getDetails().get("status"), is("DOWN"));
    }

    @Test
    void shouldBeDownWhenArticlesServiceIsUnavailable() {
        when(restTemplate.getForObject(HEALTH_URL, JsonNode.class))
            .thenThrow(new ResourceAccessException("Connection refused"));

        Health health = healthIndicator.health();

        assertThat(health.getStatus(), is(Status.DOWN));
        assertThat(health.getDetails().get("error").toString(), containsString("Connection refused"));
    }

    @Test
    void shouldBeDownWhenArticlesServiceAnswersWithServerError() {
        when(restTemplate.getForObject(HEALTH_URL, JsonNode.class))
            .thenThrow(new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE));

        Health health = healthIndicator.health();

        assertThat(health.getStatus(), is(Status.DOWN));
        assertThat(health.getDetails().get("error").toString(), containsString("503"));
    }
}
