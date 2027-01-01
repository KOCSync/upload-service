package com.influencer.upload.api.web;

import com.influencer.upload.api.web.dto.AttachRequest;
import com.influencer.upload.api.web.dto.InternalFileResponse;
import com.influencer.upload.api.web.dto.SignedUrlResponse;
import com.influencer.upload.core.application.port.in.InternalFileUseCase;
import com.influencer.upload.core.domain.exception.OperationNotPermittedException;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.UUID;

/**
 * API nội bộ cho content-service / business-service. Header {@code X-Internal-Secret} = UPLOAD_INTERNAL_SECRET
 * (internal secret chung, bootstrap/create-service-secrets.sh đồng bộ); trống = tắt (404).
 * {@code X-Caller} (vd content-service) ghi vào updated_by. Traefik chặn /api/v1/internal/** từ internet.
 */
@RestController
@RequestMapping("/api/v1/internal/files")
public class InternalFileController {

    private static final int MIN_SECRET = 32;

    private final byte[] secret;
    private final InternalFileUseCase useCase;

    public InternalFileController(@Value("${app.internal.secret:}") String secret, InternalFileUseCase useCase) {
        if (!secret.isEmpty() && secret.length() < MIN_SECRET) {
            throw new IllegalStateException("UPLOAD_INTERNAL_SECRET phải >= " + MIN_SECRET + " ký tự");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.useCase = useCase;
    }

    /**
     * Kiểm secret TRƯỚC khi Spring đọc/validate body và path (@ModelAttribute chạy trước khi resolve tham số
     * của handler): người không có secret nhận 403 (secret sai/thiếu) hoặc 404 (chưa cấu hình secret), không biết
     * được luật validation của body/path. Riêng sai method (405) sinh ra ở bước mapping, trước bước này.
     */
    @ModelAttribute
    void requireSecret(@RequestHeader(name = "X-Internal-Secret", required = false) String header) {
        check(header);
    }

    @PostMapping("/{fileId}/attach")
    public InternalFileResponse attach(@PathVariable UUID fileId, @Valid @RequestBody AttachRequest request,
                                       @RequestHeader(name = "X-Caller", required = false) String caller) {
        return InternalFileResponse.of(useCase.attach(fileId, request.toCommand(), caller));
    }

    @GetMapping("/{fileId}")
    public InternalFileResponse get(@PathVariable UUID fileId) {
        return InternalFileResponse.of(useCase.get(fileId));
    }

    /** Link tải có hạn (mặc định 300 giây, tối đa UPLOAD_MAX_URL_TTL). Service gọi tự kiểm quyền người xem. */
    @GetMapping("/{fileId}/url")
    public SignedUrlResponse url(@PathVariable UUID fileId,
                                 @RequestParam(defaultValue = "300") long ttl,
                                 @RequestParam(defaultValue = "false") boolean attachment) {
        return SignedUrlResponse.of(useCase.signedUrl(fileId, Duration.ofSeconds(ttl), attachment));
    }

    @DeleteMapping("/{fileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID fileId,
                       @RequestHeader(name = "X-Caller", required = false) String caller) {
        useCase.delete(fileId, caller);
    }

    private void check(String header) {
        if (secret.length == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (header == null || !MessageDigest.isEqual(secret, header.getBytes(StandardCharsets.UTF_8))) {
            throw new OperationNotPermittedException("Invalid internal secret");
        }
    }
}
