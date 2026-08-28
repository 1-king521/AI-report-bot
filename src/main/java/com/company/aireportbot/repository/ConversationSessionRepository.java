package com.company.aireportbot.repository;

import com.company.aireportbot.entity.ConversationSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ConversationSessionRepository extends JpaRepository<ConversationSession, Long> {
    Optional<ConversationSession> findByUserId(String userId);
    Optional<ConversationSession> findByDraftId(String draftId);
}
