package com.akshay.agentic_sql_assistant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class SchemeService {
    private final JdbcTemplate jdbcTemplate;
    private final String configuredSchema;

    public SchemeService(JdbcTemplate jdbcTemplate,
                         @Value("${app.db.schema:}") String configuredSchema) {
        this.jdbcTemplate = jdbcTemplate;
        this.configuredSchema = configuredSchema;
    }

    public record SchemaMetadata(
            String dialect,
            String allowedSchema,
            String schemaSummary,
            Set<String> allowedTables
    ) {}

    public SchemaMetadata getSchemaMetadata() {
        return jdbcTemplate.execute((ConnectionCallback<SchemaMetadata>) conn -> {
            DatabaseMetaData metaData = conn.getMetaData();
            String dialect = metaData.getDatabaseProductName();
            String catalog = conn.getCatalog();
            String schema = resolveSchema(conn.getSchema());

            Set<String> tables = new HashSet<>();
            try (ResultSet tableRs = metaData.getTables(catalog, schema, "%", new String[]{"TABLE"})) {
                while (tableRs.next()) {
                    tables.add(tableRs.getString("TABLE_NAME"));
                }
            }

            Map<String, List<String>> grouped = new LinkedHashMap<>();
            try (ResultSet colRs = metaData.getColumns(catalog, schema, "%", "%")) {
                while (colRs.next()) {
                    String tableName = colRs.getString("TABLE_NAME");
                    if (!tables.contains(tableName)) {
                        continue;
                    }
                    String colName = colRs.getString("COLUMN_NAME");
                    String typeName = colRs.getString("TYPE_NAME");
                    grouped.computeIfAbsent(tableName, k -> new ArrayList<>())
                            .add(colName + " (" + typeName + ")");
                }
            }

            String summary = grouped.entrySet().stream()
                    .map(e -> "Table " + e.getKey() + ": " + String.join(", ", e.getValue()))
                    .collect(Collectors.joining("\n"));

            String allowedSchema = (schema != null && !schema.isBlank()) ? schema : catalog;
            if (tables.isEmpty()) {
                throw new IllegalStateException("No tables found in schema '" + allowedSchema + "'.");
            }
            return new SchemaMetadata(dialect, allowedSchema, summary, tables);
        });
    }

    private String resolveSchema(String connectionSchema) throws SQLException {
        if (configuredSchema != null && !configuredSchema.isBlank()) {
            return configuredSchema;
        }
        return connectionSchema;
    }
}
