package com.desktopcat.server.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

/**
 * 单后端实例的可丢弃内容缓存。登录态仍由原有 Redis 连接和权限链路处理。
 * 访客始终实时查询公开性；进程随机代次避免重启或 Redis 恢复后复活旧缓存。
 */
@Component
@Profile("postgres")
public class ContentReadCache {
    private static final Logger log = LoggerFactory.getLogger(ContentReadCache.class);
    private static final int STRIPES = 128;
    private static final int MAX_CACHE_BYTES = 1024 * 1024;
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final LettuceConnectionFactory ownedFactory;
    private final ReentrantReadWriteLock[] guards = new ReentrantReadWriteLock[STRIPES];
    private final Object[] flights = new Object[STRIPES];
    private final AtomicLongArray generations = new AtomicLongArray(STRIPES);
    private volatile String epoch = UUID.randomUUID().toString();
    private volatile long bypassUntil;

    @Autowired
    public ContentReadCache(RedisProperties properties, ObjectMapper mapper) {
        var server = new RedisStandaloneConfiguration(properties.getHost(), properties.getPort());
        server.setDatabase(properties.getDatabase());
        server.setUsername(properties.getUsername());
        server.setPassword(properties.getPassword());
        var client = LettuceClientConfiguration.builder()
                .commandTimeout(Duration.ofMillis(150))
                .shutdownTimeout(Duration.ofMillis(100))
                .clientOptions(ClientOptions.builder().socketOptions(SocketOptions.builder()
                        .connectTimeout(Duration.ofMillis(150)).build()).build());
        if (properties.getSsl().isEnabled()) client.useSsl();
        // 不注册第二个 RedisConnectionFactory Bean，避免替换 Spring Session/知识记忆连接。
        ownedFactory = new LettuceConnectionFactory(server, client.build());
        ownedFactory.afterPropertiesSet();
        ownedFactory.start();
        redis = new StringRedisTemplate(ownedFactory);
        this.mapper = mapper;
        initializeGuards();
    }

    public ContentReadCache(StringRedisTemplate redis, ObjectMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
        ownedFactory = null;
        initializeGuards();
    }

    private void initializeGuards() {
        for (int i = 0; i < STRIPES; i++) {
            guards[i] = new ReentrantReadWriteLock(true);
            flights[i] = new Object();
        }
    }

    public <T> T read(long userId, String query, Duration ttl, Class<T> type, Supplier<T> loader) {
        return read(userId, query, ttl, mapper.constructType(type), loader);
    }

    public <T> T read(long userId, String query, Duration ttl, TypeReference<T> type, Supplier<T> loader) {
        return read(userId, query, ttl, mapper.constructType(type), loader);
    }

    private <T> T read(long userId, String query, Duration ttl, JavaType type, Supplier<T> loader) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean owner = authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream().anyMatch(a -> "ROLE_USER".equals(a.getAuthority()))
                && authentication.getAuthorities().stream().noneMatch(a -> "ROLE_READ_ONLY".equals(a.getAuthority()));
        if (!owner || System.nanoTime() < bypassUntil) return loader.get();
        int stripe = Math.floorMod(Long.hashCode(userId), STRIPES);
        var lock = guards[stripe].readLock();
        lock.lock();
        try {
            String key = "desktop-cat:content:v1:" + epoch + ":" + generations.get(stripe)
                    + ":" + userId + ":OWNER:" + query;
            // 同一键只回源一次；有界条带锁避免按恶意 ID 创建无限锁对象。
            synchronized (flights[Math.floorMod(key.hashCode(), STRIPES)]) {
                String cached;
                try {
                    cached = redis.opsForValue().get(key);
                } catch (RuntimeException exception) {
                    unavailable(exception);
                    return loader.get();
                }
                if (cached != null) {
                    try {
                        if (cached.startsWith("N")) {
                            String reason = mapper.readValue(cached.substring(1), String.class);
                            throw new ResponseStatusException(HttpStatus.NOT_FOUND, reason);
                        }
                        if (!cached.startsWith("D")) throw new IllegalArgumentException("Invalid content cache entry");
                        return mapper.readValue(cached.substring(1), type);
                    } catch (ResponseStatusException exception) {
                        throw exception;
                    } catch (Exception exception) {
                        unavailable(exception);
                        return loader.get();
                    }
                }
                T result;
                try {
                    result = loader.get();
                } catch (ResponseStatusException exception) {
                    // 仅缓存确认的不存在；权限错误、超时和数据库故障绝不记作空值。
                    if (exception.getStatusCode() == HttpStatus.NOT_FOUND) {
                        store(key, "N", exception.getReason(), Duration.ofSeconds(15));
                    }
                    throw exception;
                }
                store(key, "D", result, ttl);
                return result;
            }
        } finally {
            lock.unlock();
        }
    }

    private void store(String key, String prefix, Object value, Duration ttl) {
        try {
            String json = prefix + mapper.writeValueAsString(value);
            // 只跳过超大值的缓存，不限制文章业务大小，也不改变读取结果。
            if (json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_CACHE_BYTES) return;
            long seconds = Math.max(1, ttl.toSeconds());
            long jitter = ThreadLocalRandom.current().nextLong(Math.max(1, seconds / 5));
            redis.opsForValue().set(key, json, Duration.ofSeconds(seconds + jitter));
        } catch (Exception exception) {
            unavailable(exception);
        }
    }

    public void invalidateAfterCommit(long userId) {
        Runnable invalidate = () -> {
            int stripe = Math.floorMod(Long.hashCode(userId), STRIPES);
            var lock = guards[stripe].writeLock();
            lock.lock();
            try {
                // 等旧回源完成再切代次；旧键仅按 TTL 回收，不需要 KEYS/SCAN 或清空 Redis。
                generations.incrementAndGet(stripe);
                log.debug("event=content_cache_invalidated userId={}", userId);
            } finally {
                lock.unlock();
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { invalidate.run(); }
            });
        } else {
            invalidate.run();
        }
    }

    private synchronized void unavailable(Exception exception) {
        if (System.nanoTime() >= bypassUntil) {
            log.warn("event=content_cache_unavailable exception={}", exception.getClass().getSimpleName());
        }
        epoch = UUID.randomUUID().toString();
        bypassUntil = System.nanoTime() + Duration.ofSeconds(5).toNanos();
    }

    @PreDestroy
    public void close() {
        if (ownedFactory != null) ownedFactory.destroy();
    }
}
