package com.influencer.upload.api.web.error;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;

/** ResponseStatusException giữ đúng status/reason, không bị ép thành 404. */
class GlobalExceptionHandlerStatusTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void status404_khôngReason_NOT_FOUND() {
        ResponseEntity<ErrorResponse> res = handler.handleStatus(new ResponseStatusException(HttpStatus.NOT_FOUND));
        assertThat(res.getStatusCode().value()).isEqualTo(404);
        assertThat(res.getBody().code()).isEqualTo("NOT_FOUND");
        assertThat(res.getBody().message()).isEqualTo("Not found");
    }

    @Test
    void status4xxKhác_giữStatusVàReason() {
        ResponseEntity<ErrorResponse> res = handler.handleStatus(new ResponseStatusException(HttpStatus.CONFLICT, "trùng"));
        assertThat(res.getStatusCode().value()).isEqualTo(409);
        assertThat(res.getBody().status()).isEqualTo(409);
        assertThat(res.getBody().code()).isEqualTo("REQ_002");
        assertThat(res.getBody().error()).isEqualTo("Conflict");
        assertThat(res.getBody().message()).isEqualTo("trùng");
    }

    @Test
    void status5xx_SYS_001() {
        ResponseEntity<ErrorResponse> res = handler.handleStatus(
                new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "bảo trì"));
        assertThat(res.getStatusCode().value()).isEqualTo(503);
        assertThat(res.getBody().code()).isEqualTo("SYS_001");
    }
}
