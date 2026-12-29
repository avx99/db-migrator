package com.avx.migration.tasks;

import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@link TaskType#SQL}: runs scripts against {@code target}. The whole task is a single "item", so it
 * is executed once whatever the batch size, inside one transaction (as far as the database allows
 * transactional DDL).
 */
@Slf4j
class SqlScriptJob implements TaskJob {

    private final TaskProperties props;
    private final ScriptRunner runner;

    SqlScriptJob(TaskProperties props, ScriptRunner runner) {
        this.props = props;
        this.runner = runner;
    }

    @Override
    public void migrate(int page, int size, String version) {
        if (page > 0) {
            return;
        }
        log.info("Running SQL task '{}' on '{}' ({} script(s){})", props.getName(), props.getTarget(),
                props.getScripts().size(), props.getSql() != null ? " + inline SQL" : "");
        runner.run(props.getTarget(), props.getScripts(), props.getSql(), version);
    }

    @Override
    public Long getSize() {
        return 1L;
    }

    @Override
    public void rollback(String version) {
        if (props.getRollbackScripts().isEmpty() && (props.getRollbackSql() == null || props.getRollbackSql().isBlank())) {
            log.warn("SQL task '{}' has no rollback-scripts / rollback-sql: nothing to roll back", props.getName());
            return;
        }
        log.info("Rolling back SQL task '{}' on '{}'", props.getName(), props.getTarget());
        runner.run(props.getTarget(), props.getRollbackScripts(), props.getRollbackSql(), version);
    }

    @Override
    public TaskProperties properties() {
        return props;
    }

    @Override
    public Map<String, Object> describe() {
        var d = new LinkedHashMap<String, Object>();
        d.put("target", props.getTarget());
        d.put("scripts", props.getScripts());
        if (props.getSql() != null) d.put("sql", props.getSql());
        d.put("rollbackScripts", props.getRollbackScripts());
        if (props.getRollbackSql() != null) d.put("rollbackSql", props.getRollbackSql());
        return d;
    }
}
