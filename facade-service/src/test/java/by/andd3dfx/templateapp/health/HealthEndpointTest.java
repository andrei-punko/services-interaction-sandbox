package by.andd3dfx.templateapp.health;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

@SpringBootTest(properties = "articles-service.health-url=http://articles-service:9083/actuator/health")
@AutoConfigureMockMvc
class HealthEndpointTest {

    private static final String HEALTH_URL = "http://articles-service:9083/actuator/health";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private RestTemplate restTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldBeUpWhenArticlesServiceIsUp() throws Exception {
        JsonNode response = objectMapper.readTree("{\"status\":\"UP\"}");
        when(restTemplate.getForObject(HEALTH_URL, JsonNode.class)).thenReturn(response);

        mockMvc.perform(get("/actuator/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"))
            .andExpect(jsonPath("$.components.articlesService.status").value("UP"));
    }

    @Test
    void shouldBeDownWhenArticlesServiceIsUnreachable() throws Exception {
        when(restTemplate.getForObject(HEALTH_URL, JsonNode.class))
            .thenThrow(new ResourceAccessException("Connection refused"));

        mockMvc.perform(get("/actuator/health"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.status").value("DOWN"))
            .andExpect(jsonPath("$.components.articlesService.status").value("DOWN"));
    }
}
