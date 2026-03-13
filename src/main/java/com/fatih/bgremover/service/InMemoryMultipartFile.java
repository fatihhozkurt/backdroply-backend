package com.fatih.bgremover.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.web.multipart.MultipartFile;

final class InMemoryMultipartFile implements MultipartFile {
    private final String name;
    private final String originalFilename;
    private final String contentType;
    private final byte[] bytes;

    InMemoryMultipartFile(String name, String originalFilename, String contentType, byte[] bytes) {
        this.name = name == null || name.isBlank() ? "file" : name;
        this.originalFilename = originalFilename == null || originalFilename.isBlank() ? "upload.bin" : originalFilename;
        this.contentType = contentType == null || contentType.isBlank() ? "application/octet-stream" : contentType;
        this.bytes = bytes == null ? new byte[0] : bytes;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String getOriginalFilename() {
        return originalFilename;
    }

    @Override
    public String getContentType() {
        return contentType;
    }

    @Override
    public boolean isEmpty() {
        return bytes.length == 0;
    }

    @Override
    public long getSize() {
        return bytes.length;
    }

    @Override
    public byte[] getBytes() {
        return bytes.clone();
    }

    @Override
    public InputStream getInputStream() {
        return new ByteArrayInputStream(bytes);
    }

    @Override
    public void transferTo(java.io.File dest) throws IOException, IllegalStateException {
        try (var out = new java.io.FileOutputStream(dest)) {
            out.write(bytes);
        }
    }
}
