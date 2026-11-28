package com.influencer.upload.core.application.port.in;

import java.util.UUID;

/**
 * Service nghiệp vụ đã ghi đè file của một bản ghi: file mới đã attach, file cũ cần xoá.
 * Đến từ event {@code upload.file-replaced}.
 *
 * @param oldFileId   file cũ, đang ATTACHED vào đúng entity
 * @param newFileId   file mới, đã ATTACHED vào cùng entity, cùng chủ, cùng purpose
 * @param ownerUserId chủ của cả hai file
 */
public record ReplaceCommand(UUID oldFileId, UUID newFileId, String entityType, UUID entityId,
                             UUID ownerUserId) {
}
