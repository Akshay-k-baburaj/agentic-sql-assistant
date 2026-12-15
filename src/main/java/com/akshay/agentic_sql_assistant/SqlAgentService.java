package com.akshay.agentic_sql_assistant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class SqlAgentService {
    private static final Logger log = LoggerFactory.getLogger(SqlAgentService.class);
    private static final int MAX_ATTEMPTS = 3;
    private static final int MAX_ROWS = 100;
    private static final int QUERY_TIMEOUT_SECONDS = 10;

    private final ChatClient chatClient;
    private final JdbcTemplate jdbcTemplate;
    private final SchemeService schemaService;
    private final SqlValidator sqlValidator;

    public SqlAgentService(ChatClient.Builder chatClientBuilder,
                           JdbcTemplate jdbcTemplate,
                           SchemeService schemaService,
                           SqlValidator sqlValidator) {
        this.chatClient = chatClientBuilder.build();
        this.jdbcTemplate = jdbcTemplate;
        this.jdbcTemplate.setMaxRows(MAX_ROWS);
        this.jdbcTemplate.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
        this.schemaService = schemaService;
        this.sqlValidator = sqlValidator;
    }

    public record QueryResult(
            String question,
            int attempts,
            List<Map<String, Object>> rows
    ) {}

    @Transactional(readOnly = true, timeout = QUERY_TIMEOUT_SECONDS)
    public QueryResult ask(String question) {
        SchemeService.SchemaMetadata metadata = schemaService.getSchemaMetadata();
        String lastSql = "";
        String lastError = null;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            lastSql = generateSql(question, metadata.dialect(), metadata.schemaSummary(), lastSql, lastError);

            try {
                String cleanedSql = sqlValidator.sanitizeSql(lastSql);
                sqlValidator.validateReadOnly(cleanedSql, metadata.allowedTables(), metadata.allowedSchema());
                List<Map<String, Object>> rows = jdbcTemplate.queryForList(cleanedSql);
                return new QueryResult(question, attempt, rows);
            } catch (DataAccessException ex) {
                lastError = ex.getMostSpecificCause().getMessage();
                log.warn("Attempt {}/{} failed (DB): {} | SQL: {}", attempt, MAX_ATTEMPTS, lastError, lastSql);
            } catch (SecurityException ex) {
                lastError = ex.getMessage();
                log.warn("Attempt {}/{} failed (Validation): {} | SQL: {}", attempt, MAX_ATTEMPTS, lastError, lastSql);
            }
        }

        throw new IllegalStateException("Unable to process the query safely after " + MAX_ATTEMPTS + " attempts.");
    }

    private String generateSql(String question, String dialect, String schema, String lastSql, String lastError) {
        String systemPrompt = """
                You are a %s analytics assistant.
                Generate a single read-only %s SELECT query (or WITH CTE) to answer the user's question.
                Rules:
                - Use ONLY the tables and columns listed in the provided schema.
                - Return ONLY raw SQL with no markdown, explanations, or comments.
                - Always limit detail queries to at most 100 rows using %s syntax.
                - Never use DML, DDL, system catalogs, or administrative functions.
                """.formatted(dialect, dialect, dialect);

        StringBuilder userPrompt = new StringBuilder();
        userPrompt.append("Schema:\n").append(schema).append("\n\n");
        userPrompt.append("Question: ").append(question);

        if (lastError != null && !lastError.isBlank()) {
            userPrompt.append("\n\nPrevious SQL:\n").append(lastSql);
            userPrompt.append("\nError:\n").append(lastError);
            userPrompt.append("\nFix the SQL query.");
        }

        return chatClient.prompt()
                .system(systemPrompt)
                .user(userPrompt.toString())
                .call()
                .content();
    }
}
