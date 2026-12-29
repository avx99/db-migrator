package com.avx.migration.engine;

import com.avx.migration.annotations.Executable;
import com.avx.migration.annotations.MigrationJobsScan;
import com.avx.migration.config.MigrationUtilsProperties;
import com.avx.migration.jobs.spec.Job;
import com.avx.migration.tasks.TaskJobFactory;
import com.avx.migration.utils.VersionsUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Discovers every job: {@code @Executable} Spring beans and {@code migration.tasks} entries.
 * <p>
 * v2 resolves Java jobs from the application context instead of scanning class files on disk, so it
 * also works from an executable (fat) jar.
 */
@Slf4j
@Component
public class JobCatalog {

    public static final Comparator<JobDefinition> EXECUTION_ORDER = Comparator
            .comparing(JobDefinition::version, VersionsUtils.COMPARATOR)
            .thenComparingInt(JobDefinition::order)
            .thenComparing(JobDefinition::name);

    private final MigrationUtilsProperties properties;
    private final ApplicationContext ctx;
    private final TaskJobFactory taskFactory;
    private volatile List<JobDefinition> cache;

    public JobCatalog(MigrationUtilsProperties properties, ApplicationContext ctx, TaskJobFactory taskFactory) {
        this.properties = properties;
        this.ctx = ctx;
        this.taskFactory = taskFactory;
    }

    /** Every job of the allowed versions (enabled or not), in execution order. */
    public List<JobDefinition> all() {
        if (cache == null) {
            synchronized (this) {
                if (cache == null) {
                    cache = load();
                }
            }
        }
        return cache;
    }

    public Map<String, JobDefinition> byKey() {
        var map = new LinkedHashMap<String, JobDefinition>();
        all().forEach(j -> map.put(j.key(), j));
        return map;
    }

    private List<JobDefinition> load() {
        var jobs = new ArrayList<JobDefinition>();
        var packages = jobPackages();

        for (var beanName : ctx.getBeanNamesForAnnotation(Executable.class)) {
            var bean = ctx.getBean(beanName);
            var type = AopUtils.getTargetClass(bean);
            var executable = AnnotationUtils.findAnnotation(type, Executable.class);
            if (executable == null) {
                continue;
            }
            if (!(bean instanceof Job<?> job)) {
                log.warn("@Executable bean '{}' does not implement Job, ignored", beanName);
                continue;
            }
            if (!packages.isEmpty() && packages.stream().noneMatch(p -> type.getName().startsWith(p + "."))) {
                continue;
            }
            var details = new LinkedHashMap<String, Object>();
            details.put("class", type.getName());
            jobs.add(new JobDefinition(beanName, executable.version(), parseOrder(executable.order(), beanName),
                    executable.description(), executable.enable(), "JAVA", job, details));
        }

        for (var task : properties.getTasks()) {
            var job = taskFactory.create(task);
            jobs.add(new JobDefinition(task.getName(), task.getVersion(), task.getOrder(), task.getDescription(),
                    task.isEnabled(), task.getType().name(), job, job.describe()));
        }

        var allowed = properties.getVersions();
        if (allowed != null && !allowed.isEmpty()) {
            jobs.removeIf(j -> allowed.stream().noneMatch(v -> VersionsUtils.compareVersions(v, j.version()) == 0));
        }

        var seen = new HashSet<String>();
        for (var job : jobs) {
            if (!seen.add(job.key())) {
                throw new IllegalStateException("Duplicate job '" + job.key() + "': job names must be unique per version");
            }
        }
        jobs.sort(EXECUTION_ORDER);
        log.info("DB Migrator catalog: {} job(s) in {} version(s)", jobs.size(),
                jobs.stream().map(JobDefinition::version).distinct().count());
        return List.copyOf(jobs);
    }

    private List<String> jobPackages() {
        var packages = new ArrayList<String>();
        if (properties.getJobsPackage() != null && !properties.getJobsPackage().isBlank()) {
            packages.add(properties.getJobsPackage().trim());
        }
        for (var name : ctx.getBeanNamesForAnnotation(MigrationJobsScan.class)) {
            var type = ctx.getType(name);
            var scan = type == null ? null : AnnotationUtils.findAnnotation(type, MigrationJobsScan.class);
            if (scan != null) {
                var value = AnnotationUtils.getValue(scan, "value");
                var base = AnnotationUtils.getValue(scan, "basePackage");
                var pkg = value instanceof String s && !s.isBlank() ? s : base instanceof String b ? b : "";
                if (!pkg.isBlank()) {
                    packages.add(pkg);
                }
            }
        }
        return packages;
    }

    private static int parseOrder(String order, String bean) {
        try {
            return Integer.parseInt(order.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("@Executable(order = \"" + order + "\") of '" + bean + "' is not a number");
        }
    }
}
