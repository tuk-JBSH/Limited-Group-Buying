package com.groupbuying.domain.groupbuying;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class GroupBuyingCountCacheTest {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 11, 15, 12, 0, 0);

    /** 호출 횟수를 세고, 호출 때마다 다른 값을 돌려주는 loader. */
    private static class CountingLoader {
        final AtomicInteger calls = new AtomicInteger();
        final long base;

        CountingLoader(long base) {
            this.base = base;
        }

        long load() {
            return base + calls.incrementAndGet();
        }
    }

    @Test
    @DisplayName("TTL 안에서는 loader를 다시 부르지 않고 처음 값을 돌려준다")
    void withinTtl_reusesCachedValue() {
        GroupBuyingCountCache cache = new GroupBuyingCountCache(5000);
        CountingLoader loader = new CountingLoader(100);

        long first = cache.count(GroupBuyingStatus.ENDED, T0, loader::load);
        long second = cache.count(GroupBuyingStatus.ENDED, T0.plusSeconds(4), loader::load);

        assertThat(first).isEqualTo(101);
        assertThat(second).isEqualTo(101);
        assertThat(loader.calls.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("TTL이 지나면 loader를 다시 불러 새 값으로 바뀐다")
    void afterTtl_reloads() {
        GroupBuyingCountCache cache = new GroupBuyingCountCache(5000);
        CountingLoader loader = new CountingLoader(100);

        cache.count(GroupBuyingStatus.ENDED, T0, loader::load);
        long after = cache.count(GroupBuyingStatus.ENDED, T0.plusSeconds(5), loader::load);

        assertThat(after).isEqualTo(102);
        assertThat(loader.calls.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("만료 직전(TTL-1ms)에는 재사용, 정확히 TTL 시각에는 재조회한다")
    void ttlBoundary() {
        GroupBuyingCountCache cache = new GroupBuyingCountCache(5000);
        CountingLoader loader = new CountingLoader(0);

        cache.count(GroupBuyingStatus.ONGOING, T0, loader::load);
        cache.count(GroupBuyingStatus.ONGOING, T0.plusNanos(4_999_000_000L), loader::load);
        assertThat(loader.calls.get()).isEqualTo(1);

        cache.count(GroupBuyingStatus.ONGOING, T0.plusSeconds(5), loader::load);
        assertThat(loader.calls.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("GroupBuyingStatus의 모든 값이 캐시 키로 변환된다(새 상태를 추가하고 캐시 키를 빠뜨리면 여기서 실패)")
    void everyStatusMapsToACacheKey() {
        GroupBuyingCountCache cache = new GroupBuyingCountCache(5000);

        for (GroupBuyingStatus status : GroupBuyingStatus.values()) {
            assertThat(cache.count(status, T0, () -> 7)).isEqualTo(7);
        }
    }

    @Test
    @DisplayName("상태별로 캐시가 독립이고, null(전체)도 별도 키다")
    void statusesAreIndependent_includingNull() {
        GroupBuyingCountCache cache = new GroupBuyingCountCache(5000);

        assertThat(cache.count(null, T0, () -> 1)).isEqualTo(1);
        assertThat(cache.count(GroupBuyingStatus.UPCOMING, T0, () -> 2)).isEqualTo(2);
        assertThat(cache.count(GroupBuyingStatus.ONGOING, T0, () -> 3)).isEqualTo(3);
        assertThat(cache.count(GroupBuyingStatus.SOLD_OUT, T0, () -> 4)).isEqualTo(4);
        assertThat(cache.count(GroupBuyingStatus.ENDED, T0, () -> 5)).isEqualTo(5);

        // 두 번째 호출은 loader 값을 무시하고 각자 처음 값을 돌려준다
        assertThat(cache.count(null, T0, () -> -1)).isEqualTo(1);
        assertThat(cache.count(GroupBuyingStatus.UPCOMING, T0, () -> -1)).isEqualTo(2);
        assertThat(cache.count(GroupBuyingStatus.ONGOING, T0, () -> -1)).isEqualTo(3);
        assertThat(cache.count(GroupBuyingStatus.SOLD_OUT, T0, () -> -1)).isEqualTo(4);
        assertThat(cache.count(GroupBuyingStatus.ENDED, T0, () -> -1)).isEqualTo(5);
    }

    @Test
    @DisplayName("TTL이 0이면 매번 loader를 부른다")
    void zeroTtl_alwaysLoads() {
        GroupBuyingCountCache cache = new GroupBuyingCountCache(0);
        CountingLoader loader = new CountingLoader(0);

        cache.count(GroupBuyingStatus.ENDED, T0, loader::load);
        cache.count(GroupBuyingStatus.ENDED, T0, loader::load);
        long third = cache.count(GroupBuyingStatus.ENDED, T0, loader::load);

        assertThat(loader.calls.get()).isEqualTo(3);
        assertThat(third).isEqualTo(3);
    }

    @Test
    @DisplayName("loader는 캐시가 유효하면 실행되지 않는다(지연 실행)")
    void loaderNotInvokedWhenValid() {
        GroupBuyingCountCache cache = new GroupBuyingCountCache(5000);
        cache.count(GroupBuyingStatus.ENDED, T0, () -> 7);

        long v = cache.count(GroupBuyingStatus.ENDED, T0.plusSeconds(1), () -> {
            throw new AssertionError("유효한 캐시에서 loader가 실행되면 안 된다");
        });

        assertThat(v).isEqualTo(7);
    }

    @Test
    @DisplayName("만료 순간 20개 스레드가 동시에 와도 loader는 한 번만 실행된다")
    void concurrentExpiry_loadsOnce() throws Exception {
        GroupBuyingCountCache cache = new GroupBuyingCountCache(5000);
        int threads = 20;
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<Long>>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return cache.count(GroupBuyingStatus.ENDED, T0, () -> {
                        calls.incrementAndGet();
                        try {
                            Thread.sleep(200); // 다른 스레드가 모두 compute 앞에서 기다리도록 느린 조회를 흉내
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        return 42L;
                    });
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            for (var f : futures) {
                assertThat(f.get(10, TimeUnit.SECONDS)).isEqualTo(42L);
            }
            assertThat(calls.get()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
