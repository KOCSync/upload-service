package com.influencer.upload.event;

import com.influencer.upload.core.application.port.in.AttachCommand;
import com.influencer.upload.core.application.port.in.InternalFileUseCase;
import com.influencer.upload.core.application.port.in.ReplaceCommand;
import com.influencer.upload.core.application.port.in.SignedUrl;
import com.influencer.upload.core.domain.exception.FileNotFoundException;
import com.influencer.upload.core.domain.exception.OperationNotPermittedException;
import com.influencer.upload.core.domain.model.StoredFile;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileReplacedListenerTest {

    private static final UUID OLD = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID NEW = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID ENTITY = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000d1");

    private final FakeFiles files = new FakeFiles();
    private final FileReplacedListener listener = new FileReplacedListener(files);

    private static String event(String type) {
        return """
                {"eventId":"11111111-1111-1111-1111-111111111111","eventType":"%s","producer":"business-service",
                 "oldFileId":"%s","newFileId":"%s","entityType":"certificate","entityId":"%s",
                 "ownerUserId":"%s","occurredAt":"2026-11-29T03:00:00Z","extra":1}
                """.formatted(type, OLD, NEW, ENTITY, OWNER);
    }

    @Test
    void validEventCallsReplace() {
        listener.onMessage(event("FILE_REPLACED"));

        assertThat(files.calls).containsExactly(new ReplaceCommand(OLD, NEW, "certificate", ENTITY, OWNER));
        assertThat(files.callers).containsExactly("business-service");
    }

    @Test
    void badPayloadAndOtherTypeAreSkipped() {
        listener.onMessage("not json");
        listener.onMessage(event("SOMETHING_ELSE"));

        assertThat(files.calls).isEmpty();
    }

    @Test
    void invalidEventIsSkippedNotRetried() {
        files.failWith = new OperationNotPermittedException("File cũ không thuộc bản ghi này");
        listener.onMessage(event("FILE_REPLACED"));

        files.failWith = new FileNotFoundException();
        listener.onMessage(event("FILE_REPLACED"));

        files.failWith = new IllegalArgumentException("thiếu trường");
        listener.onMessage(event("FILE_REPLACED"));

        assertThat(files.calls).hasSize(3);
    }

    @Test
    void transientErrorIsRethrownForRetry() {
        files.failWith = new IllegalStateException("DB down");

        assertThatThrownBy(() -> listener.onMessage(event("FILE_REPLACED")))
                .isInstanceOf(IllegalStateException.class);
    }

    private static final class FakeFiles implements InternalFileUseCase {
        final List<ReplaceCommand> calls = new ArrayList<>();
        final List<String> callers = new ArrayList<>();
        RuntimeException failWith;

        @Override
        public boolean replace(ReplaceCommand command, String caller) {
            calls.add(command);
            callers.add(caller);
            if (failWith != null) {
                throw failWith;
            }
            return true;
        }

        @Override public StoredFile attach(UUID fileId, AttachCommand command, String caller) { throw new UnsupportedOperationException(); }
        @Override public StoredFile get(UUID fileId) { throw new UnsupportedOperationException(); }
        @Override public SignedUrl signedUrl(UUID fileId, Duration ttl, boolean attachment) { throw new UnsupportedOperationException(); }
        @Override public void delete(UUID fileId, String caller) { throw new UnsupportedOperationException(); }
    }
}
