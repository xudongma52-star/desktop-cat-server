package com.desktopcat.server.wiki;

import com.desktopcat.server.events.RecordKnowledgeChangedEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Every authorized knowledge article joins the same Wiki catalog in its write transaction. */
@Component
@Profile("postgres")
public class WikiCatalogListener {
    private final WikiDao dao;
    public WikiCatalogListener(WikiDao dao) { this.dao = dao; }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void enroll(RecordKnowledgeChangedEvent event) {
        dao.enrollKnowledgeRecord(event.userId(), event.recordId());
    }
}
