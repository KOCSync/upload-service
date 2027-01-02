package com.influencer.upload.api.web;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * Body JSON của REST API đọc chặt hơn mặc định:
 * <ul>
 *   <li>số thập phân (1.5) vào field int/long → 400, không lặng lẽ cắt thành 1;</li>
 *   <li>enum gửi dạng số thứ tự → 400;</li>
 *   <li>số hoặc boolean vào field String ({@code "purpose":123}) → 400, không ép thành chuỗi
 *       (chiều chuỗi → số, vd {@code "size":"1024"}, giữ nguyên).</li>
 * </ul>
 * Chỉ áp dụng cho converter của Spring MVC (thay converter bằng bản mới dùng ObjectMapper copy),
 * không đổi bean ObjectMapper chung mà CloudinaryStorageAdapter dùng để đọc phản hồi Cloudinary.
 */
@Configuration
public class StrictJsonMvcConfig implements WebMvcConfigurer {

    @Override
    public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
        for (int i = 0; i < converters.size(); i++) {
            if (converters.get(i) instanceof MappingJackson2HttpMessageConverter jackson) {
                ObjectMapper strict = jackson.getObjectMapper().copy()
                        .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                        .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS);
                strict.coercionConfigFor(LogicalType.Textual)
                        .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
                MappingJackson2HttpMessageConverter replacement = new MappingJackson2HttpMessageConverter(strict);
                replacement.setSupportedMediaTypes(jackson.getSupportedMediaTypes());
                converters.set(i, replacement);
            }
        }
    }
}
