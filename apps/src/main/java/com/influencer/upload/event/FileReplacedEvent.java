package com.influencer.upload.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.influencer.upload.core.application.port.in.ReplaceCommand;

import java.util.UUID;

/**
 * Event {@code upload.file-replaced}, key = entityId. Service nghiệp vụ ghi vào outbox cùng transaction
 * với việc ghi đè fileId trong bản ghi của nó, sau khi đã attach file mới.
 *
 * <pre>
 * {"eventId":"…","eventType":"FILE_REPLACED","producer":"business-service",
 *  "oldFileId":"…","newFileId":"…","entityType":"certificate","entityId":"…",
 *  "ownerUserId":"…","occurredAt":"2026-11-29T03:00:00Z"}
 * </pre>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FileReplacedEvent(UUID eventId, String eventType, String producer, UUID oldFileId, UUID newFileId,
                                String entityType, UUID entityId, UUID ownerUserId, String occurredAt) {

    public static final String TYPE = "FILE_REPLACED";

    ReplaceCommand toCommand() {
        return new ReplaceCommand(oldFileId, newFileId, entityType, entityId, ownerUserId);
    }
}
