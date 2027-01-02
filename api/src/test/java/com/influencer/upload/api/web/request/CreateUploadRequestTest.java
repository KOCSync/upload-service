package com.influencer.upload.api.web.request;

import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.StoredFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;

import java.time.Duration;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /api/v1/uploads — xin chữ ký upload (loại file, dung lượng, purpose, ngữ cảnh campaign, quyền, quota). */
class CreateUploadRequestTest extends ApiWebMvcTestBase {

    private static final String URL = "/api/v1/uploads";
    private static final UUID CAMPAIGN = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TASK = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private static String draft(String filename, Object size) {
        return """
                {"purpose":"CONTENT_DRAFT","filename":"%s","size":%s,"contentType":"video/mp4",
                 "campaignId":"%s","taskId":"%s"}""".formatted(filename, size, CAMPAIGN, TASK);
    }

    private static String cert(String filename, Object size) {
        return """
                {"purpose":"BUSINESS_CERTIFICATE","filename":"%s","size":%s}""".formatted(filename, size);
    }

    private StoredFile savedFile() {
        ArgumentCaptor<StoredFile> saved = ArgumentCaptor.forClass(StoredFile.class);
        verify(files).save(saved.capture());
        return saved.getValue();
    }

    // ------------------------------------------------------------------ happy

