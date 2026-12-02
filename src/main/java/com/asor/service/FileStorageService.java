package com.asor.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.asor.config.AppProperties;
import com.asor.exception.ApiException;

/** Stores event pictures on local disk and serves them from /uploads/**. */
@Service
public class FileStorageService {

    private static final String PREFIX = "/uploads/";

    private final Path root;
    private final String baseUrl;

    public FileStorageService(AppProperties props) throws IOException {
        this.root = Paths.get(props.storage().uploadDir()).toAbsolutePath().normalize();
        Files.createDirectories(root.resolve("events"));
        String url = props.publicBaseUrl();
        this.baseUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public Path root() {
        return root;
    }

    /** Returns the stored relative path, e.g. "/uploads/events/3f2a....jpg". */
    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("Image file is required");
        }
        String ext;
        try (InputStream in = file.getInputStream()) {
            ext = detectExtension(in.readNBytes(12));
        } catch (IOException e) {
            throw ApiException.badRequest("Could not read the uploaded file");
        }
        if (ext == null) {
            throw ApiException.badRequest("Only JPEG, PNG or WebP images are allowed");
        }
        String name = UUID.randomUUID() + "." + ext;
        Path target = root.resolve("events").resolve(name).normalize();
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("Could not store file", e);
        }
        return PREFIX + "events/" + name;
    }

    public void deleteQuietly(String storedPath) {
        if (storedPath == null || !storedPath.startsWith(PREFIX)) {
            return;
        }
        try {
            Path p = root.resolve(storedPath.substring(PREFIX.length())).normalize();
            if (p.startsWith(root)) { // never delete outside the upload dir
                Files.deleteIfExists(p);
            }
        } catch (IOException ignored) {
            // best effort
        }
    }

    /** Turns a stored relative path into an absolute URL the Angular app can load. */
    public String publicUrl(String stored) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        return stored.startsWith(PREFIX) ? baseUrl + stored : stored;
    }

    /** Detects the real type from the file's magic bytes instead of trusting the client's content-type. */
    private static String detectExtension(byte[] h) {
        if (h.length >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (h.length >= 8 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') {
            return "png";
        }
        if (h.length >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') {
            return "webp";
        }
        return null;
    }
}
