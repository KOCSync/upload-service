package com.influencer.upload.api.web.request;

import com.influencer.upload.api.security.SecurityConfig;
import com.influencer.upload.api.web.InternalFileController;
import com.influencer.upload.api.web.StrictJsonMvcConfig;
import com.influencer.upload.api.web.UploadController;
import com.influencer.upload.api.web.error.GlobalExceptionHandler;
import com.influencer.upload.core.application.port.out.FileRepositoryPort;
import com.influencer.upload.core.application.port.out.MediaStoragePort;
import com.influencer.upload.core.application.port.out.TransactionRunner;
import com.influencer.upload.core.application.service.UploadLimits;
import com.influencer.upload.core.application.service.UploadService;
import com.influencer.upload.core.application.service.UsageGuard;
import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.PurposeRule;
import com.influencer.upload.core.domain.model.StoredFile;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;

import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Nền chung cho test dữ liệu request đầu vào: 1 context @WebMvcTest cho cả 2 controller
 * (SecurityConfig thật + GlobalExceptionHandler thật + @PreAuthorize thật).
 *
 * <p>UploadService dùng bản THẬT với quy tắc purpose giống application.yml, để kiểm luôn luật loại file /
 * dung lượng / purpose / quota khi đi qua HTTP. FileRepositoryPort và MediaStoragePort là mock:
 * không gọi Cloudinary, không đụng DB.</p>
 */
@WebMvcTest
@Import(ApiWebMvcTestBase.Wiring.class)
@TestPropertySource(properties = {
        "app.security.jwk-set-uri=http://127.0.0.1:1/never-called/jwks.json",
        "app.security.allowed-origins=http://localhost:5173",
        "app.internal.secret=" + ApiWebMvcTestBase.INTERNAL_SECRET
})
public abstract class ApiWebMvcTestBase {

    /** >= 32 ký tự (InternalFileController bắt buộc). Giá trị giả chỉ dùng trong test. */
    static final String INTERNAL_SECRET = "fixture-internal-secret-0123456789abcdef";
    static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
    static final String FOLDER = "ko-sync/test";

    static final long MB = 1024L * 1024L;
    static final long DRAFT_MAX = 100 * MB;
    static final long SUBMISSION_MAX = 10 * MB;
    static final long CERT_MAX = 5 * MB;

    /** Giống app.upload.purposes trong application.yml. */
    static final Map<String, PurposeRule> RULES = Map.of(
            "CONTENT_DRAFT", new PurposeRule("CONTENT_DRAFT", "koc", Set.of("mp4"), DRAFT_MAX, "video",
                    "drafts", true, 2048 * MB),
            "TASK_SUBMISSION", new PurposeRule("TASK_SUBMISSION", "koc", Set.of("jpg", "png", "jpeg"),
                    SUBMISSION_MAX, "image", "task-submissions", true, 200 * MB),
            "BUSINESS_CERTIFICATE", new PurposeRule("BUSINESS_CERTIFICATE", "business", Set.of("jpg", "png", "pdf"),
                    CERT_MAX, "image", "certificates", false, 50 * MB));

    static final UploadLimits LIMITS = new UploadLimits(FOLDER, Duration.ofHours(2), Duration.ofHours(24),
            10, 50, 10, 5, 80, 95, Duration.ofHours(1), 50);

    @TestConfiguration
    @Import({SecurityConfig.class, GlobalExceptionHandler.class, StrictJsonMvcConfig.class, UploadController.class,
            InternalFileController.class})
    static class Wiring {
        @Bean
        UsageGuard usageGuard() {
            return new UsageGuard(LIMITS.usageBlockPercent());
        }

        @Bean
        UploadService uploadService(FileRepositoryPort files, MediaStoragePort storage, UsageGuard guard) {
            TransactionRunner tx = new TransactionRunner() {
                @Override
                public <T> T inTransaction(java.util.function.Supplier<T> work) {
                    return work.get();
                }
            };
            return new UploadService(RULES, LIMITS, files, storage, tx, Clock.fixed(NOW, ZoneOffset.UTC), guard);
        }
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected UsageGuard usageGuard;

