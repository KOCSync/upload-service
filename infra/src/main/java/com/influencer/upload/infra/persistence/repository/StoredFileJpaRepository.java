package com.influencer.upload.infra.persistence.repository;

import com.influencer.upload.core.domain.model.FileStatus;
import com.influencer.upload.infra.persistence.entity.StoredFileJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StoredFileJpaRepository extends JpaRepository<StoredFileJpaEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from StoredFileJpaEntity f where f.id = :id")
    Optional<StoredFileJpaEntity> findByIdForUpdate(@Param("id") UUID id);

    @Query("select count(f) from StoredFileJpaEntity f where f.ownerUserId = :owner and f.createdAt >= :since")
    long countCreatedSince(@Param("owner") UUID owner, @Param("since") Instant since);

    @Query("select coalesce(sum(f.declaredBytes), 0) from StoredFileJpaEntity f "
            + "where f.ownerUserId = :owner and f.purpose = :purpose and f.createdAt >= :since")
    long sumDeclaredBytesSince(@Param("owner") UUID owner, @Param("purpose") String purpose,
                               @Param("since") Instant since);

    @Query("select count(f) from StoredFileJpaEntity f "
            + "where f.ownerUserId = :owner and f.status = :status and f.updatedAt >= :since")
    long countByStatusSince(@Param("owner") UUID owner, @Param("status") FileStatus status,
                            @Param("since") Instant since);

    long countByOwnerUserIdAndStatusIn(UUID ownerUserId, Collection<FileStatus> statuses);

    @Query("select f from StoredFileJpaEntity f where f.ownerUserId = :owner and f.purpose = :purpose "
            + "and f.status in :statuses "
            + "and ((:campaignId is null and f.contextCampaignId is null) or f.contextCampaignId = :campaignId) "
            + "and ((:taskId is null and f.contextTaskId is null) or f.contextTaskId = :taskId) "
            + "order by f.createdAt desc")
    List<StoredFileJpaEntity> findUnattached(@Param("owner") UUID owner, @Param("purpose") String purpose,
                                             @Param("campaignId") UUID campaignId, @Param("taskId") UUID taskId,
                                             @Param("statuses") Collection<FileStatus> statuses);

    @Query("select f from StoredFileJpaEntity f where f.status = :status and f.expiresAt < :now order by f.expiresAt")
    List<StoredFileJpaEntity> findByStatusExpiredBefore(@Param("status") FileStatus status,
                                                        @Param("now") Instant now, Pageable page);

    @Query("select f from StoredFileJpaEntity f where f.status = :status and f.readyAt < :before order by f.readyAt")
    List<StoredFileJpaEntity> findByStatusReadyBefore(@Param("status") FileStatus status,
                                                      @Param("before") Instant before, Pageable page);

    @Query("select f from StoredFileJpaEntity f where f.status in :statuses and f.remoteDeletedAt is null "
            + "order by f.updatedAt")
    List<StoredFileJpaEntity> findAwaitingRemoteDelete(@Param("statuses") Collection<FileStatus> statuses,
                                                       Pageable page);
}
