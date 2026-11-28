package com.influencer.upload.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.upload.core.application.port.in.InternalFileUseCase;
import com.influencer.upload.core.domain.exception.FileNotFoundException;
import com.influencer.upload.core.domain.exception.OperationNotPermittedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Nhận {@code upload.file-replaced}: xoá file cũ trong DB rồi trên Cloudinary.
 *
 * <p>Event sai (không đọc được, sai loại, file không khớp chủ / entity) bị bỏ qua và ghi log, không thử lại:
 * gửi lại cũng sai y như vậy. Lỗi tạm thời (DB, ...) ném ra để error handler thử lại rồi đẩy sang DLT.
 * Lỗi Cloudinary không ném: file đã DELETED, job dọn sẽ xoá object sau.</p>
 */
@Component
@ConditionalOnProperty(name = "app.events.file-replaced.enabled", havingValue = "true")
public class FileReplacedListener {

    private static final Logger log = LoggerFactory.getLogger(FileReplacedListener.class);

    private final InternalFileUseCase files;
    private final ObjectMapper mapper;

    public FileReplacedListener(InternalFileUseCase files) {
        this.files = files;
        this.mapper = new ObjectMapper();
    }

    @KafkaListener(topics = "${app.events.file-replaced.topic:upload.file-replaced}")
    public void onMessage(String payload) {
        FileReplacedEvent event;
        try {
            event = mapper.readValue(payload, FileReplacedEvent.class);
        } catch (JsonProcessingException e) {
            log.warn("Bỏ qua event file-replaced: không đọc được payload ({})", e.getOriginalMessage());
            return;
        }
        if (event.eventType() != null && !FileReplacedEvent.TYPE.equals(event.eventType())) {
            log.warn("Bỏ qua event {}: eventType {} không phải {}", event.eventId(), event.eventType(),
                    FileReplacedEvent.TYPE);
            return;
        }
        try {
            boolean deleted = files.replace(event.toCommand(), event.producer());
            log.info("Event {}: file {} {} (thay bằng {})", event.eventId(), event.oldFileId(),
                    deleted ? "đã xoá" : "đã xoá từ trước", event.newFileId());
        } catch (IllegalArgumentException | OperationNotPermittedException | FileNotFoundException e) {
            log.warn("Bỏ qua event {} (old {}, new {}): {}", event.eventId(), event.oldFileId(), event.newFileId(),
                    e.getMessage());
        }
    }
}
