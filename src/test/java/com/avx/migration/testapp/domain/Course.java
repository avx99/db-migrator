package com.avx.migration.testapp.domain;

import com.avx.migration.jobs.spec.Migrable;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "courses")
@Getter
@Setter
public class Course implements Migrable {
    @Id
    private Integer id;
    private String title;
    private BigDecimal price;
    private String version;
}
