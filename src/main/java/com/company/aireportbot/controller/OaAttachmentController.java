package com.company.aireportbot.controller;

import com.company.aireportbot.entity.AttachmentDraft;
import com.company.aireportbot.entity.ConversationSession;
import com.company.aireportbot.repository.AttachmentDraftRepository;
import com.company.aireportbot.repository.ConversationSessionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@RestController
@RequestMapping("/oa")
public class OaAttachmentController {
    private final ConversationSessionRepository sessionRepository;
    private final AttachmentDraftRepository attachmentRepository;

    public OaAttachmentController(ConversationSessionRepository sessionRepository,
                                  AttachmentDraftRepository attachmentRepository) {
        this.sessionRepository = sessionRepository;
        this.attachmentRepository = attachmentRepository;
    }

    @PostMapping("/attachments")
    @Transactional
    public AttachmentResponse save(@RequestBody AttachmentRequest request) {
        if (request == null || !hasText(request.draftId()) || !hasText(request.spaceId())
                || !hasText(request.fileId()) || !hasText(request.fileName())
                || request.fileName().length() > 500
                || (request.fileSize() != null && request.fileSize() < 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Incomplete attachment metadata");
        }
        ConversationSession session = sessionRepository.findByDraftId(request.draftId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Draft not found"));
        if (session.getState() != com.company.aireportbot.domain.ConversationState.WAITING_OA_ATTACHMENTS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Draft is not waiting for attachments");
        }
        AttachmentDraft draft = findDraft(session.getUserId(), request)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Original robot attachment not found; send the file to the bot first"));
        draft.applyOaFile(request.spaceId(), request.fileId(), request.fileName(), request.fileSize(), request.fileType());
        return AttachmentResponse.from(attachmentRepository.save(draft));
    }

    @GetMapping("/attachments/{draftId}")
    public List<AttachmentResponse> list(@PathVariable String draftId) {
        return sessionRepository.findByDraftId(draftId)
                .map(session -> attachmentRepository.findByUserIdAndFilingIdIsNullOrderByIdAsc(session.getUserId()).stream()
                        .map(AttachmentResponse::from).toList())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Draft not found"));
    }

    private java.util.Optional<AttachmentDraft> findDraft(String userId, AttachmentRequest request) {
        if (request.attachmentId() != null) {
            return attachmentRepository.findById(request.attachmentId())
                    .filter(value -> userId.equals(value.getUserId())
                            && value.getFilingId() == null
                            && "RECEIVED".equals(value.getStatus()));
        }
        List<AttachmentDraft> matches = attachmentRepository.findByUserIdAndFilingIdIsNullOrderByIdAsc(userId)
                .stream()
                .filter(value -> "RECEIVED".equals(value.getStatus())
                        && request.fileName().equals(value.getFileName()))
                .toList();
        return matches.size() == 1 ? java.util.Optional.of(matches.getFirst()) : java.util.Optional.empty();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    public record AttachmentRequest(String draftId, Long attachmentId, String spaceId, String fileId, String fileName,
                                    Long fileSize, String fileType) {}
    public record AttachmentResponse(Long id, String fileName, Long fileSize, String fileType,
                                     String spaceId, String fileId, String status) {
        static AttachmentResponse from(AttachmentDraft value) {
            return new AttachmentResponse(value.getId(), value.getFileName(), value.getFileSize(),
                    value.getFileType(), value.getSpaceId(), value.getOaFileId(), value.getStatus());
        }
    }
}
