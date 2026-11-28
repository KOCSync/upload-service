package com.influencer.upload.event;

import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/** Lỗi tạm thời: thử lại 3 lần cách 2 giây, vẫn lỗi thì đẩy sang {@code <topic>.DLT}. */
@Configuration
@ConditionalOnProperty(name = "app.events.file-replaced.enabled", havingValue = "true")
public class FileReplacedKafkaConfig {

    @Bean
    DefaultErrorHandler fileReplacedErrorHandler(KafkaTemplate<String, String> kafkaTemplate,
                                                 @Value("${app.events.file-replaced.topic:upload.file-replaced}")
                                                 String topic) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (rec, ex) -> new TopicPartition(topic + ".DLT", -1));
        recoverer.setFailIfSendResultIsError(true);
        return new DefaultErrorHandler(recoverer, new FixedBackOff(2_000L, 3L));
    }
}
