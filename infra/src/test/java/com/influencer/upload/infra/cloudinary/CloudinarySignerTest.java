package com.influencer.upload.infra.cloudinary;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CloudinarySignerTest {

    /** Ví dụ trong cloudinary.com/documentation/authentication_signatures (secret "abcd"). */
    @Test
    void matchesDocumentedExample() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("timestamp", "1315060510");
        params.put("public_id", "sample_image");
        params.put("eager", "w_400,h_300,c_pad|w_260,h_200,c_crop");

        assertThat(CloudinarySigner.stringToSign(params))
                .isEqualTo("eager=w_400,h_300,c_pad|w_260,h_200,c_crop&public_id=sample_image&timestamp=1315060510");
        assertThat(CloudinarySigner.sign(params, "abcd")).isEqualTo("bfd09f95f331f558cbd1320e67aa8d488770583e");
    }

    @Test
    void excludesUnsignedAndEmptyParams() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("public_id", "a/b");
        params.put("api_key", "123");
        params.put("resource_type", "video");
        params.put("file", "x");
        params.put("cloud_name", "demo");
        params.put("signature", "old");
        params.put("tags", "");
        params.put("timestamp", "1");

        assertThat(CloudinarySigner.stringToSign(params)).isEqualTo("public_id=a/b&timestamp=1");
    }
}
