package com.company.aireportbot.domain;

public record IncomingFile(String fileName, String downloadCode, String mediaId, String fileType, Long fileSize) {
    public IncomingFile {
        if ((fileType == null || fileType.isBlank()) && fileName != null && fileName.contains(".")) {
            fileType = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase();
        }
    }
}