    @MockitoBean protected FileRepositoryPort files;
    @MockitoBean protected MediaStoragePort storage;

    @BeforeEach
    void defaultPorts() {
        usageGuard.update(OptionalDouble.of(0));
        when(files.save(any())).thenAnswer(returnsFirstArg());
        when(files.findById(any())).thenReturn(Optional.empty());
        when(files.findByIdForUpdate(any())).thenReturn(Optional.empty());
        when(storage.configured()).thenReturn(true);
        when(storage.signUpload(anyString(), anyString(), any(), any())).thenReturn(
                new MediaStoragePort.UploadForm("https://upload.invalid/v1_1/fixture/video/upload",
                        Map.of("signature", "fixture-signature", "timestamp", "1798761600")));
        when(storage.downloadUrl(anyString(), anyString(), any(), any(), anyBoolean()))
                .thenReturn("https://download.invalid/fixture");
    }

    // --- dữ liệu file ---

    /** File đang PENDING của {@code owner}, chưa hết hạn. */
    protected static StoredFile pending(UUID id, UUID owner, String purpose, UUID campaignId, UUID taskId) {
        PurposeRule rule = RULES.get(purpose);
        return new StoredFile(id, owner, purpose, "CLOUDINARY", FOLDER + "/" + rule.folder() + "/" + id,
                rule.resourceType(), "private", "clip.mp4", "video/mp4", 1000, campaignId, taskId,
                NOW.plus(Duration.ofHours(1)), NOW.minus(Duration.ofMinutes(5)), "user:" + owner, FileStatus.PENDING);
    }

    protected static StoredFile withStatus(StoredFile f, FileStatus status) {
        StoredFile copy = new StoredFile(f.id(), f.ownerUserId(), f.purpose(), f.provider(), f.publicId(),
                f.resourceType(), f.deliveryType(), f.originalFilename(), f.contentType(), f.declaredBytes(),
                f.contextCampaignId(), f.contextTaskId(), f.expiresAt(), f.createdAt(), f.createdBy(), status);
        return copy.restore(1L, "mp4", 1000L, 12.5, null, null, null, NOW.minus(Duration.ofMinutes(1)), null, null,
                null, NOW, f.createdBy());
    }

    protected void stored(StoredFile f) {
        when(files.findById(f.id())).thenReturn(Optional.of(f));
        when(files.findByIdForUpdate(f.id())).thenReturn(Optional.of(f));
    }

    // --- JWT giả (không decode, không gọi JWKS) ---

    protected static RequestPostProcessor as(String role, UUID userId) {
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject(userId.toString()).claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role.toUpperCase(Locale.ROOT)));
    }

    protected static RequestPostProcessor koc(UUID userId) { return as("koc", userId); }
    protected static RequestPostProcessor koc() { return koc(UUID.randomUUID()); }
    protected static RequestPostProcessor business(UUID userId) { return as("business", userId); }
    protected static RequestPostProcessor business() { return business(UUID.randomUUID()); }
    protected static RequestPostProcessor admin() { return as("admin", UUID.randomUUID()); }
    protected static RequestPostProcessor moderator() { return as("moderator", UUID.randomUUID()); }

    protected static final MediaType JSON = MediaType.APPLICATION_JSON;

    /** Body lỗi thống nhất {timestamp, code, status, error, message[, errors]}. */
    protected static ResultMatcher[] error(int httpStatus, String code) {
        return new ResultMatcher[]{status().is(httpStatus), jsonPath("$.code").value(code),
                jsonPath("$.status").value(httpStatus)};
    }

    protected static ResultMatcher[] validation() { return error(400, "REQ_001"); }
    protected static ResultMatcher[] malformed() { return error(400, "REQ_002"); }
    protected static ResultMatcher[] rejected() { return error(400, "REQ_003"); }
    protected static ResultMatcher[] forbidden() { return error(403, "AUTH_001"); }
    protected static ResultMatcher[] notFound() { return error(404, "UPL_001"); }
    protected static ResultMatcher[] conflict() { return error(409, "UPL_002"); }
}
