package com.company.aireportbot.repository;

import com.company.aireportbot.entity.ConversationSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.time.LocalDateTime;

public interface ConversationSessionRepository extends JpaRepository<ConversationSession, Long> {
    Optional<ConversationSession> findByUserId(String userId);
    Optional<ConversationSession> findByDraftId(String draftId);
    java.util.List<ConversationSession> findByUpdatedAtBefore(LocalDateTime cutoff);
}
