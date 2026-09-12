package com.company.aireportbot.repository;
import com.company.aireportbot.entity.AttachmentDraft;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface AttachmentDraftRepository extends JpaRepository<AttachmentDraft, Long> {
    List<AttachmentDraft> findByUserIdAndFilingIdIsNullOrderByIdAsc(String userId);
    List<AttachmentDraft> findByFilingIdOrderByIdAsc(Long filingId);
    void deleteByUserIdAndFilingIdIsNull(String userId);
}
