package com.morningstar.events.service;

import com.morningstar.events.config.AppProperties;
import com.morningstar.events.web.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FileStorageService {
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private final Path dir;

    public FileStorageService(AppProperties props) throws IOException {
        this.dir = Paths.get(props.uploadDir()).toAbsolutePath().normalize();
        Files.createDirectories(dir);
    }

    /** Accepte uniquement PNG / JPEG / WEBP, détectés par leur signature (pas par l'extension ni le Content-Type). */
    public String storeImage(MultipartFile file) {
        if (file == null || file.isEmpty()) throw ApiException.badRequest("Fichier vide");
        if (file.getSize() > MAX_BYTES) throw ApiException.badRequest("Fichier trop volumineux (5 Mo max)");
        try {
            byte[] head = new byte[12];
            try (InputStream in = file.getInputStream()) {
                if (in.readNBytes(head, 0, 12) < 12) throw ApiException.badRequest("Image invalide");
            }
            String ext = detectExtension(head);
            if (ext == null) throw ApiException.badRequest("Format non supporté (PNG, JPEG ou WEBP uniquement)");
            String name = UUID.randomUUID() + "." + ext;
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, dir.resolve(name));
            }
            return "/uploads/" + name;
        } catch (IOException e) {
            throw new ApiException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR, "Échec de l'enregistrement du fichier");
        }
    }

    private static String detectExtension(byte[] h) {
        if ((h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return "png";
        if ((h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) return "jpg";
        if (h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F' && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') return "webp";
        return null;
    }
}
