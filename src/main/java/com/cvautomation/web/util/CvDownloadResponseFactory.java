package com.cvautomation.web.util;

import com.cvautomation.web.model.CandidateCV;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

public final class CvDownloadResponseFactory {

    private CvDownloadResponseFactory() {
    }

    public static ResponseEntity<ByteArrayResource> attachment(CandidateCV candidate) {
        ByteArrayResource resource = new ByteArrayResource(
                candidate.getCvFile() == null ? new byte[0] : candidate.getCvFile());
        return ResponseEntity.ok()
                .contentType(mediaTypeFor(candidate.getFileName()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(candidate.getFileName() == null ? "candidate-cv" : candidate.getFileName())
                        .build()
                        .toString())
                .body(resource);
    }

    private static MediaType mediaTypeFor(String fileName) {
        if (fileName == null) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".pdf")) {
            return MediaType.APPLICATION_PDF;
        }
        if (lower.endsWith(".docx")) {
            return MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        }
        if (lower.endsWith(".doc")) {
            return MediaType.parseMediaType("application/msword");
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }
}
