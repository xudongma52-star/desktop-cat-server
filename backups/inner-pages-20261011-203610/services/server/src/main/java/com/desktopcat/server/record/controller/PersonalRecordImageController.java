package com.desktopcat.server.record.controller;

import com.desktopcat.server.identity.application.CurrentUserService;
import com.desktopcat.server.record.dto.PersonalRecordImageDto;
import com.desktopcat.server.record.service.RecordImageStorageService;
import com.desktopcat.server.record.service.PersonalRecordService;
import java.security.Principal;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.FileSystemResource;
import com.desktopcat.server.web.PrivateImageResponses;
import org.springframework.web.context.request.WebRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** 配图上传与读取均按当前登录用户归属校验。 */
@RestController
@Profile("postgres")
@RequestMapping("/api/records/images")
public class PersonalRecordImageController {
    private final RecordImageStorageService storage;
    private final CurrentUserService users;
    private final PersonalRecordService records;

    public PersonalRecordImageController(RecordImageStorageService storage, CurrentUserService users,
            PersonalRecordService records) {
        this.storage = storage;
        this.users = users;
        this.records = records;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public PersonalRecordImageDto upload(@RequestPart(name = "file", required = false) MultipartFile file,
            Principal principal) {
        return storage.store(userId(principal), file);
    }

    @GetMapping("/{filename}")
    public ResponseEntity<FileSystemResource> content(@PathVariable String filename, Principal principal, WebRequest request)
            throws java.io.IOException {
        long userId = userId(principal);
        String key = "record-images/" + userId + "/" + filename;
        var path = storage.requireOwned(userId, key);
        records.requireReadableImage(userId, key);
        return PrivateImageResponses.content(path, java.nio.file.Files.size(path),
                MediaType.parseMediaType(storage.contentType(key)), Long.toString(userId), request);
    }

    private long userId(Principal principal) {
        return users.requireUserId(principal == null ? null : principal.getName());
    }
}
