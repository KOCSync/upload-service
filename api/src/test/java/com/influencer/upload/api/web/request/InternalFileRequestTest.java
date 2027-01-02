package com.influencer.upload.api.web.request;

import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.StoredFile;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * /api/v1/internal/files/** — X-Internal-Secret (kiểm trong controller, sai → 403 AUTH_001), attach / get / url / delete.
 * Không có JWT: SecurityConfig permitAll đường /internal.
 */
class InternalFileRequestTest extends ApiWebMvcTestBase {

    private static final String BASE = "/api/v1/internal/files/";
    private static final UUID CAMPAIGN = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TASK = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID ENTITY = UUID.fromString("33333333-3333-3333-3333-333333333333");

    private final UUID owner = UUID.randomUUID();
    private final UUID fileId = UUID.randomUUID();

    private static MockHttpServletRequestBuilder secret(MockHttpServletRequestBuilder b) {
        return b.header("X-Internal-Secret", INTERNAL_SECRET);
    }

    private StoredFile readyDraft() {
        StoredFile f = withStatus(pending(fileId, owner, "CONTENT_DRAFT", CAMPAIGN, TASK), FileStatus.READY);
        stored(f);
        return f;
    }

    private static String attachBody(Object ownerId, String purpose, String entityType, Object entityId,
                              Object campaignId, Object taskId) {
        return """
                {"ownerUserId":%s,"purpose":%s,"entityType":%s,"entityId":%s,"campaignId":%s,"taskId":%s}"""
                .formatted(q(ownerId), q(purpose), q(entityType), q(entityId), q(campaignId), q(taskId));
    }

    private static String q(Object v) {
        return v == null ? "null" : "\"" + v + "\"";
    }

    private String validAttach() {
        return attachBody(owner, "CONTENT_DRAFT", "CONTENT_DRAFT", ENTITY, CAMPAIGN, TASK);
    }

    // ================================================================== secret

    @Nested
    class Secret {

        static Stream<MockHttpServletRequestBuilder> mọiEndpoint() {
            UUID id = UUID.randomUUID();
            return Stream.of(
                    post(BASE + id + "/attach").contentType(JSON).content("""
                            {"ownerUserId":"%s","purpose":"CONTENT_DRAFT","entityType":"X","entityId":"%s"}"""
                            .formatted(UUID.randomUUID(), UUID.randomUUID())),
                    get(BASE + id),
                    get(BASE + id + "/url"),
                    delete(BASE + id));
        }

        @ParameterizedTest
        @MethodSource("mọiEndpoint")
        void quyền_thiếuSecret_403(MockHttpServletRequestBuilder req) throws Exception {
            mvc.perform(req).andExpectAll(forbidden());
            verify(files, never()).findById(any());
            verify(files, never()).findByIdForUpdate(any());
        }

        @ParameterizedTest
        @MethodSource("mọiEndpoint")
        void quyền_saiSecret_403(MockHttpServletRequestBuilder req) throws Exception {
            mvc.perform(req.header("X-Internal-Secret", "wrong-secret-wrong-secret-wrong-secret"))
                    .andExpectAll(forbidden())
                    .andExpect(jsonPath("$.message").value("Invalid internal secret"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", INTERNAL_SECRET + " ", " " + INTERNAL_SECRET, "FIXTURE-INTERNAL-SECRET-0123456789ABCDEF",
                "fixture-internal-secret-0123456789abcde"})
        void quyền_secretGầnĐúng_403(String header) throws Exception {
            mvc.perform(get(BASE + fileId).header("X-Internal-Secret", header)).andExpectAll(forbidden());
        }

        @Test
        void quyền_jwtKhôngThayĐượcSecret_403() throws Exception {
            mvc.perform(get(BASE + fileId).with(admin())).andExpectAll(forbidden());
        }

        @Test
        void quyền_thiếuSecretVàBodySai_403() throws Exception {
            mvc.perform(post(BASE + fileId + "/attach").contentType(JSON).content("{}")).andExpectAll(forbidden());
        }

        @Test
        void quyền_thiếuSecretVàBodyKhôngPhảiJson_403() throws Exception {
            mvc.perform(post(BASE + fileId + "/attach").contentType(JSON).content("{not json")).andExpectAll(forbidden());
        }

        @Test
        void quyền_thiếuSecretVàIdSaiFormat_403() throws Exception {
            mvc.perform(get(BASE + "not-a-uuid")).andExpectAll(forbidden());
        }

    }

