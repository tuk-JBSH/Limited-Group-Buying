package com.groupbuying.domain.groupbuying;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

@Component
public class GroupBuyingCountCache {
    private enum CacheKey{ ALL, UPCOMING, ONGOING, SOLD_OUT, ENDED; }
    private record CacheEntry(long count, LocalDateTime expiredAt) {
        boolean isValid(LocalDateTime now) {
            return now.isBefore(expiredAt);
        }
    }
    private final long ttlMs;
    public GroupBuyingCountCache(@Value("${groupbuying.list.count-ttl-ms:5000}") long ttlMs) {
        this.ttlMs = ttlMs;
    }

    private final ConcurrentHashMap<CacheKey, CacheEntry> cache = new ConcurrentHashMap<>();

    public long count(GroupBuyingStatus status, LocalDateTime now, LongSupplier loader) {
        CacheKey key = (status == null) ? CacheKey.ALL : CacheKey.valueOf(status.name());
        CacheEntry current = cache.get(key);

        if (current != null && current.isValid(now)){
            return current.count();
        }

        CacheEntry updated = cache.compute(key, (k, e)->{
            if(e != null && e.isValid(now)){
                return e;
            }
            long currentCount = loader.getAsLong();
            return new CacheEntry(currentCount, now.plus(ttlMs, ChronoUnit.MILLIS));
        });

        return updated.count();
    }
}