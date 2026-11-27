package com.influencer.upload.core.application.port.out;

import com.influencer.upload.core.domain.model.RemoteResource;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;

/**
 * Kho file bên ngoài (Cloudinary). {@code deliveryType} lấy theo từng file (cột delivery_type): file mới là
 * {@code authenticated} (cả bản gốc lẫn bản biến đổi đều cần chữ ký), file cũ có thể là {@code private}.
 */
public interface MediaStoragePort {

    /** Đã có đủ cloud name / API key / secret. */
    boolean configured();

    /** Form upload có chữ ký cho trình duyệt: khoá public_id, type, overwrite=false, allowed_formats. */
    UploadForm signUpload(String publicId, String resourceType, String deliveryType, Set<String> formats,
                          Instant timestamp);

    /** Thông tin thật của object; rỗng nếu chưa có. */
    Optional<RemoteResource> find(String publicId, String resourceType, String deliveryType);

    /** Xoá object; không có cũng coi là xong. */
    void destroy(String publicId, String resourceType, String deliveryType);

    String downloadUrl(String publicId, String resourceType, String deliveryType, String format, Instant expiresAt,
                       boolean attachment);

    /** % hạn mức gói đã dùng (lớn nhất trong các chỉ số), rỗng nếu không đọc được. */
    OptionalDouble usagePercent();

    record UploadForm(String url, Map<String, String> params) {
    }
}
