package com.minibank.minibank.transaction;

import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import com.minibank.minibank.common.exception.AccountNotFoundException; // O tu excepción 404 equivalente

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class TransactionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TransactionService transactionService;

    @Test
    @DisplayName("Debe retornar 401 Unauthorized si se intenta transferir sin autenticación")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        // Arrange: un request válido pero sin token JWT
        TransferRequest request = new TransferRequest(1L, 2L, new BigDecimal("100.00"));

        // Act & Assert
        mockMvc.perform(post("/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "key-unauth-test")
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Debe retornar 400 Bad Request cuando el payload tiene datos inválidos (monto negativo)")
    void shouldReturn400WhenInvalidPayload() throws Exception {
        // Arrange
        TransferRequest invalidRequest = new TransferRequest(1L, 2L, new BigDecimal("-50.00"));

        // Act & Assert
        mockMvc.perform(post("/transfers")
                        .with(user("chavo").roles("USER")) // <-- Autenticación explícita para MockMvc
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "key-validation-test")
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Debe retornar 404 Not Found cuando la cuenta origen no pertenece al usuario autenticado (Anti-IDOR)")
    void shouldReturn404WhenAccountDoesNotBelongToUser() throws Exception {
        // Arrange: Chavo autenticado intenta transferir desde la cuenta 99L
        TransferRequest request = new TransferRequest(99L, 2L, new BigDecimal("50.00"));

        // Entrenamos al mock para que lance la excepción que mapea a 404
        when(transactionService.transfer(any(TransferRequest.class), any(String.class)))
                .thenThrow(new AccountNotFoundException(99L));

        // Act & Assert
        mockMvc.perform(post("/transfers")
                        .with(user("chavo").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "key-idor-test")
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound());
    }

}