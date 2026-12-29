package com.avx.migration.testapp.jobs;

import com.avx.migration.annotations.Executable;
import com.avx.migration.jobs.spec.Job;
import com.avx.migration.jobs.spec.Migrable;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicInteger;

@Component("failingJob")
@Executable(version = "3.0.0", order = "2")
public class FailingJob implements Job<Migrable> {
    public static final AtomicInteger ROLLBACKS = new AtomicInteger();

    @Override
    public void migrate(int page, int size, String version) {
        throw new IllegalStateException("boom");
    }

    @Override
    public Long getSize() {
        return 3L;
    }

    @Override
    public void rollback(String version) {
        ROLLBACKS.incrementAndGet();
    }
}
