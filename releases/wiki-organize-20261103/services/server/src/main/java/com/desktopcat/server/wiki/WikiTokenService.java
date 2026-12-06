package com.desktopcat.server.wiki;

import com.desktopcat.server.wiki.WikiModels.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("postgres")
public class WikiTokenService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final WikiTokenDao dao;

    public WikiTokenService(WikiTokenDao dao) { this.dao = dao; }

    public List<TokenRow> list(long userId) { return dao.list(userId); }

    public IssuedToken create(long userId, CreateToken request) {
        if (request == null || request.name() == null || request.name().isBlank() || request.name().length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写不超过 80 个字符的凭证名称。");
        }
        String project = WikiService.project(request.project());
        boolean libraryWide = Boolean.TRUE.equals(request.libraryWide());
        boolean writable = Boolean.TRUE.equals(request.writable());
        if (writable && !libraryWide) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "写入凭证必须选择原知识库范围。");
        int days = request.days() == null ? 90 : request.days();
        if (days < 1 || days > 365) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "凭证有效期为 1 至 365 天。");
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = "wki_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        Instant expiry = now.plus(Duration.ofDays(days));
        String prefix = token.substring(0, 12);
        dao.insert(id, userId, request.name().trim(), project, digest(token), prefix, expiry, libraryWide, writable);
        return new IssuedToken(token, new TokenRow(id, request.name().trim(), project, prefix, now, expiry, null, libraryWide, writable));
    }

    public Access authenticate(String token) {
        if (token == null || !token.matches("wki_[A-Za-z0-9_-]{43}")) throw unauthorized();
        var access = dao.authenticate(digest(token));
        if (access == null) throw unauthorized();
        return access;
    }

    public void revoke(long userId, String id) {
        try { UUID.fromString(id); }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "凭证编号无效。", exception);
        }
        if (dao.revoke(userId, id) == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "凭证不存在或已撤销。");
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wiki 凭证无效、已过期或已撤销。");
    }
}
