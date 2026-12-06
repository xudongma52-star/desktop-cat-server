package com.desktopcat.server.knowledge.service;

import com.desktopcat.server.events.RecordKnowledgeChangedEvent;
import com.desktopcat.server.knowledge.client.RagServiceClient;
import com.desktopcat.server.knowledge.dto.RagIndexRequestDto;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** 提交成功后仅通知内部服务排队，模型调用在 Python 后台执行。 */
@Component
@Profile("postgres")
public class KnowledgeIndexListener {
    private final RagServiceClient ragServiceClient;

    public KnowledgeIndexListener(RagServiceClient ragServiceClient) {
        this.ragServiceClient = ragServiceClient;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void indexAfterCommit(RecordKnowledgeChangedEvent event) {
        ragServiceClient.index(new RagIndexRequestDto(event.userId(), List.of(event.recordId())));
    }
}
