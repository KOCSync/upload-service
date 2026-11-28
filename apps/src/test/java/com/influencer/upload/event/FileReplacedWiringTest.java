package com.influencer.upload.event;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** Bật listener (không khởi động container → không cần broker): bean listener + error handler dựng được. */
@SpringBootTest(properties = {
        "app.events.file-replaced.enabled=true",
        "spring.kafka.listener.auto-startup=false"})
@ActiveProfiles("test")
class FileReplacedWiringTest {

    @Autowired
    ApplicationContext context;

    @Test
    void listenerAndErrorHandlerAreWired() {
        assertThat(context.getBeansOfType(FileReplacedListener.class)).hasSize(1);
        assertThat(context.getBeansOfType(DefaultErrorHandler.class)).hasSize(1);
    }
}
