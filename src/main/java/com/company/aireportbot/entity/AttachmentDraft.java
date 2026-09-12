package com.company.aireportbot.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "attachment_draft")
public class AttachmentDraft {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false, length = 128) private String userId;
    @Column(name = "filing_id") private Long filingId;
    @Column(name = "file_name", nullable = false, length = 500) private String fileName;
    @Column(name = "download_code", length = 500) private String downloadCode;
    @Column(name = "media_id", length = 500) private String mediaId;
    @Column(name = "file_type", length = 200) private String fileType;
    @Column(name = "file_size") private Long fileSize;
    @Column(name = "oa_file_id", length = 500) private String oaFileId;
    @Column(name = "space_id", length = 500) private String spaceId;
    @Column(nullable = false, length = 30) private String status;
    @Column(name = "error_message", length = 1000) private String errorMessage;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    protected AttachmentDraft() {}
    public AttachmentDraft(String userId, String fileName, String downloadCode, String mediaId, String fileType, Long fileSize) {
        this.userId = userId; this.fileName = fileName; this.downloadCode = downloadCode; this.mediaId = mediaId;
        this.fileType = fileType; this.fileSize = fileSize; this.status = "RECEIVED"; this.createdAt = LocalDateTime.now();
    }
    public void attachToFiling(Long filingId) { this.filingId = filingId; }
    public void markUploaded(String oaFileId) { this.oaFileId = oaFileId; this.status = "UPLOADED"; this.errorMessage = null; }
    public void markFailed(String message) { this.status = "FAILED"; this.errorMessage = message; }
    public void applyOaFile(String spaceId, String fileId, String fileName, Long fileSize, String fileType) {
        this.spaceId = spaceId; this.oaFileId = fileId; this.fileName = fileName;
        this.fileSize = fileSize; this.fileType = fileType; this.status = "UPLOADED"; this.errorMessage = null;
    }
    public Long getId() { return id; }
    public String getUserId() { return userId; }
    public Long getFilingId() { return filingId; }
    public String getFileName() { return fileName; }
    public String getDownloadCode() { return downloadCode; }
    public String getMediaId() { return mediaId; }
    public String getFileType() { return fileType; }
    public Long getFileSize() { return fileSize; }
    public String getOaFileId() { return oaFileId; }
    public String getSpaceId() { return spaceId; }
    public String getStatus() { return status; }
    public String getErrorMessage() { return errorMessage; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