    @Test
    void happy_kocXinChữKýVideoNháp_201() throws Exception {
        UUID user = UUID.randomUUID();
        mvc.perform(post(URL).with(koc(user)).contentType(JSON).content(draft("clip.mp4", 50 * MB)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileId").isNotEmpty())
                .andExpect(jsonPath("$.uploadUrl").value("https://upload.invalid/v1_1/fixture/video/upload"))
                .andExpect(jsonPath("$.params.signature").value("fixture-signature"))
                .andExpect(jsonPath("$.resourceType").value("video"))
                .andExpect(jsonPath("$.maxBytes").value(DRAFT_MAX))
                .andExpect(jsonPath("$.expiresAt").value("2027-01-01T02:00:00Z"));

        StoredFile f = savedFile();
        assertThat(f.ownerUserId()).isEqualTo(user);
        assertThat(f.status()).isEqualTo(FileStatus.PENDING);
        assertThat(f.publicId()).isEqualTo(FOLDER + "/drafts/" + f.id());
        assertThat(f.contextCampaignId()).isEqualTo(CAMPAIGN);
        assertThat(f.contextTaskId()).isEqualTo(TASK);
        assertThat(f.contentType()).isEqualTo("video/mp4");
        verify(storage).signUpload(eq(f.publicId()), eq("video"), eq(Set.of("mp4")), eq(NOW));
    }

    @ParameterizedTest
    @ValueSource(strings = {"gpkd.pdf", "gpkd.jpg", "gpkd.jpeg", "gpkd.png", "GPKD.PDF", "giấy phép.Pdf"})
    void happy_businessChứngNhận_khôngCầnCampaign(String filename) throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert(filename, 1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.resourceType").value("image"));
        assertThat(savedFile().contextCampaignId()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a.jpg", "a.png", "a.jpeg", "A.JPG"})
    void happy_kocẢnhNộpTask(String filename) throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON).content("""
                        {"purpose":"TASK_SUBMISSION","filename":"%s","size":1024,"campaignId":"%s"}"""
                        .formatted(filename, CAMPAIGN)))
                .andExpect(status().isCreated());
    }

    @Test
    void happy_fieldLạTrongBody_bịBỏQua() throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content("""
                        {"purpose":"BUSINESS_CERTIFICATE","filename":"a.pdf","size":1,"ownerUserId":"%s","status":"READY"}"""
                        .formatted(UUID.randomUUID())))
                .andExpect(status().isCreated());
        assertThat(savedFile().status()).isEqualTo(FileStatus.PENDING);
    }

    @Test
    void happy_tênFileCóĐườngDẫn_chỉGiữTênCuối() throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("..\\\\..\\\\etc/passwd.pdf", 1)))
                .andExpect(status().isCreated());
        assertThat(savedFile().originalFilename()).isEqualTo("passwd.pdf");
    }

    @ParameterizedTest
    @ValueSource(strings = {"text/html; charset=utf-8", "<script>", "video", "a/b/c"})
    void happy_contentTypeLạ_vẫnNhậnNhưngKhôngLưu(String contentType) throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content("""
                        {"purpose":"BUSINESS_CERTIFICATE","filename":"a.pdf","size":1,"contentType":"%s"}"""
                        .formatted(contentType)))
                .andExpect(status().isCreated());
        assertThat(savedFile().contentType()).isNull();
    }

    @Test
    void happy_xinChữKýMới_fileCũCùngNgữCảnhHếtHạn() throws Exception {
        UUID user = UUID.randomUUID();
        StoredFile old = pending(UUID.randomUUID(), user, "CONTENT_DRAFT", CAMPAIGN, TASK);
        when(files.findUnattached(user, "CONTENT_DRAFT", CAMPAIGN, TASK)).thenReturn(java.util.List.of(old));
        mvc.perform(post(URL).with(koc(user)).contentType(JSON).content(draft("b.mp4", 1)))
                .andExpect(status().isCreated());
        assertThat(old.status()).isEqualTo(FileStatus.EXPIRED);
    }

    // ------------------------------------------------------------------ thiếu dữ liệu

    @Test
    void thiếu_khôngCóBody_400() throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON)).andExpectAll(malformed());
        verify(files, never()).save(any());
    }

    @Test
    void thiếu_bodyRỗng_400_liệtKêField() throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON).content("{}"))
                .andExpectAll(validation())
                .andExpect(jsonPath("$.errors.purpose").exists())
                .andExpect(jsonPath("$.errors.filename").exists())
                .andExpect(jsonPath("$.errors.size").exists());
        verify(files, never()).save(any());
    }

    @Test
    void thiếu_bodyLàNull_400() throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON).content("null")).andExpectAll(malformed());
    }

    static Stream<Arguments> thiếuTừngField() {
        return Stream.of(
                Arguments.of("purpose", "{\"filename\":\"a.pdf\",\"size\":1}"),
                Arguments.of("purpose", "{\"purpose\":null,\"filename\":\"a.pdf\",\"size\":1}"),
                Arguments.of("purpose", "{\"purpose\":\"\",\"filename\":\"a.pdf\",\"size\":1}"),
                Arguments.of("purpose", "{\"purpose\":\"   \",\"filename\":\"a.pdf\",\"size\":1}"),
                Arguments.of("filename", "{\"purpose\":\"BUSINESS_CERTIFICATE\",\"size\":1}"),
                Arguments.of("filename", "{\"purpose\":\"BUSINESS_CERTIFICATE\",\"filename\":null,\"size\":1}"),
                Arguments.of("filename", "{\"purpose\":\"BUSINESS_CERTIFICATE\",\"filename\":\"\",\"size\":1}"),
                Arguments.of("filename", "{\"purpose\":\"BUSINESS_CERTIFICATE\",\"filename\":\" \\t \",\"size\":1}"),
                // size là long nguyên thuỷ: thiếu hoặc null → 0 → @Positive báo lỗi
                Arguments.of("size", "{\"purpose\":\"BUSINESS_CERTIFICATE\",\"filename\":\"a.pdf\"}"),
                Arguments.of("size", "{\"purpose\":\"BUSINESS_CERTIFICATE\",\"filename\":\"a.pdf\",\"size\":null}"));
    }

    @ParameterizedTest(name = "[{index}] thiếu {0}: {1}")
    @MethodSource("thiếuTừngField")
    void thiếu_từngFieldBắtBuộc_400(String field, String body) throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(body))
                .andExpectAll(validation())
                .andExpect(jsonPath("$.errors." + field).exists());
        verify(files, never()).save(any());
    }

    @Test
    void thiếu_campaignIdVớiVideoNháp_400() throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON).content("""
                        {"purpose":"CONTENT_DRAFT","filename":"a.mp4","size":1}"""))
                .andExpectAll(rejected())
                .andExpect(jsonPath("$.message").value("campaignId bắt buộc với CONTENT_DRAFT"));
    }

    @Test
    void thiếu_campaignIdVớiẢnhNộpTask_400() throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON).content("""
                        {"purpose":"TASK_SUBMISSION","filename":"a.jpg","size":1,"campaignId":null}"""))
                .andExpectAll(rejected());
    }

    // ------------------------------------------------------------------ sai format

    @ParameterizedTest
    @ValueSource(strings = {"{", "{\"purpose\":", "not json", "[]", "{\"purpose\":\"BUSINESS_CERTIFICATE\",}"})
    void saiFormat_jsonHỏng_400(String body) throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(body)).andExpectAll(malformed());
        verify(files, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"abc\"", "\"1MB\"", "{}", "[1]", "9223372036854775808", "1e40"})
    void saiFormat_sizeKhôngPhảiSốNguyên_400(String size) throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", size)))
                .andExpectAll(malformed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"not-a-uuid\"", "123", "\"\"", "true"})
    void saiFormat_campaignIdKhôngPhảiUuid_400(String campaignId) throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON).content("""
                        {"purpose":"CONTENT_DRAFT","filename":"a.mp4","size":1,"campaignId":%s}""".formatted(campaignId)))
                .andExpect(status().isBadRequest());
        verify(files, never()).save(any());
    }

    @Test
    void saiFormat_taskIdKhôngPhảiUuid_400() throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON).content("""
                        {"purpose":"CONTENT_DRAFT","filename":"a.mp4","size":1,"campaignId":"%s","taskId":"xyz"}"""
                        .formatted(CAMPAIGN)))
                .andExpectAll(malformed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "1.5", "true", "false", "[\"a.pdf\"]", "{\"n\":\"a.pdf\"}"})
    void saiFormat_filenameSaiKiểu(String filename) throws Exception {
        // Số / boolean không bị ép thành chuỗi; mảng / object → JSON không đọc được. Tất cả → 400 malformed
        mvc.perform(post(URL).with(business()).contentType(JSON).content("""
                        {"purpose":"BUSINESS_CERTIFICATE","filename":%s,"size":1}""".formatted(filename)))
                .andExpectAll(malformed());
        verify(files, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"purpose", "contentType"})
    void saiFormat_sốHoặcBooleanVàoFieldChuỗi_400(String field) throws Exception {
        for (String value : new String[]{"123", "0", "2.5", "true"}) {
            String body = cert("a.pdf", 1).replace("}", ",\"" + field + "\":" + value + "}");
            if ("purpose".equals(field)) {
                body = """
                        {"purpose":%s,"filename":"a.pdf","size":1}""".formatted(value);
            }
            mvc.perform(post(URL).with(business()).contentType(JSON).content(body)).andExpectAll(malformed());
        }
        verify(files, never()).save(any());
    }

    @Test
    void happy_sizeDạngChuỗiSố_vẫnNhận() throws Exception {
        // Chiều chuỗi → số giữ nguyên (FE/mobile có thể gửi "1024")
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", "\"1024\"")))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"AVATAR", "content_draft", "Content_Draft", "CONTENT_DRAFT ", "KYC_DOCUMENT"})
    void saiFormat_purposeKhôngTồnTại_400(String purpose) throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON).content("""
                        {"purpose":"%s","filename":"a.mp4","size":1,"campaignId":"%s"}""".formatted(purpose, CAMPAIGN)))
                .andExpectAll(rejected())
                .andExpect(jsonPath("$.message").value("purpose không hợp lệ: " + purpose));
        verify(storage, never()).signUpload(anyString(), anyString(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"clip.mov", "clip.avi", "clip", "clip.", ".mp4.exe", "clip.mp4 .exe", "clip.mkv",
            "clip.mp4/", "mp4"})
    void saiFormat_đuôiFileVideoKhôngĐượcNhận_400(String filename) throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON).content(draft(filename, 1)))
                .andExpectAll(rejected())
                .andExpect(jsonPath("$.message").value("Chỉ nhận file mp4"));
        verify(files, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"gpkd.docx", "gpkd.gif", "gpkd.svg", "gpkd.mp4", "gpkd.pdf.exe", "gpkd.webp"})
    void saiFormat_đuôiFileChứngNhậnKhôngĐượcNhận_400(String filename) throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert(filename, 1)))
                .andExpectAll(rejected())
                .andExpect(jsonPath("$.message").value("Chỉ nhận file jpg, pdf, png"));
    }

    @Test
    void saiFormat_contentTypeKhôngPhảiJson_415() throws Exception {
        mvc.perform(post(URL).with(business()).contentType(MediaType.TEXT_PLAIN).content(cert("a.pdf", 1)))
                .andExpectAll(error(415, "REQ_005"));
        verify(files, never()).save(any());
    }


    // ------------------------------------------------------------------ biên

    @ParameterizedTest
    @ValueSource(longs = {0, -1, -104857600, Long.MIN_VALUE})
    void biên_sizeKhôngDương_400(long size) throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", size)))
                .andExpectAll(validation())
                .andExpect(jsonPath("$.errors.size").exists());
    }

    @Test
    void biên_sizeĐúngMax_201_vàMax1_400() throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON).content(draft("a.mp4", DRAFT_MAX)))
                .andExpect(status().isCreated());
        mvc.perform(post(URL).with(koc()).contentType(JSON).content(draft("a.mp4", DRAFT_MAX + 1)))
                .andExpectAll(rejected())
                .andExpect(jsonPath("$.message").value("File tối đa 100 MB"));
    }

    @Test
    void biên_sizeChứngNhận_max5MB() throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", CERT_MAX)))
                .andExpect(status().isCreated());
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", CERT_MAX + 1)))
                .andExpectAll(rejected())
                .andExpect(jsonPath("$.message").value("File tối đa 5 MB"));
    }

    @Test
    void biên_sizeẢnhNộpTask_max10MB() throws Exception {
        String body = "{\"purpose\":\"TASK_SUBMISSION\",\"filename\":\"a.png\",\"size\":%d,\"campaignId\":\"" + CAMPAIGN + "\"}";
        mvc.perform(post(URL).with(koc()).contentType(JSON).content(body.formatted(SUBMISSION_MAX)))
                .andExpect(status().isCreated());
        mvc.perform(post(URL).with(koc()).contentType(JSON).content(body.formatted(SUBMISSION_MAX + 1)))
                .andExpectAll(rejected());
    }

    @Test
    void biên_sizeLongMax_400() throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", Long.MAX_VALUE)))
                .andExpectAll(rejected());
    }

    @Test
    void biên_purposeDài40_qua_41_400() throws Exception {
        String p41 = "A".repeat(41);
        mvc.perform(post(URL).with(business()).contentType(JSON).content("""
                        {"purpose":"%s","filename":"a.pdf","size":1}""".formatted(p41)))
                .andExpectAll(validation())
                .andExpect(jsonPath("$.errors.purpose").exists());
        // 40 ký tự qua validation, tới luật purpose
        mvc.perform(post(URL).with(business()).contentType(JSON).content("""
                        {"purpose":"%s","filename":"a.pdf","size":1}""".formatted("A".repeat(40))))
                .andExpectAll(rejected());
    }

    @Test
    void biên_filenameDài255_201_và256_400() throws Exception {
        String name255 = "a".repeat(251) + ".pdf";
        String name256 = "a".repeat(252) + ".pdf";
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert(name255, 1)))
                .andExpect(status().isCreated());
        assertThat(savedFile().originalFilename()).hasSize(255);
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert(name256, 1)))
                .andExpectAll(validation())
                .andExpect(jsonPath("$.errors.filename").exists());
    }

    @Test
    void biên_contentTypeDài100_201_và101_400() throws Exception {
        String body = "{\"purpose\":\"BUSINESS_CERTIFICATE\",\"filename\":\"a.pdf\",\"size\":1,\"contentType\":\"%s\"}";
        mvc.perform(post(URL).with(business()).contentType(JSON).content(body.formatted("x".repeat(100))))
                .andExpect(status().isCreated());
        mvc.perform(post(URL).with(business()).contentType(JSON).content(body.formatted("x".repeat(101))))
                .andExpectAll(validation())
                .andExpect(jsonPath("$.errors.contentType").exists());
    }

    // ------------------------------------------------------------------ quyền

    @Test
    void quyền_khôngToken_401() throws Exception {
        mvc.perform(post(URL).contentType(JSON).content(cert("a.pdf", 1))).andExpect(status().isUnauthorized());
        verify(files, never()).save(any());
    }

    @Test
    void quyền_adminHoặcModerator_403() throws Exception {
        mvc.perform(post(URL).with(admin()).contentType(JSON).content(cert("a.pdf", 1))).andExpectAll(forbidden());
        mvc.perform(post(URL).with(moderator()).contentType(JSON).content(cert("a.pdf", 1))).andExpectAll(forbidden());
    }

    @Test
    void quyền_kocXinChữKýChứngNhậnDoanhNghiệp_403() throws Exception {
        mvc.perform(post(URL).with(koc()).contentType(JSON).content(cert("a.pdf", 1)))
                .andExpectAll(forbidden())
                .andExpect(jsonPath("$.message").value("Tài khoản này không được upload loại file BUSINESS_CERTIFICATE"));
    }

    @Test
    void quyền_businessXinChữKýVideoNháp_403() throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(draft("a.mp4", 1)))
                .andExpectAll(forbidden());
        verify(files, never()).save(any());
    }

    // ------------------------------------------------------------------ nghiệp vụ tầng service

    @Test
    void nghiệpVụ_khoChưaCấuHình_503() throws Exception {
        when(storage.configured()).thenReturn(false);
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", 1)))
                .andExpectAll(error(503, "UPL_005"));
    }

    @Test
    void nghiệpVụ_cầuDaoDungLượngNgắt_503() throws Exception {
        usageGuard.update(OptionalDouble.of(95));
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", 1)))
                .andExpectAll(error(503, "UPL_005"));
        verify(files, never()).save(any());
    }

    @Test
    void nghiệpVụ_tảiQuáNhanhTrongPhút_429() throws Exception {
        when(files.countCreatedSince(any(), eq(NOW.minus(Duration.ofMinutes(1))))).thenReturn(10L);
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", 1)))
                .andExpectAll(error(429, "UPL_004"))
                .andExpect(jsonPath("$.message").value("Tải lên quá nhanh — thử lại sau ít phút"));
    }

    @Test
    void nghiệpVụ_hếtLượtTrongNgày_429() throws Exception {
        when(files.countCreatedSince(any(), eq(NOW.minus(Duration.ofHours(24))))).thenReturn(50L);
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", 1)))
                .andExpectAll(error(429, "UPL_004"));
    }

    @Test
    void nghiệpVụ_bịTừChốiQuáNhiều_429() throws Exception {
        when(files.countByStatusSince(any(), eq(FileStatus.REJECTED), any())).thenReturn(5L);
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", 1)))
                .andExpectAll(error(429, "UPL_004"));
    }

    @Test
    void nghiệpVụ_vượtDungLượngNgày_429() throws Exception {
        when(files.sumDeclaredBytesSince(any(), eq("BUSINESS_CERTIFICATE"), any())).thenReturn(50 * MB - 10);
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", 11)))
                .andExpectAll(error(429, "UPL_004"));
        // vừa khít hạn mức ngày thì vẫn nhận
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", 10)))
                .andExpect(status().isCreated());
    }

    @Test
    void nghiệpVụ_quáNhiềuFileChưaNộp_429() throws Exception {
        when(files.countUnattached(any())).thenReturn(10L);
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", 1)))
                .andExpectAll(error(429, "UPL_004"));
    }

    // ------------------------------------------------------------------ BUG


    @Test
    void saiScale_sizeThậpPhân_400() throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", "1.9")))
                .andExpectAll(malformed());
        verify(files, never()).save(any());
    }

    /** Số nguyên viết dạng thập phân (1.0) cũng bị từ chối: web/mobile gửi File.size là số nguyên. */
    @Test
    void saiScale_sizeDạng1Chấm0_400() throws Exception {
        mvc.perform(post(URL).with(business()).contentType(JSON).content(cert("a.pdf", "1.0")))
                .andExpectAll(malformed());
    }

    @Test
    void saiMethod_405() throws Exception {
        mvc.perform(put(URL).with(business()).contentType(JSON).content(cert("a.pdf", 1)))
                .andExpectAll(error(405, "REQ_004"))
                .andExpect(header().exists("Allow"));
    }

    @Test
    void đườngDẫnKhôngTồnTại_404() throws Exception {
        mvc.perform(get(URL + "/khong-co/gi-ca").with(business())).andExpectAll(error(404, "NOT_FOUND"));
    }

}
