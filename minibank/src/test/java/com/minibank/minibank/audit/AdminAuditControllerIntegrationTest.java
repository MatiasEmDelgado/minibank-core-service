package com.minibank.minibank.audit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Testcontainers
class AdminAuditControllerIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:7");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditEventRepository auditEventRepository;

    @BeforeEach
    void setUp() {
        auditEventRepository.deleteAll();

        AuditEvent event1 = new AuditEvent(
                AuditEventType.TRANSFER_COMPLETED,
                100L,
                1L,
                2L,
                new BigDecimal("50.00"),
                "USD",
                501L,
                Map.of("channel", "WEB_API")
        );

        AuditEvent event2 = new AuditEvent(
                AuditEventType.TRANSFER_COMPLETED,
                200L,
                3L,
                4L,
                new BigDecimal("20.00"),
                "USD",
                502L,
                Map.of("channel", "WEB_API")
        );

        auditEventRepository.save(event1);
        auditEventRepository.save(event2);
    }

    @Test
    @DisplayName("Debe retornar 401 Unauthorized si se consulta sin autenticación")
    void shouldReturnUnauthorizedWhenAnonymous() throws Exception {
        mockMvc.perform(get("/admin/audit")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Debe retornar 403 Forbidden si consulta un usuario sin rol ADMIN")
    void shouldReturnForbiddenWhenUserIsNotAdmin() throws Exception {
        mockMvc.perform(get("/admin/audit")
                        .with(user("regular_user").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Debe retornar 200 OK con los eventos paginados cuando consulta un ADMIN")
    void shouldReturnAuditEventsWhenUserIsAdmin() throws Exception {
        mockMvc.perform(get("/admin/audit")
                        .with(user("admin_user").roles("ADMIN"))
                        .param("page", "0")
                        .param("size", "10")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].currency").value("USD"))
                .andExpect(jsonPath("$.content[0].eventType").value("TRANSFER_COMPLETED"));
    }

    @Test
    @DisplayName("Debe filtrar por userId correctamente cuando se pasa como query param")
    void shouldFilterByUserId() throws Exception {
        mockMvc.perform(get("/admin/audit")
                        .with(user("admin_user").roles("ADMIN"))
                        .param("userId", "100")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].userId").value(100))
                .andExpect(jsonPath("$.content[0].amount").value(50.00));
    }
}