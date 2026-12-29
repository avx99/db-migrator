package com.avx.migration.testapp.jobs;

import com.avx.migration.annotations.Executable;
import com.avx.migration.datasource.DataSourceRegistry;
import com.avx.migration.jobs.spec.Job;
import com.avx.migration.testapp.domain.Course;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component("courseJob")
@Executable(version = "1.0.0", order = "3", description = "Courses: cents -> decimal, through JPA")
@RequiredArgsConstructor
public class CourseJob implements Job<Course> {

    private final DataSourceRegistry registry;

    @Override
    public void migrate(int page, int size, String version) {
        var rows = registry.jdbc("legacy").queryForList(
                "SELECT * FROM COURSE ORDER BY ID LIMIT ? OFFSET ?", size, page * size);
        registry.inJpaTransaction("app", em -> {
            rows.forEach(r -> {
                var c = new Course();
                c.setId((Integer) r.get("ID"));
                c.setTitle((String) r.get("TITLE"));
                c.setPrice(BigDecimal.valueOf((Integer) r.get("PRICE_CENTS"), 2));
                c.setVersion(version);
                em.persist(c);
            });
            return null;
        });
    }

    @Override
    public Long getSize() {
        return registry.jdbc("legacy").queryForObject("SELECT COUNT(*) FROM COURSE", Long.class);
    }

    @Override
    public void rollback(String version) {
        registry.inJpaTransaction("app", em ->
                em.createQuery("DELETE FROM Course c WHERE c.version = :v").setParameter("v", version).executeUpdate());
    }
}
