package com.influencer.upload.core.application.port.in;

/** Job định kỳ: dọn file mồ côi / hết hạn, đọc mức dùng Cloudinary cho cầu dao. */
public interface FileMaintenanceUseCase {

    /** @return số bản ghi đã xử lý (hết hạn + xoá object) */
    int cleanup();

    void refreshUsage();
}
