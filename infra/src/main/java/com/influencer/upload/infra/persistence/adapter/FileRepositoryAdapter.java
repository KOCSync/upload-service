package com.influencer.upload.infra.persistence.adapter;

import com.influencer.upload.core.application.port.out.FileRepositoryPort;
import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.core.domain.model.StoredFile;
import com.influencer.upload.infra.persistence.entity.StoredFileJpaEntity;
import com.influencer.upload.infra.persistence.repository.StoredFileJpaRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Component
public class FileRepositoryAdapter implements FileRepositoryPort {

    private static final Set<FileStatus> UNATTACHED = EnumSet.of(FileStatus.PENDING, FileStatus.READY);
    private static final Set<FileStatus> TERMINAL =
            EnumSet.of(FileStatus.REJECTED, FileStatus.EXPIRED, FileStatus.DELETED);

    private final StoredFileJpaRepository repository;

    public FileRepositoryAdapter(StoredFileJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public StoredFile save(StoredFile file) {
        return repository.save(StoredFileJpaEntity.from(file)).toDomain();
    }

    @Override
    public Optional<StoredFile> findById(UUID id) {
        return repository.findById(id).map(StoredFileJpaEntity::toDomain);
    }

    @Override
    public Optional<StoredFile> findByIdForUpdate(UUID id) {
        return repository.findByIdForUpdate(id).map(StoredFileJpaEntity::toDomain);
    }

    @Override
    public long countCreatedSince(UUID ownerUserId, Instant since) {
        return repository.countCreatedSince(ownerUserId, since);
    }

    @Override
    public long sumDeclaredBytesSince(UUID ownerUserId, String purpose, Instant since) {
        return repository.sumDeclaredBytesSince(ownerUserId, purpose, since);
    }

    @Override
    public long countByStatusSince(UUID ownerUserId, FileStatus status, Instant since) {
        return repository.countByStatusSince(ownerUserId, status, since);
    }

    @Override
    public long countUnattached(UUID ownerUserId) {
        return repository.countByOwnerUserIdAndStatusIn(ownerUserId, UNATTACHED);
    }

    @Override
    public List<StoredFile> findUnattached(UUID ownerUserId, String purpose, UUID campaignId, UUID taskId) {
        return repository.findUnattached(ownerUserId, purpose, campaignId, taskId, UNATTACHED).stream()
                .map(StoredFileJpaEntity::toDomain).toList();
    }

    @Override
    public List<StoredFile> findPendingExpiredBefore(Instant now, int limit) {
        return repository.findByStatusExpiredBefore(FileStatus.PENDING, now, PageRequest.of(0, limit)).stream()
                .map(StoredFileJpaEntity::toDomain).toList();
    }

    @Override
    public List<StoredFile> findReadyBefore(Instant readyBefore, int limit) {
        return repository.findByStatusReadyBefore(FileStatus.READY, readyBefore, PageRequest.of(0, limit)).stream()
                .map(StoredFileJpaEntity::toDomain).toList();
    }

    @Override
    public List<StoredFile> findAwaitingRemoteDelete(int limit) {
        return repository.findAwaitingRemoteDelete(TERMINAL, PageRequest.of(0, limit)).stream()
                .map(StoredFileJpaEntity::toDomain).toList();
    }
}
