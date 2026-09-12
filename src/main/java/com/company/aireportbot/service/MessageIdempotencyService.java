package com.company.aireportbot.service;

import com.company.aireportbot.entity.ProcessedMessage;
import com.company.aireportbot.repository.ProcessedMessageRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class MessageIdempotencyService {

    private final ProcessedMessageRepository repository;

    public MessageIdempotencyService(ProcessedMessageRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean claim(String messageId, String userId) {
        if (!StringUtils.hasText(messageId)) {
            return true;
        }
        try {
            repository.saveAndFlush(ProcessedMessage.of(messageId.trim(), userId));
            return true;
        } catch (DataIntegrityViolationException ex) {
            return false;
        }
    }
}