    // ================================================================== attach

    @Nested
    class Attach {

        private String url(Object id) {
            return BASE + id + "/attach";
        }

        @Test
        void happy_gắnFileREADY_200() throws Exception {
            StoredFile f = readyDraft();
            mvc.perform(secret(post(url(fileId))).header("X-Caller", "content-service")
                            .contentType(JSON).content(validAttach()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fileId").value(fileId.toString()))
                    .andExpect(jsonPath("$.ownerUserId").value(owner.toString()))
                    .andExpect(jsonPath("$.status").value("ATTACHED"))
                    .andExpect(jsonPath("$.entityType").value("CONTENT_DRAFT"))
                    .andExpect(jsonPath("$.entityId").value(ENTITY.toString()))
                    .andExpect(jsonPath("$.attachedAt").value("2027-01-01T00:00:00Z"));
            assertThat(f.updatedBy()).isEqualTo("service:content-service");
        }

        @ParameterizedTest
        @ValueSource(strings = {"Content-Service", "content service", "a;drop table", ""})
        void happy_xCallerLạ_ghiUnknown(String caller) throws Exception {
            StoredFile f = readyDraft();
            mvc.perform(secret(post(url(fileId))).header("X-Caller", caller).contentType(JSON).content(validAttach()))
                    .andExpect(status().isOk());
            assertThat(f.updatedBy()).isEqualTo("service:unknown");
        }

        @Test
        void happy_fileKhôngNgữCảnhCampaign_chấpNhậnCampaignBấtKỳ() throws Exception {
            StoredFile f = withStatus(pending(fileId, owner, "BUSINESS_CERTIFICATE", null, null), FileStatus.READY);
            stored(f);
            mvc.perform(secret(post(url(fileId))).contentType(JSON)
                            .content(attachBody(owner, "BUSINESS_CERTIFICATE", "BUSINESS_CERTIFICATE", ENTITY, null, null)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("ATTACHED"));
        }

        @Test
        void thiếu_khôngBody_400() throws Exception {
            mvc.perform(secret(post(url(fileId))).contentType(JSON)).andExpectAll(malformed());
        }

        @Test
        void thiếu_bodyRỗng_400_liệtKêField() throws Exception {
            mvc.perform(secret(post(url(fileId))).contentType(JSON).content("{}"))
                    .andExpectAll(validation())
                    .andExpect(jsonPath("$.errors.ownerUserId").exists())
                    .andExpect(jsonPath("$.errors.purpose").exists())
                    .andExpect(jsonPath("$.errors.entityType").exists())
                    .andExpect(jsonPath("$.errors.entityId").exists())
                    .andExpect(jsonPath("$.errors.campaignId").doesNotExist());
            verify(files, never()).findByIdForUpdate(any());
        }

        static Stream<Arguments> thiếuTừngField() {
            UUID owner = UUID.randomUUID();
            return Stream.of(
                    Arguments.of("ownerUserId", attachBody(null, "CONTENT_DRAFT", "X", ENTITY, CAMPAIGN, TASK)),
                    Arguments.of("purpose", attachBody(owner, null, "X", ENTITY, CAMPAIGN, TASK)),
                    Arguments.of("purpose", attachBody(owner, "", "X", ENTITY, CAMPAIGN, TASK)),
                    Arguments.of("purpose", attachBody(owner, "   ", "X", ENTITY, CAMPAIGN, TASK)),
                    Arguments.of("entityType", attachBody(owner, "CONTENT_DRAFT", null, ENTITY, CAMPAIGN, TASK)),
                    Arguments.of("entityType", attachBody(owner, "CONTENT_DRAFT", "", ENTITY, CAMPAIGN, TASK)),
                    Arguments.of("entityType", attachBody(owner, "CONTENT_DRAFT", " \\t ", ENTITY, CAMPAIGN, TASK)),
                    Arguments.of("entityId", attachBody(owner, "CONTENT_DRAFT", "X", null, CAMPAIGN, TASK)),
                    Arguments.of("purpose", attachBody(owner, "P".repeat(41), "X", ENTITY, CAMPAIGN, TASK)),
                    Arguments.of("entityType", attachBody(owner, "CONTENT_DRAFT", "E".repeat(41), ENTITY, CAMPAIGN, TASK)));
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @MethodSource("thiếuTừngField")
        void thiếuHoặcQuáDài_từngField_400(String field, String body) throws Exception {
            mvc.perform(secret(post(url(fileId))).contentType(JSON).content(body))
                    .andExpectAll(validation())
                    .andExpect(jsonPath("$.errors." + field).exists());
        }

        @Test
        void biên_purposeVàEntityType40KýTự_quaValidation() throws Exception {
            readyDraft();
            // qua @Size(max = 40) → tới luật nghiệp vụ (purpose khác file → 403)
            mvc.perform(secret(post(url(fileId))).contentType(JSON)
                            .content(attachBody(owner, "P".repeat(40), "E".repeat(40), ENTITY, CAMPAIGN, TASK)))
                    .andExpectAll(forbidden());
        }

        @ParameterizedTest
        @ValueSource(strings = {"{", "not json", "[]", "{\"ownerUserId\":}"})
        void saiFormat_jsonHỏng_400(String body) throws Exception {
            mvc.perform(secret(post(url(fileId))).contentType(JSON).content(body)).andExpectAll(malformed());
        }

        @ParameterizedTest
        @ValueSource(strings = {"purpose", "entityType"})
        void saiFormat_sốHoặcBooleanVàoFieldChuỗi_400(String field) throws Exception {
            for (String value : new String[]{"123", "1.5", "true"}) {
                String body = validAttach().replaceFirst("\"" + field + "\":\"[^\"]+\"", "\"" + field + "\":" + value);
                mvc.perform(secret(post(url(fileId))).contentType(JSON).content(body)).andExpectAll(malformed());
            }
            verify(files, never()).save(any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"ownerUserId", "entityId", "campaignId", "taskId"})
        void saiFormat_uuidTrongBody_400(String field) throws Exception {
            String body = validAttach().replaceFirst("\"" + field + "\":\"[^\"]+\"", "\"" + field + "\":\"not-a-uuid\"");
            mvc.perform(secret(post(url(fileId))).contentType(JSON).content(body)).andExpectAll(malformed());
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "123", "11111111-1111-1111-1111"})
        void saiFormat_fileIdPath_400(String id) throws Exception {
            mvc.perform(secret(post(url(id))).contentType(JSON).content(validAttach())).andExpectAll(malformed());
        }

        @Test
        void nghiệpVụ_fileKhôngTồnTại_404() throws Exception {
            mvc.perform(secret(post(url(fileId))).contentType(JSON).content(validAttach())).andExpectAll(notFound());
        }

        @Test
        void nghiệpVụ_fileKhôngThuộcOwner_403() throws Exception {
            readyDraft();
            mvc.perform(secret(post(url(fileId))).contentType(JSON)
                            .content(attachBody(UUID.randomUUID(), "CONTENT_DRAFT", "X", ENTITY, CAMPAIGN, TASK)))
                    .andExpectAll(forbidden())
                    .andExpect(jsonPath("$.message").value("File không thuộc người dùng này"));
        }

        @Test
        void nghiệpVụ_purposeKhác_403() throws Exception {
            readyDraft();
            mvc.perform(secret(post(url(fileId))).contentType(JSON)
                            .content(attachBody(owner, "TASK_SUBMISSION", "X", ENTITY, CAMPAIGN, TASK)))
                    .andExpectAll(forbidden())
                    .andExpect(jsonPath("$.message").value("File được tải lên cho mục đích khác"));
        }

        @Test
        void nghiệpVụ_campaignKhácHoặcThiếu_403() throws Exception {
            readyDraft();
            mvc.perform(secret(post(url(fileId))).contentType(JSON)
                            .content(attachBody(owner, "CONTENT_DRAFT", "X", ENTITY, UUID.randomUUID(), TASK)))
                    .andExpectAll(forbidden())
                    .andExpect(jsonPath("$.message").value("File được tải lên cho campaign khác"));
            mvc.perform(secret(post(url(fileId))).contentType(JSON)
                            .content(attachBody(owner, "CONTENT_DRAFT", "X", ENTITY, null, TASK)))
                    .andExpectAll(forbidden());
        }

        @Test
        void nghiệpVụ_taskKhácHoặcThiếu_403() throws Exception {
            readyDraft();
            mvc.perform(secret(post(url(fileId))).contentType(JSON)
                            .content(attachBody(owner, "CONTENT_DRAFT", "X", ENTITY, CAMPAIGN, null)))
                    .andExpectAll(forbidden())
                    .andExpect(jsonPath("$.message").value("File được tải lên cho nhiệm vụ khác"));
        }

        @ParameterizedTest
        @EnumSource(value = FileStatus.class, names = {"PENDING", "REJECTED", "EXPIRED", "DELETED"})
        void nghiệpVụ_fileChưaREADY_409(FileStatus st) throws Exception {
            StoredFile f = st == FileStatus.PENDING
                    ? pending(fileId, owner, "CONTENT_DRAFT", CAMPAIGN, TASK)
                    : withStatus(pending(fileId, owner, "CONTENT_DRAFT", CAMPAIGN, TASK), st);
            stored(f);
            mvc.perform(secret(post(url(fileId))).contentType(JSON).content(validAttach())).andExpectAll(conflict());
        }

        @Test
        void nghiệpVụ_fileĐãGắnBảnGhiKhác_409() throws Exception {
            StoredFile f = readyDraft();
            f.attach("CONTENT_DRAFT", UUID.randomUUID(), NOW, "service:x");
            mvc.perform(secret(post(url(fileId))).contentType(JSON).content(validAttach())).andExpectAll(conflict());
        }
    }

    // ================================================================== get

    @Nested
    class GetInternal {

        @Test
        void happy_200_cóOwnerVàContentType() throws Exception {
            readyDraft();
            mvc.perform(secret(get(BASE + fileId)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.ownerUserId").value(owner.toString()))
                    .andExpect(jsonPath("$.contentType").value("video/mp4"))
                    .andExpect(jsonPath("$.status").value("READY"));
        }

        @Test
        void nghiệpVụ_khôngTồnTại_404() throws Exception {
            mvc.perform(secret(get(BASE + fileId))).andExpectAll(notFound());
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "0", "zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz"})
        void saiFormat_fileId_400(String id) throws Exception {
            mvc.perform(secret(get(BASE + id))).andExpectAll(malformed());
        }
    }

    // ================================================================== url

    @Nested
    class SignedUrl {

        private String url() {
            return BASE + fileId + "/url";
        }

        private void expectTtl(String ttl, long expectedSeconds) throws Exception {
            var req = secret(get(url()));
            if (ttl != null) {
                req.param("ttl", ttl);
            }
            Instant expires = NOW.plus(Duration.ofSeconds(expectedSeconds));
            mvc.perform(req)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.url").value("https://download.invalid/fixture"))
                    .andExpect(jsonPath("$.expiresAt").value(expires.toString()));
        }

        @Test
        void happy_mặcĐịnh300Giây() throws Exception {
            StoredFile f = readyDraft();
            expectTtl(null, 300);
            verify(storage).downloadUrl(eq(f.publicId()), eq("video"), eq("mp4"), eq(NOW.plusSeconds(300)), eq(false));
        }

        @Test
        void happy_fileATTACHED_vàAttachmentTrue() throws Exception {
            StoredFile f = readyDraft();
            f.attach("CONTENT_DRAFT", ENTITY, NOW, "service:x");
            mvc.perform(secret(get(url())).param("attachment", "true")).andExpect(status().isOk());
            verify(storage).downloadUrl(anyString(), anyString(), any(), any(), eq(true));
        }

        /** ttl ngoài khoảng được kẹp về [60 giây, UPLOAD_MAX_URL_TTL = 1 giờ], không báo lỗi. */
        @ParameterizedTest(name = "ttl={0} → {1}s")
        @org.junit.jupiter.params.provider.CsvSource({"60,60", "59,60", "0,60", "-1,60", "-9223372036854775808,60",
                "3600,3600", "3601,3600", "9223372036854775807,3600", "1000,1000"})
        void biên_ttlĐượcKẹp(String ttl, long expected) throws Exception {
            readyDraft();
            expectTtl(ttl, expected);
        }

        @Test
        void thiếu_ttlRỗng_dùngMặcĐịnh() throws Exception {
            readyDraft();
            expectTtl("", 300);
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "1.5", "9223372036854775808", "5m", "PT5M"})
        void saiFormat_ttl_400(String ttl) throws Exception {
            readyDraft();
            mvc.perform(secret(get(url())).param("ttl", ttl)).andExpectAll(malformed());
            verify(storage, never()).downloadUrl(anyString(), anyString(), any(), any(), anyBoolean());
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "2", "truee", "null"})
        void saiFormat_attachment_400(String value) throws Exception {
            readyDraft();
            mvc.perform(secret(get(url())).param("attachment", value)).andExpectAll(malformed());
        }

        @ParameterizedTest
        @EnumSource(value = FileStatus.class, names = {"PENDING", "REJECTED", "EXPIRED", "DELETED"})
        void nghiệpVụ_fileKhôngREADYHoặcATTACHED_409(FileStatus st) throws Exception {
            StoredFile f = st == FileStatus.PENDING
                    ? pending(fileId, owner, "CONTENT_DRAFT", CAMPAIGN, TASK)
                    : withStatus(pending(fileId, owner, "CONTENT_DRAFT", CAMPAIGN, TASK), st);
            stored(f);
            mvc.perform(secret(get(url()))).andExpectAll(conflict());
        }

        @Test
        void nghiệpVụ_khôngTồnTại_404_khoChưaCấuHình_503() throws Exception {
            mvc.perform(secret(get(url()))).andExpectAll(notFound());
            readyDraft();
            when(storage.configured()).thenReturn(false);
            mvc.perform(secret(get(url()))).andExpectAll(error(503, "UPL_005"));
        }
    }

    // ================================================================== delete

    @Nested
    class Delete {

        @Test
        void happy_204_vàXoáObject() throws Exception {
            StoredFile f = readyDraft();
            mvc.perform(secret(delete(BASE + fileId)).header("X-Caller", "business-service"))
                    .andExpect(status().isNoContent());
            assertThat(f.status()).isEqualTo(FileStatus.DELETED);
            assertThat(f.remoteDeletedAt()).isEqualTo(NOW);
            verify(storage).destroy(f.publicId(), "video");
        }

        @Test
        void happy_khoLỗiKhiXoá_vẫn204_chờJobDọn() throws Exception {
            StoredFile f = readyDraft();
            org.mockito.Mockito.doThrow(new RuntimeException("cloud down")).when(storage).destroy(anyString(), anyString());
            mvc.perform(secret(delete(BASE + fileId))).andExpect(status().isNoContent());
            assertThat(f.status()).isEqualTo(FileStatus.DELETED);
            assertThat(f.remoteDeletedAt()).isNull();
        }

        @Test
        void happy_fileĐãXoáVàĐãDọnObject_204_khôngGọiKho() throws Exception {
            StoredFile f = withStatus(pending(fileId, owner, "CONTENT_DRAFT", CAMPAIGN, TASK), FileStatus.DELETED);
            f.markRemoteDeleted(NOW, "job");
            stored(f);
            mvc.perform(secret(delete(BASE + fileId))).andExpect(status().isNoContent());
            verify(storage, never()).destroy(anyString(), anyString());
        }

        @Test
        void nghiệpVụ_khôngTồnTại_404() throws Exception {
            mvc.perform(secret(delete(BASE + fileId))).andExpectAll(notFound());
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "1", "11111111-1111-1111-1111-1111111111111"})
        void saiFormat_fileId_400(String id) throws Exception {
            mvc.perform(secret(delete(BASE + id))).andExpectAll(malformed());
            verify(storage, never()).destroy(anyString(), anyString());
        }
    }
}
