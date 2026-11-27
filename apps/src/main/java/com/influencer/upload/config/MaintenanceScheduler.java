package com.influencer.upload.config;

import com.influencer.upload.core.application.port.in.FileMaintenanceUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Job định kỳ (1 replica là đủ; chạy song song nhiều replica vẫn an toàn nhờ khoá dòng + kiểm lại trạng thái).
 * Tắt bằng UPLOAD_JOBS_ENABLED=false.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.upload.jobs-enabled", havingValue = "true", matchIfMissing = true)
public class MaintenanceScheduler {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceScheduler.class);

    private final FileMaintenanceUseCase maintenance;

    public MaintenanceScheduler(FileMaintenanceUseCase maintenance) {
        this.maintenance = maintenance;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "${app.upload.cleanup-interval:PT15M}")
    public void cleanup() {
        try {
            int done = maintenance.cleanup();
            if (done > 0) {
                log.info("Dọn file: {} bản ghi", done);
            }
        } catch (RuntimeException e) {
            log.warn("Dọn file lỗi: {}", e.getMessage());
        }
    }

    @Scheduled(initialDelayString = "PT30S", fixedDelayString = "${app.upload.usage-interval:PT1H}")
    public void usage() {
        try {
            maintenance.refreshUsage();
        } catch (RuntimeException e) {
            log.warn("Đọc mức dùng Cloudinary lỗi: {}", e.getMessage());
        }
    }
}
