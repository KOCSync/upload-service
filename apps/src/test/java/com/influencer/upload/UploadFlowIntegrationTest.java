package com.influencer.upload;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.upload.core.application.port.in.FileMaintenanceUseCase;
import com.influencer.upload.core.application.service.UsageGuard;
import com.influencer.upload.infra.cloudinary.CloudinarySigner;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Luồng đầy đủ qua HTTP: CloudinaryStorageAdapter thật ↔ Cloudinary giả (kiểm chữ ký + Basic Auth). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UploadFlowIntegrationTest {

    private static final String SECRET = "test-api-secret";
    private static final String API_KEY = "123456789";
    private static final String INTERNAL = "test-internal-secret-0123456789abcdef";
    private static final ObjectMapper JSON = new ObjectMapper();
    /** public_id → {format, bytes, resource_type} — "trình duyệt" upload thẳng thì ghi vào đây. */
    private static final Map<String, Map<String, Object>> objects = new ConcurrentHashMap<>();
    private static final List<String> destroyed = new CopyOnWriteArrayList<>();
    private static volatile double usedPercent = 12.5;
    private static final HttpServer cloudinary = startFakeCloudinary();

    @Autowired
    private MockMvc mvc;
    @Autowired
    private FileMaintenanceUseCase maintenance;
    @Autowired
    private UsageGuard usageGuard;

    @DynamicPropertySource
    static void cloudinaryUrl(DynamicPropertyRegistry registry) {
        registry.add("app.cloudinary.api-base-url", () -> "http://localhost:" + cloudinary.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        cloudinary.stop(0);
    }

    @Test
    void certificateUploadCompleteAttachUrlDelete() throws Exception {
        UUID owner = UUID.randomUUID();
        JsonNode ticket = JSON.readTree(mvc.perform(post("/api/v1/uploads").with(user(owner, "business"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"purpose":"BUSINESS_CERTIFICATE","filename":"giay-phep.pdf","size":120000,
                                 "contentType":"application/pdf"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());

        String fileId = ticket.get("fileId").asText();
        JsonNode params = ticket.get("params");
        String publicId = params.get("public_id").asText();
        assertThat(publicId).isEqualTo("ko-sync/test/certificates/" + fileId);
        assertThat(ticket.get("uploadUrl").asText()).endsWith("/v1_1/demo-cloud/image/upload");
        assertThat(params.get("type").asText()).isEqualTo("authenticated");
        assertThat(params.get("overwrite").asText()).isEqualTo("false");
        assertThat(params.get("allowed_formats").asText()).isEqualTo("jpg,pdf,png");
        assertThat(params.get("api_key").asText()).isEqualTo(API_KEY);
        Map<String, String> signed = new HashMap<>();
        params.fields().forEachRemaining(e -> signed.put(e.getKey(), e.getValue().asText()));
        assertThat(params.get("signature").asText()).isEqualTo(CloudinarySigner.sign(signed, SECRET));

        // Chưa upload → 409
        mvc.perform(post("/api/v1/uploads/{id}/complete", fileId).with(user(owner, "business")))
                .andExpect(status().isConflict());
        // Trình duyệt upload thẳng lên Cloudinary
        objects.put(publicId, Map.of("format", "pdf", "bytes", 118000, "resource_type", "image", "version", 17));
        // Người khác không thấy file
        mvc.perform(post("/api/v1/uploads/{id}/complete", fileId).with(user(UUID.randomUUID(), "business")))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/uploads/{id}/complete", fileId).with(user(owner, "business")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.bytes").value(118000))
                .andExpect(jsonPath("$.format").value("pdf"));
        mvc.perform(get("/api/v1/uploads").param("purpose", "BUSINESS_CERTIFICATE").with(user(owner, "business")))
                .andExpect(jsonPath("$[0].fileId").value(fileId));

        UUID certId = UUID.randomUUID();
        String attach = """
                {"ownerUserId":"%s","purpose":"BUSINESS_CERTIFICATE","entityType":"BUSINESS_CERTIFICATE",
                 "entityId":"%s"}""".formatted(owner, certId);
        mvc.perform(post("/api/v1/internal/files/{id}/attach", fileId)
                        .contentType(MediaType.APPLICATION_JSON).content(attach))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/internal/files/{id}/attach", fileId)
                        .header("X-Internal-Secret", INTERNAL).header("X-Caller", "business-service")
                        .contentType(MediaType.APPLICATION_JSON).content(attach))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ATTACHED"))
                .andExpect(jsonPath("$.entityId").value(certId.toString()));

        String url = JSON.readTree(mvc.perform(get("/api/v1/internal/files/{id}/url", fileId)
                        .header("X-Internal-Secret", INTERNAL).param("ttl", "300").param("attachment", "true"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("url").asText();
        URI uri = URI.create(url);
        assertThat(uri.getPath()).isEqualTo("/v1_1/demo-cloud/image/download");
        Map<String, String> query = parseQuery(uri.getRawQuery());
        assertThat(query).containsEntry("public_id", publicId).containsEntry("format", "pdf")
                .containsEntry("type", "authenticated").containsEntry("attachment", "true").containsKey("expires_at");
        assertThat(query.get("signature")).isEqualTo(CloudinarySigner.sign(query, SECRET));

        mvc.perform(delete("/api/v1/internal/files/{id}", fileId).header("X-Internal-Secret", INTERNAL))
                .andExpect(status().isNoContent());
        assertThat(destroyed).contains(publicId);
        assertThat(objects).doesNotContainKey(publicId);
        mvc.perform(get("/api/v1/internal/files/{id}", fileId).header("X-Internal-Secret", INTERNAL))
                .andExpect(jsonPath("$.status").value("DELETED"));
    }

    @Test
    void wrongFileIsRejectedAndDeleted() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID campaign = UUID.randomUUID();
        JsonNode ticket = JSON.readTree(mvc.perform(post("/api/v1/uploads").with(user(owner, "koc"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"purpose":"CONTENT_DRAFT","filename":"nhap.mp4","size":5000000,
                                 "campaignId":"%s"}""".formatted(campaign)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.resourceType").value("video"))
                .andReturn().getResponse().getContentAsString());
        String fileId = ticket.get("fileId").asText();
        String publicId = ticket.get("params").get("public_id").asText();
        objects.put(publicId, Map.of("format", "mp4", "bytes", 150L * 1024 * 1024, "resource_type", "video",
                "version", 3, "duration", 61.2));

        mvc.perform(post("/api/v1/uploads/{id}/complete", fileId).with(user(owner, "koc")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UPL_003"));
        assertThat(destroyed).contains(publicId);
        mvc.perform(get("/api/v1/uploads/{id}", fileId).with(user(owner, "koc")))
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    void roleAndValidationAndUsageBreaker() throws Exception {
        mvc.perform(post("/api/v1/uploads").with(user(UUID.randomUUID(), "koc"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"purpose":"BUSINESS_CERTIFICATE","filename":"a.pdf","size":10}"""))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/uploads").with(user(UUID.randomUUID(), "admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"purpose":"BUSINESS_CERTIFICATE","filename":"a.pdf","size":10}"""))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/uploads").with(user(UUID.randomUUID(), "koc"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"purpose":"CONTENT_DRAFT","filename":"a.exe","size":10,
                                 "campaignId":"%s"}""".formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest());

        usedPercent = 97;
        maintenance.refreshUsage();
        assertThat(usageGuard.blocked()).isTrue();
        mvc.perform(post("/api/v1/uploads").with(user(UUID.randomUUID(), "business"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"purpose":"BUSINESS_CERTIFICATE","filename":"a.pdf","size":10}"""))
                .andExpect(status().isServiceUnavailable());
        usedPercent = 12.5;
        maintenance.refreshUsage();
        assertThat(usageGuard.blocked()).isFalse();
    }

    // ------------------------------------------------------------------ helpers

    private static RequestPostProcessor user(UUID id, String role) {
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject(id.toString()).claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role.toUpperCase()));
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> out = new HashMap<>();
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            out.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return out;
    }

    private static HttpServer startFakeCloudinary() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            String basic = "Basic " + Base64.getEncoder()
                    .encodeToString((API_KEY + ":" + SECRET).getBytes(StandardCharsets.UTF_8));
            server.createContext("/v1_1/demo-cloud/", ex -> {
                String path = ex.getRequestURI().getPath().substring("/v1_1/demo-cloud/".length());
                if (path.equals("usage")) {
                    if (!basic.equals(ex.getRequestHeaders().getFirst("Authorization"))) {
                        send(ex, 401, "{}");
                        return;
                    }
                    send(ex, 200, """
                            {"plan":"Free","credits":{"usage":3.1,"limit":25,"used_percent":%s},
                             "storage":{"usage":100,"used_percent":1.0},"objects":{"usage":4}}"""
                            .formatted(usedPercent));
                } else if (path.startsWith("resources/")) {
                    if (!basic.equals(ex.getRequestHeaders().getFirst("Authorization"))) {
                        send(ex, 401, "{}");
                        return;
                    }
                    // resources/<resource_type>/authenticated/<public_id>
                    String[] parts = path.split("/", 4);
                    Map<String, Object> obj = objects.get(parts[3]);
                    if (obj == null || !"authenticated".equals(parts[2]) || !parts[1].equals(obj.get("resource_type"))) {
                        send(ex, 404, "{\"error\":{\"message\":\"Resource not found\"}}");
                        return;
                    }
                    Map<String, Object> body = new HashMap<>(obj);
                    body.put("public_id", parts[3]);
                    body.put("type", "authenticated");
                    send(ex, 200, JSON.writeValueAsString(body));
                } else if (path.endsWith("/destroy") && "POST".equals(ex.getRequestMethod())) {
                    Map<String, String> form = parseQuery(new String(ex.getRequestBody().readAllBytes(),
                            StandardCharsets.UTF_8));
                    if (!API_KEY.equals(form.get("api_key"))
                            || !CloudinarySigner.sign(form, SECRET).equals(form.get("signature"))) {
                        send(ex, 401, "{\"error\":{\"message\":\"Invalid Signature\"}}");
                        return;
                    }
                    if (!"authenticated".equals(form.get("type"))) {
                        send(ex, 200, "{\"result\":\"not found\"}");
                        return;
                    }
                    boolean existed = objects.remove(form.get("public_id")) != null;
                    destroyed.add(form.get("public_id"));
                    send(ex, 200, existed ? "{\"result\":\"ok\"}" : "{\"result\":\"not found\"}");
                } else {
                    send(ex, 404, "{}");
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void send(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }
}
