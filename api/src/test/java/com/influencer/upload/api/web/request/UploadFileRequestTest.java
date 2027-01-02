package com.influencer.upload.api.web.request;

import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.RemoteResource;
import com.influencer.upload.core.domain.model.StoredFile;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /api/v1/uploads/{fileId}/complete, GET /api/v1/uploads/{fileId}, GET /api/v1/uploads?purpose=... */
class UploadFileRequestTest extends ApiWebMvcTestBase {

    private static final UUID CAMPAIGN = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TASK = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private final UUID owner = UUID.randomUUID();
    private final UUID fileId = UUID.randomUUID();

    private StoredFile pendingDraft() {
        StoredFile f = pending(fileId, owner, "CONTENT_DRAFT", CAMPAIGN, TASK);
        stored(f);
        return f;
    }

    /** Đầu file mp4 thật (hộp ftyp, brand isom). */
    private static final byte[] MP4_HEAD = {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm', 0, 0, 2, 0,
            'i', 's', 'o', 'm', 'm', 'p', '4', '1'};

    private void remote(long bytes, String format, String resourceType) {
        remote(bytes, format, resourceType, MP4_HEAD);
    }

    private void remote(long bytes, String format, String resourceType, byte[] head) {
        when(storage.find(anyString(), anyString()))
                .thenReturn(Optional.of(new RemoteResource(bytes, format, resourceType, 7L, 12.5)));
        when(storage.readHead(anyString(), anyString(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(head);
    }

    // ================================================================== complete

    @Nested
    class Complete {

        private String url(Object id) {
            return "/api/v1/uploads/" + id + "/complete";
        }

        @Test
        void happy_fileĐúngLoại_READY() throws Exception {
            StoredFile f = pendingDraft();
            remote(50 * MB, "mp4", "video");
            mvc.perform(post(url(fileId)).with(koc(owner)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fileId").value(fileId.toString()))
                    .andExpect(jsonPath("$.status").value("READY"))
                    .andExpect(jsonPath("$.format").value("mp4"))
                    .andExpect(jsonPath("$.bytes").value(50 * MB))
                    .andExpect(jsonPath("$.durationSec").value(12.5))
                    .andExpect(jsonPath("$.campaignId").value(CAMPAIGN.toString()))
                    .andExpect(jsonPath("$.expiresAt").doesNotExist())
                    // không lộ public_id Cloudinary ra trình duyệt
                    .andExpect(jsonPath("$.publicId").doesNotExist());
            assertThat(f.status()).isEqualTo(FileStatus.READY);
            verify(storage).find(f.publicId(), "video");
        }

        @Test
        void happy_fileĐãREADY_trảLuôn() throws Exception {
            stored(withStatus(pending(fileId, owner, "CONTENT_DRAFT", CAMPAIGN, TASK), FileStatus.READY));
            mvc.perform(post(url(fileId)).with(koc(owner)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("READY"));
            verify(storage, never()).find(anyString(), anyString());
        }

        @Test
        void happy_bodyThừa_bịBỏQua() throws Exception {
            pendingDraft();
            remote(1, "mp4", "video");
            mvc.perform(post(url(fileId)).with(koc(owner)).contentType(JSON).content("{\"status\":\"ATTACHED\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("READY"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"not-a-uuid", "123", "11111111-1111-1111-1111-11111111111Z", "null"})
        void saiFormat_fileIdKhôngPhảiUuid_400(String id) throws Exception {
            mvc.perform(post(url(id)).with(koc())).andExpectAll(malformed());
        }

        @Test
        void nghiệpVụ_fileKhôngTồnTại_404() throws Exception {
            mvc.perform(post(url(fileId)).with(koc(owner))).andExpectAll(notFound());
        }

        @Test
        void nghiệpVụ_fileCủaNgườiKhác_404() throws Exception {
            pendingDraft();
            mvc.perform(post(url(fileId)).with(koc(UUID.randomUUID()))).andExpectAll(notFound());
            verify(storage, never()).find(anyString(), anyString());
        }

        @Test
        void nghiệpVụ_phiênTảiLênHếtHạn_409() throws Exception {
            StoredFile f = new StoredFile(fileId, owner, "CONTENT_DRAFT", "CLOUDINARY", "p", "video", "private",
                    "a.mp4", null, 1, CAMPAIGN, null, NOW.minusSeconds(1), NOW.minus(Duration.ofHours(3)), "u",
                    FileStatus.PENDING);
            stored(f);
            mvc.perform(post(url(fileId)).with(koc(owner)))
                    .andExpectAll(conflict())
                    .andExpect(jsonPath("$.message").value("Phiên tải lên đã hết hạn — tải lại file"));
        }

        @ParameterizedTest
        @EnumSource(value = FileStatus.class, names = {"ATTACHED", "REJECTED", "EXPIRED", "DELETED"})
        void nghiệpVụ_trạngTháiKhôngChoXácNhận_409(FileStatus st) throws Exception {
            stored(withStatus(pending(fileId, owner, "CONTENT_DRAFT", CAMPAIGN, TASK), st));
            mvc.perform(post(url(fileId)).with(koc(owner))).andExpectAll(conflict());
        }

        @Test
        void nghiệpVụ_chưaThấyFileTrênKho_409() throws Exception {
            pendingDraft();
            when(storage.find(anyString(), anyString())).thenReturn(Optional.empty());
            mvc.perform(post(url(fileId)).with(koc(owner)))
                    .andExpectAll(conflict())
                    .andExpect(jsonPath("$.message").value("Chưa thấy file trên kho lưu trữ — tải lên chưa xong"));
        }

        @Test
        void nghiệpVụ_fileThậtSaiĐịnhDạng_400_vàXoáObject() throws Exception {
            StoredFile f = pendingDraft();
            remote(1, "mov", "video");
            mvc.perform(post(url(fileId)).with(koc(owner)))
                    .andExpectAll(error(400, "UPL_003"))
                    .andExpect(jsonPath("$.message").value("Định dạng mov không được nhận"));
            assertThat(f.status()).isEqualTo(FileStatus.REJECTED);
            verify(storage).destroy(f.publicId(), "video");
        }

        @Test
        void nghiệpVụ_fileThậtSaiLoạiTàiNguyên_400() throws Exception {
            pendingDraft();
            remote(1, "mp4", "image");
            mvc.perform(post(url(fileId)).with(koc(owner)))
                    .andExpectAll(error(400, "UPL_003"))
                    .andExpect(jsonPath("$.message").value("Sai loại file (image)"));
        }

        @Test
        void nghiệpVụ_fileGiảĐổiĐuôi_415_UPL_006_vàXoáObject() throws Exception {
            StoredFile f = pendingDraft();
            // file exe đổi tên clip.mp4: Cloudinary vẫn báo mp4 nhưng đầu file là "MZ"
            remote(MB, "mp4", "video", new byte[]{'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0});
            mvc.perform(post(url(fileId)).with(koc(owner)))
                    .andExpectAll(error(415, "UPL_006"))
                    .andExpect(jsonPath("$.message").value("Nội dung file không phải mp4"));
            assertThat(f.status()).isEqualTo(FileStatus.REJECTED);
            verify(storage).destroy(f.publicId(), "video");
            verify(storage).readHead(eq(f.publicId()), eq("video"), eq("mp4"), eq(512));
        }

        @Test
        void nghiệpVụ_fileRỗng_422_UPL_007_vàXoáObject() throws Exception {
            StoredFile f = pendingDraft();
            remote(0, "mp4", "video", new byte[0]);
            mvc.perform(post(url(fileId)).with(koc(owner)))
                    .andExpectAll(error(422, "UPL_007"))
                    .andExpect(jsonPath("$.message").value("File rỗng"));
            assertThat(f.status()).isEqualTo(FileStatus.REJECTED);
            verify(storage).destroy(f.publicId(), "video");
        }

        @Test
        void biên_fileThậtĐúngMax_200_vàVượt1Byte_400() throws Exception {
            pendingDraft();
            remote(DRAFT_MAX, "mp4", "video");
            mvc.perform(post(url(fileId)).with(koc(owner))).andExpect(status().isOk());

            UUID other = UUID.randomUUID();
            stored(pending(other, owner, "CONTENT_DRAFT", CAMPAIGN, TASK));
            remote(DRAFT_MAX + 1, "mp4", "video");
            mvc.perform(post(url(other)).with(koc(owner)))
                    .andExpectAll(error(400, "UPL_003"))
                    .andExpect(jsonPath("$.message").value("File vượt 100 MB"));
        }

        @Test
        void nghiệpVụ_khoChưaCấuHình_503() throws Exception {
            pendingDraft();
            when(storage.configured()).thenReturn(false);
            mvc.perform(post(url(fileId)).with(koc(owner))).andExpectAll(error(503, "UPL_005"));
        }

        @Test
        void quyền_khôngToken_401_adminBị403() throws Exception {
            mvc.perform(post(url(fileId))).andExpect(status().isUnauthorized());
            mvc.perform(post(url(fileId)).with(admin())).andExpectAll(forbidden());
            verify(files, never()).findById(any());
        }
    }

    // ================================================================== get

    @Nested
    class GetOwn {

        @Test
        void happy_fileCủaMình_200() throws Exception {
            pendingDraft();
            mvc.perform(get("/api/v1/uploads/" + fileId).with(koc(owner)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.purpose").value("CONTENT_DRAFT"))
                    .andExpect(jsonPath("$.expiresAt").value("2027-01-01T01:00:00Z"));
        }

        @Test
        void nghiệpVụ_fileNgườiKhácHoặcKhôngCó_404() throws Exception {
            pendingDraft();
            mvc.perform(get("/api/v1/uploads/" + fileId).with(business())).andExpectAll(notFound());
            mvc.perform(get("/api/v1/uploads/" + UUID.randomUUID()).with(koc(owner))).andExpectAll(notFound());
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "1", "g0000000-0000-0000-0000-000000000000", "11111111111111111111111111111111x"})
        void saiFormat_fileId_400(String id) throws Exception {
            mvc.perform(get("/api/v1/uploads/" + id).with(koc())).andExpectAll(malformed());
        }

        @Test
        void quyền_khôngToken_401() throws Exception {
            mvc.perform(get("/api/v1/uploads/" + fileId)).andExpect(status().isUnauthorized());
        }
    }

    // ================================================================== list

    @Nested
    class ListUnattached {

        private static final String URL = "/api/v1/uploads";

        @Test
        void happy_lọcFilePendingHếtHạn() throws Exception {
            StoredFile live = pending(UUID.randomUUID(), owner, "CONTENT_DRAFT", CAMPAIGN, TASK);
            StoredFile expired = new StoredFile(UUID.randomUUID(), owner, "CONTENT_DRAFT", "CLOUDINARY", "p",
                    "video", "private", "old.mp4", null, 1, CAMPAIGN, TASK, NOW.minusSeconds(1),
                    NOW.minus(Duration.ofHours(3)), "u", FileStatus.PENDING);
            StoredFile ready = withStatus(new StoredFile(UUID.randomUUID(), owner, "CONTENT_DRAFT", "CLOUDINARY",
                    "p", "video", "private", "r.mp4", null, 1, CAMPAIGN, TASK, NOW.minusSeconds(1),
                    NOW.minus(Duration.ofHours(3)), "u", FileStatus.READY), FileStatus.READY);
            when(files.findUnattached(owner, "CONTENT_DRAFT", CAMPAIGN, TASK)).thenReturn(List.of(live, expired, ready));

            mvc.perform(get(URL).param("purpose", "CONTENT_DRAFT").param("campaignId", CAMPAIGN.toString())
                            .param("taskId", TASK.toString()).with(koc(owner)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].fileId").value(live.id().toString()))
                    .andExpect(jsonPath("$[1].status").value("READY"));
        }

        @Test
        void happy_khôngCampaignTask_truyềnNull() throws Exception {
            mvc.perform(get(URL).param("purpose", "BUSINESS_CERTIFICATE").with(business(owner)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(0));
            verify(files).findUnattached(eq(owner), eq("BUSINESS_CERTIFICATE"), isNull(), isNull());
        }

        @Test
        void thiếu_purpose_400() throws Exception {
            mvc.perform(get(URL).with(koc())).andExpectAll(malformed());
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "AVATAR", "content_draft"})
        void saiFormat_purposeRỗngHoặcKhôngTồnTại_400(String purpose) throws Exception {
            mvc.perform(get(URL).param("purpose", purpose).with(koc())).andExpect(status().isBadRequest());
            verify(files, never()).findUnattached(any(), any(), any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"campaignId", "taskId"})
        void saiFormat_uuidQuery_400(String param) throws Exception {
            mvc.perform(get(URL).param("purpose", "CONTENT_DRAFT").param(param, "xyz").with(koc()))
                    .andExpectAll(malformed());
        }

        @Test
        void quyền_khôngToken_401_moderator403() throws Exception {
            mvc.perform(get(URL).param("purpose", "CONTENT_DRAFT")).andExpect(status().isUnauthorized());
            mvc.perform(get(URL).param("purpose", "CONTENT_DRAFT").with(moderator())).andExpectAll(forbidden());
        }
    }
}
