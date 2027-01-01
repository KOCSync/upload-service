package com.influencer.upload.api.web.request;

import com.influencer.upload.api.web.InternalFileController;
import com.influencer.upload.core.application.port.in.InternalFileUseCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.test.context.TestPropertySource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** UPLOAD_INTERNAL_SECRET trống → API nội bộ tắt (404 NOT_FOUND), kể cả khi gửi header. */
@TestPropertySource(properties = "app.internal.secret=")
class InternalSecretConfigRequestTest extends ApiWebMvcTestBase {

    private static final String BASE = "/api/v1/internal/files/";

    @Test
    void secretTrống_mọiEndpointNộiBộ_404() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(get(BASE + id).header("X-Internal-Secret", "anything")).andExpectAll(error(404, "NOT_FOUND"));
        mvc.perform(get(BASE + id + "/url")).andExpectAll(error(404, "NOT_FOUND"));
        mvc.perform(delete(BASE + id).header("X-Internal-Secret", "")).andExpectAll(error(404, "NOT_FOUND"));
        mvc.perform(post(BASE + id + "/attach").contentType(JSON).content("""
                        {"ownerUserId":"%s","purpose":"CONTENT_DRAFT","entityType":"X","entityId":"%s"}"""
                        .formatted(UUID.randomUUID(), UUID.randomUUID())))
                .andExpectAll(error(404, "NOT_FOUND"));
        verify(files, never()).findById(any());
        verify(files, never()).findByIdForUpdate(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 16, 31})
    void secretNgắnHơn32KýTự_khôngKhởiĐộng(int length) {
        InternalFileUseCase useCase = Mockito.mock(InternalFileUseCase.class);
        assertThatThrownBy(() -> new InternalFileController("s".repeat(length), useCase))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(">= 32");
    }

    @Test
    void secretĐúng32KýTự_hoặcTrống_khởiĐộngĐược() {
        InternalFileUseCase useCase = Mockito.mock(InternalFileUseCase.class);
        assertThatCode(() -> new InternalFileController("s".repeat(32), useCase)).doesNotThrowAnyException();
        assertThatCode(() -> new InternalFileController("", useCase)).doesNotThrowAnyException();
    }
}
