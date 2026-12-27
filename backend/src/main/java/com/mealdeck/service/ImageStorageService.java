package com.mealdeck.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Stores vendor-uploaded menu photos locally. Docker mounts this directory
 * as a named volume, so photos survive container rebuilds and restarts. */
@Service
public class ImageStorageService {
    private static final long MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private final Path uploadDirectory;

    public ImageStorageService(@Value("${mealdeck.upload-dir:uploads}") String uploadDirectory) {
        this.uploadDirectory = Path.of(uploadDirectory).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.uploadDirectory);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not create image upload directory", exception);
        }
    }

    public String store(MultipartFile image) {
        if (image == null || image.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an image to upload");
        String extension = image.getSize() > MAX_IMAGE_BYTES ? null : extensionOf(image);
        if (extension == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a JPEG, PNG, or WebP image smaller than 5 MB");
        }
        String filename = UUID.randomUUID() + extension;
        try {
            Files.copy(image.getInputStream(), uploadDirectory.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not save the image");
        }
        return "/uploads/" + filename;
    }

    /** Judged by the file's first bytes, since the type and name the browser
     * sends can say anything. Null for anything but the three we take. */
    private static String extensionOf(MultipartFile image) {
        byte[] start;
        try (InputStream in = image.getInputStream()) {
            start = in.readNBytes(12);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not read the image");
        }
        String bytes = new String(start, StandardCharsets.ISO_8859_1);
        if (bytes.startsWith("\u00FF\u00D8\u00FF")) return ".jpg";
        if (bytes.startsWith("\u0089PNG\r\n\u001A\n")) return ".png";
        if (bytes.startsWith("RIFF") && bytes.startsWith("WEBP", 8)) return ".webp";
        return null;
    }

    public void delete(String imageUrl) {
        if (imageUrl == null || !imageUrl.startsWith("/uploads/")) return;
        try {
            Files.deleteIfExists(uploadDirectory.resolve(imageUrl.substring("/uploads/".length())).normalize());
        } catch (IOException ignored) {
            // The new upload is already safe; an old orphan can be cleaned later.
        }
    }
}
