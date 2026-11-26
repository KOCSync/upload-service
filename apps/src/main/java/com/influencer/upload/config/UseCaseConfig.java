package com.influencer.upload.config;

import com.influencer.upload.core.application.port.out.FileRepositoryPort;
import com.influencer.upload.core.application.port.out.MediaStoragePort;
import com.influencer.upload.core.application.port.out.TransactionRunner;
import com.influencer.upload.core.application.service.FileMaintenanceService;
import com.influencer.upload.core.application.service.UploadLimits;
import com.influencer.upload.core.application.service.UploadService;
import com.influencer.upload.core.application.service.UsageGuard;
import com.influencer.upload.core.domain.model.PurposeRule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Wiring application layer — service trong core không phụ thuộc Spring nên khai bean ở đây. */
@Configuration
public class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    UploadLimits uploadLimits(UploadProperties p) {
        return new UploadLimits(p.folderPrefix(), p.pendingTtl(), p.readyTtl(), p.perMinute(), p.perDay(),
                p.maxUnattached(), p.rejectLockout(), p.usageWarnPercent(), p.usageBlockPercent(), p.maxUrlTtl(),
                p.cleanupBatch());
    }

    @Bean
    Map<String, PurposeRule> purposeRules(UploadProperties p) {
        if (p.purposes() == null || p.purposes().isEmpty()) {
            throw new IllegalStateException("app.upload.purposes trống");
        }
        Map<String, PurposeRule> rules = new LinkedHashMap<>();
        p.purposes().forEach((name, v) -> rules.put(name, new PurposeRule(name, v.role(), Set.copyOf(v.formats()),
                v.maxBytes().toBytes(), v.resourceType(), v.folder(), v.requiresCampaign(),
                v.dailyBytes().toBytes())));
        return rules;
    }

    @Bean
    UsageGuard usageGuard(UploadLimits limits) {
        return new UsageGuard(limits.usageBlockPercent());
    }

    @Bean
    UploadService uploadService(Map<String, PurposeRule> purposeRules, UploadLimits limits, FileRepositoryPort files,
                                MediaStoragePort storage, TransactionRunner tx, Clock clock, UsageGuard usageGuard) {
        return new UploadService(purposeRules, limits, files, storage, tx, clock, usageGuard);
    }

    @Bean
    FileMaintenanceService fileMaintenanceService(FileRepositoryPort files, MediaStoragePort storage,
                                                  TransactionRunner tx, Clock clock, UploadLimits limits,
                                                  UsageGuard usageGuard) {
        return new FileMaintenanceService(files, storage, tx, clock, limits, usageGuard);
    }
}
