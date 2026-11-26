package com.influencer.upload.api.web;

import com.influencer.upload.api.security.CurrentActor;
import com.influencer.upload.api.web.dto.CreateUploadRequest;
import com.influencer.upload.api.web.dto.FileResponse;
import com.influencer.upload.api.web.dto.UploadTicketResponse;
import com.influencer.upload.core.application.port.in.UploadUseCase;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Trình duyệt: xin chữ ký → upload thẳng lên Cloudinary → complete → gửi fileId cho API nghiệp vụ.
 * Mọi thao tác chỉ trên file của chính người gọi (file người khác trả 404).
 */
@RestController
@RequestMapping("/api/v1/uploads")
@PreAuthorize("hasAnyRole('KOC', 'BUSINESS')")
public class UploadController {

    private final UploadUseCase useCase;

    public UploadController(UploadUseCase useCase) {
        this.useCase = useCase;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UploadTicketResponse create(@Valid @RequestBody CreateUploadRequest request,
                                       @AuthenticationPrincipal Jwt jwt) {
        return UploadTicketResponse.of(useCase.createUpload(CurrentActor.from(jwt), request.toCommand()));
    }

    @PostMapping("/{fileId}/complete")
    public FileResponse complete(@PathVariable UUID fileId, @AuthenticationPrincipal Jwt jwt) {
        return FileResponse.of(useCase.complete(CurrentActor.from(jwt), fileId));
    }

    @GetMapping("/{fileId}")
    public FileResponse get(@PathVariable UUID fileId, @AuthenticationPrincipal Jwt jwt) {
        return FileResponse.of(useCase.get(CurrentActor.from(jwt), fileId));
    }

    /** File đã tải lên nhưng chưa nộp (PENDING / READY) theo ngữ cảnh — dùng sau khi F5. */
    @GetMapping
    public List<FileResponse> listUnattached(@RequestParam String purpose,
                                             @RequestParam(required = false) UUID campaignId,
                                             @RequestParam(required = false) UUID taskId,
                                             @AuthenticationPrincipal Jwt jwt) {
        return useCase.listUnattached(CurrentActor.from(jwt), purpose, campaignId, taskId).stream()
                .map(FileResponse::of).toList();
    }
}
