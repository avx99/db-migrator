package com.avx.migration.tasks;

import com.avx.migration.datasource.DataSourceRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ResourceLoader;
import org.springframework.util.LinkedCaseInsensitiveMap;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * {@link TaskType#CSV_IMPORT}: loads a CSV file (first line = header) into {@code target-table}.
 * Supports quoted values ({@code "a, b"}, {@code ""} escapes). The file is parsed once and kept in
 * memory, which is fine for reference data and medium sized files.
 */
@Slf4j
class CsvImportJob extends AbstractRowWriterJob {

    private final ResourceLoader resources;
    private volatile List<Map<String, Object>> rows;

    CsvImportJob(TaskProperties props, DataSourceRegistry registry, Supplier<RowTransformer> transformer,
                 ScriptRunner scripts, ResourceLoader resources) {
        super(props, registry, transformer, scripts);
        this.resources = resources;
    }

    private List<Map<String, Object>> rows() {
        if (rows == null) {
            synchronized (this) {
                if (rows == null) {
                    rows = parse();
                }
            }
        }
        return rows;
    }

    private List<Map<String, Object>> parse() {
        var resource = resources.getResource(props.getFile());
        if (!resource.exists()) {
            throw new IllegalStateException("CSV file not found: " + props.getFile());
        }
        char delimiter = props.getDelimiter().isEmpty() ? ',' : props.getDelimiter().charAt(0);
        var result = new ArrayList<Map<String, Object>>();
        try (var reader = new BufferedReader(new InputStreamReader(resource.getInputStream(), Charset.forName(props.getEncoding())))) {
            var headerLine = reader.readLine();
            if (headerLine == null) {
                return result;
            }
            if (headerLine.startsWith("\uFEFF")) {
                headerLine = headerLine.substring(1);
            }
            var header = split(headerLine, delimiter);
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                var values = split(line, delimiter);
                Map<String, Object> row = new LinkedCaseInsensitiveMap<>();
                for (int i = 0; i < header.size(); i++) {
                    row.put(header.get(i).trim(), i < values.size() ? values.get(i) : null);
                }
                result.add(row);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + props.getFile(), e);
        }
        log.info("CSV '{}' parsed: {} row(s)", props.getFile(), result.size());
        return result;
    }

    static List<String> split(String line, char delimiter) {
        var values = new ArrayList<String>();
        var current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else if (ch == '"') {
                    quoted = false;
                } else {
                    current.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == delimiter) {
                values.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        values.add(current.toString());
        return values;
    }

    @Override
    public Long getSize() {
        return (long) rows().size();
    }

    @Override
    public void migrate(int page, int size, String version) {
        var all = rows();
        int from = (int) Math.min((long) page * size, all.size());
        int to = (int) Math.min((long) from + size, all.size());
        write(all.subList(from, to), version);
    }

    @Override
    public Map<String, Object> describe() {
        var d = baseDescription();
        d.put("file", props.getFile());
        d.put("delimiter", props.getDelimiter());
        return d;
    }
}
