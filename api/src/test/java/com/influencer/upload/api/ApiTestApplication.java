package com.influencer.upload.api;

import com.influencer.upload.api.security.WebSecurityProperties;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Điểm neo cho @WebMvcTest của module api (module này không có class @SpringBootApplication).
 * Không component-scan: test tự @Import controller/handler/security cần dùng.
 */
@SpringBootConfiguration
@EnableConfigurationProperties(WebSecurityProperties.class)
public class ApiTestApplication {
}
