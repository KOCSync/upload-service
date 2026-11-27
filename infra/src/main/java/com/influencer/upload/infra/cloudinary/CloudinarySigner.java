package com.influencer.upload.infra.cloudinary;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeMap;

/**
 * Chữ ký Cloudinary (cloudinary.com/documentation/authentication_signatures):
 * sắp xếp tham số theo tên, nối "name=value" bằng '&amp;', nối thẳng API secret vào cuối, SHA-1 hex.
 * Không ký file, cloud_name, resource_type, api_key (và chính signature). Tham số rỗng bị bỏ.
 * Chữ ký hợp lệ 1 giờ kể từ timestamp.
 */
public final class CloudinarySigner {

    private static final Set<String> EXCLUDED = Set.of("file", "cloud_name", "resource_type", "api_key", "signature");

    private CloudinarySigner() {
    }

    public static String stringToSign(Map<String, String> params) {
        StringJoiner joiner = new StringJoiner("&");
        new TreeMap<>(params).forEach((name, value) -> {
            if (!EXCLUDED.contains(name) && value != null && !value.isEmpty()) {
                joiner.add(name + "=" + value);
            }
        });
        return joiner.toString();
    }

    public static String sign(Map<String, String> params, String apiSecret) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1")
                    .digest((stringToSign(params) + apiSecret).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
