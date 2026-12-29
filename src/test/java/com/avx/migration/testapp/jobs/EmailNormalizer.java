package com.avx.migration.testapp.jobs;

import com.avx.migration.tasks.RowTransformer;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component("emailNormalizer")
public class EmailNormalizer implements RowTransformer {
    @Override
    public Map<String, Object> transform(Map<String, Object> row, String version) {
        row.put("EMAIL", ((String) row.get("EMAIL")).trim().toLowerCase());
        return row;
    }
}
