package com.influencer.upload.core.application.port.in;

import com.influencer.upload.core.domain.model.StoredFile;

import java.util.List;
import java.util.UUID;

/** API cho trình duyệt (JWT). Mọi thao tác chỉ trên file của chính người gọi. */
public interface UploadUseCase {

    UploadTicket createUpload(Actor actor, CreateUploadCommand command);

    StoredFile complete(Actor actor, UUID fileId);

    StoredFile get(Actor actor, UUID fileId);

    /** File chưa gắn (PENDING / READY) của người gọi theo ngữ cảnh — để nộp tiếp sau khi F5. */
    List<StoredFile> listUnattached(Actor actor, String purpose, UUID campaignId, UUID taskId);
}
