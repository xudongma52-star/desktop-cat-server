package com.desktopcat.server.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.DigestUtils;
import org.springframework.web.context.request.WebRequest;

/** 只能在当前用户和文件读取权限均已校验之后调用，304 同样不能绕过权限。 */
public final class PrivateImageResponses {
    private PrivateImageResponses() { }

    public static ResponseEntity<FileSystemResource> content(Path path, long length, MediaType mediaType,
            String identity, WebRequest request) throws IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean readOnly = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_READ_ONLY".equals(a.getAuthority()));
        long modified = Files.getLastModifiedTime(path).toMillis();
        // 上传文件使用唯一文件名且不原地覆盖；摘要只作 HTTP 校验标识，不承担安全签名职责。
        String etag = "\"" + DigestUtils.md5DigestAsHex((identity + ":" + readOnly + ":"
                + path.getFileName() + ":" + length + ":" + modified).getBytes(StandardCharsets.UTF_8)) + "\"";
        var cacheControl = CacheControl.noCache().cachePrivate();
        if (request.checkNotModified(etag)) {
            return ResponseEntity.status(304).cacheControl(cacheControl).eTag(etag)
                    .header("X-Content-Type-Options", "nosniff").build();
        }
        return ResponseEntity.ok().contentType(mediaType).contentLength(length)
                .cacheControl(cacheControl).eTag(etag).lastModified(modified)
                .header("X-Content-Type-Options", "nosniff").body(new FileSystemResource(path));
    }
}
