package com.morningstar.events.web;

import com.morningstar.events.dto.Dtos.FileResponse;
import com.morningstar.events.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
public class FileController {
    private final FileStorageService storage;

    /** Affiches, logos, illustrations et croquis de billets (PNG / JPEG / WEBP, 5 Mo max). */
    @PostMapping(value = "/api/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public FileResponse upload(@RequestPart("file") MultipartFile file) {
        return new FileResponse(storage.storeImage(file));
    }
}
