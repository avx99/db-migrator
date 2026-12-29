package com.avx.migration;

import com.avx.migration.batch.ParallelExecutor;
import com.avx.migration.jobs.spec.Job;
import com.avx.migration.jobs.spec.Migrable;
import com.avx.migration.utils.VersionsUtils;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UnitTest {

    @Test
    void versionsAreComparedNumerically() {
        assertThat(VersionsUtils.compareVersions("1.10.0", "1.9.0")).isPositive();
        assertThat(VersionsUtils.compareVersions("v2.0", "2.0.0")).isZero();
        assertThat(VersionsUtils.isVersionInRange("1.5.0", "1.0.0", "2.0.0")).isTrue();
        assertThat(VersionsUtils.isVersionInRange("10.0.0", "1.0.0", "2.0.0")).isFalse();
    }

    @Test
    void parallelExecutorProcessesEveryPageOnceWithBoundedConcurrency() {
        var pages = ConcurrentHashMap.<Integer>newKeySet();
        var active = new AtomicInteger();
        var maxActive = new AtomicInteger();
        Job<Migrable> job = new Job<>() {
            public void migrate(int page, int size, String version) {
                maxActive.accumulateAndGet(active.incrementAndGet(), Math::max);
                try { Thread.sleep(5); } catch (InterruptedException ignored) { }
                pages.add(page);
                active.decrementAndGet();
            }
            public Long getSize() { return 1001L; }
            public void rollback(String version) { }
        };
        var progress = new AtomicInteger();
        new ParallelExecutor(job, "1.0.0", 3, (done, total) -> progress.set((int) done)).execute(10);
        assertThat(pages).hasSize(101).contains(0, 100);
        assertThat(maxActive.get()).isLessThanOrEqualTo(3);
        assertThat(progress.get()).isEqualTo(1001);
    }

    @Test
    void parallelExecutorStopsOnFirstFailure() {
        Set<Integer> pages = ConcurrentHashMap.newKeySet();
        Job<Migrable> job = new Job<>() {
            public void migrate(int page, int size, String version) {
                pages.add(page);
                if (page == 2) throw new IllegalStateException("page 2 broken");
            }
            public Long getSize() { return 10_000L; }
            public void rollback(String version) { }
        };
        assertThatThrownBy(() -> new ParallelExecutor(job, "1", 2, null).execute(10)).hasMessage("page 2 broken");
        assertThat(pages.size()).isLessThan(1000);
    }
}
