package com.influencer.upload.infra.cloudinary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.upload.core.application.port.out.MediaStoragePort;
import com.influencer.upload.core.domain.exception.StorageUnavailableException;
import com.influencer.upload.core.domain.model.RemoteResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeMap;

/**
 * Cloudinary REST (không dùng SDK). Delivery type theo từng file: {@code authenticated} (mặc định cho file mới;
 * bản gốc và bản biến đổi đều cần chữ ký, không tạo được biến đổi qua URL) hoặc {@code private} (file cũ):
 * <ul>
 *   <li>upload: trình duyệt POST thẳng {@code /v1_1/<cloud>/<resource_type>/upload} với form đã ký</li>
 *   <li>find: Admin API {@code GET /v1_1/<cloud>/resources/<resource_type>/<type>/<public_id>} (Basic Auth;
 *       gói free 500 request / giờ)</li>
 *   <li>destroy: Upload API {@code POST /v1_1/<cloud>/<resource_type>/destroy} (đã ký)</li>
 *   <li>downloadUrl: {@code /v1_1/<cloud>/<resource_type>/download?...&expires_at=} (private_download_url)</li>
 *   <li>usage: Admin API {@code GET /v1_1/<cloud>/usage}</li>
 * </ul>
 * Không log URL có chữ ký hay API secret.
 */
@Component
public class CloudinaryStorageAdapter implements MediaStoragePort {

    private static final Set<String> DELIVERY_TYPES = Set.of("authenticated", "private");
    private static final String PUBLIC_ID_PATTERN = "^[a-z0-9-]+(/[a-z0-9-]+)*$";
    private static final Set<String> RESOURCE_TYPES = Set.of("image", "video", "raw");

    private final CloudinaryProperties props;
    private final RestClient client;
    private final ObjectMapper mapper;

    public CloudinaryStorageAdapter(CloudinaryProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(20_000);
        this.client = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public boolean configured() {
        return props.configured();
    }

    @Override
    public UploadForm signUpload(String publicId, String resourceType, String deliveryType, Set<String> formats,
                                 Instant timestamp) {
        check(publicId, resourceType, deliveryType);
        Map<String, String> params = new TreeMap<>();
        params.put("allowed_formats", String.join(",", formats.stream().sorted().toList()));
        params.put("overwrite", "false");
        params.put("public_id", publicId);
        params.put("timestamp", Long.toString(timestamp.getEpochSecond()));
        params.put("type", deliveryType);
        String signature = CloudinarySigner.sign(params, props.apiSecret());
        Map<String, String> form = new LinkedHashMap<>(params);
        form.put("api_key", props.apiKey());
        form.put("signature", signature);
        return new UploadForm(api(resourceType + "/upload"), form);
    }

    @Override
    public Optional<RemoteResource> find(String publicId, String resourceType, String deliveryType) {
        check(publicId, resourceType, deliveryType);
        try {
            String body = client.get()
                    .uri(URI.create(api("resources/" + resourceType + "/" + deliveryType + "/" + publicId)))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth())
                    .retrieve()
                    .body(String.class);
            JsonNode node = mapper.readTree(body);
            JsonNode duration = node.path("duration");
            return Optional.of(new RemoteResource(node.path("bytes").asLong(), node.path("format").asText(null),
                    node.path("resource_type").asText(resourceType), node.path("version").asLong(),
                    duration.isNumber() ? duration.asDouble() : null));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                return Optional.empty();
            }
            throw unavailable("tra cứu file", e.getStatusCode(), e);
        } catch (RestClientException | IOException e) {
            throw new StorageUnavailableException("Không kết nối được kho lưu trữ", e);
        }
    }

    @Override
    public void destroy(String publicId, String resourceType, String deliveryType) {
        check(publicId, resourceType, deliveryType);
        Map<String, String> params = new TreeMap<>();
        params.put("invalidate", "true");
        params.put("public_id", publicId);
        params.put("timestamp", Long.toString(Instant.now().getEpochSecond()));
        params.put("type", deliveryType);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        params.forEach(form::add);
        form.add("api_key", props.apiKey());
        form.add("signature", CloudinarySigner.sign(params, props.apiSecret()));
        try {
            String body = client.post()
                    .uri(URI.create(api(resourceType + "/destroy")))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
            String result = mapper.readTree(body).path("result").asText("");
            if (!"ok".equals(result) && !"not found".equals(result)) {
                throw new StorageUnavailableException("Xoá file trên kho lưu trữ thất bại: " + result);
            }
        } catch (RestClientResponseException e) {
            throw unavailable("xoá file", e.getStatusCode(), e);
        } catch (RestClientException | IOException e) {
            throw new StorageUnavailableException("Không kết nối được kho lưu trữ", e);
        }
    }

    @Override
    public String downloadUrl(String publicId, String resourceType, String deliveryType, String format,
                              Instant expiresAt, boolean attachment) {
        check(publicId, resourceType, deliveryType);
        if (format == null || !format.matches("^[a-z0-9]{1,10}$")) {
            throw new IllegalArgumentException("format không hợp lệ");
        }
        Map<String, String> params = new TreeMap<>();
        if (attachment) {
            params.put("attachment", "true");
        }
        params.put("expires_at", Long.toString(expiresAt.getEpochSecond()));
        params.put("format", format);
        params.put("public_id", publicId);
        params.put("timestamp", Long.toString(Instant.now().getEpochSecond()));
        params.put("type", deliveryType);
        String signature = CloudinarySigner.sign(params, props.apiSecret());
        StringJoiner query = new StringJoiner("&");
        params.forEach((k, v) -> query.add(k + "=" + encode(v)));
        query.add("api_key=" + encode(props.apiKey()));
        query.add("signature=" + signature);
        return api(resourceType + "/download") + "?" + query;
    }

    @Override
    public OptionalDouble usagePercent() {
        try {
            String body = client.get()
                    .uri(URI.create(api("usage")))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth())
                    .retrieve()
                    .body(String.class);
            // Lấy used_percent lớn nhất trong các khối (credits / storage / bandwidth / transformations ...)
            double max = -1;
            for (Iterator<JsonNode> it = mapper.readTree(body).elements(); it.hasNext(); ) {
                JsonNode used = it.next().path("used_percent");
                if (used.isNumber()) {
                    max = Math.max(max, used.asDouble());
                }
            }
            return max < 0 ? OptionalDouble.empty() : OptionalDouble.of(max);
        } catch (RestClientException | IOException e) {
            return OptionalDouble.empty();
        }
    }

    private String api(String path) {
        return props.apiBaseUrl() + "/v1_1/" + props.cloudName() + "/" + path;
    }

    private String basicAuth() {
        return "Basic " + Base64.getEncoder().encodeToString(
                (props.apiKey() + ":" + props.apiSecret()).getBytes(StandardCharsets.UTF_8));
    }

    private static void check(String publicId, String resourceType, String deliveryType) {
        if (publicId == null || !publicId.matches(PUBLIC_ID_PATTERN) || !RESOURCE_TYPES.contains(resourceType)
                || !DELIVERY_TYPES.contains(deliveryType)) {
            throw new IllegalArgumentException("public_id / resource_type / type không hợp lệ");
        }
    }

    private static StorageUnavailableException unavailable(String action, HttpStatusCode status, Exception cause) {
        return new StorageUnavailableException("Kho lưu trữ lỗi khi " + action + " (HTTP " + status.value() + ")",
                cause);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
