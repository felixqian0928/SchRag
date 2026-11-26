package com.campus.media.storage;

import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;

public interface FileStorageService {

    record StoredFile(String relativePath, String originalName, long size, String contentType, String fileType) {
    }

    StoredFile store(MultipartFile file);

    InputStream open(String relativePath);

    void delete(String relativePath);

    String resolveAbsolutePath(String relativePath);
}
