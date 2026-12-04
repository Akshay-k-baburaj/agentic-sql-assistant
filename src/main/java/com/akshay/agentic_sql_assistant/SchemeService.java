package com.akshay.agentic_sql_assistant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


@Service
public class SchemeService {
    private final JdbcTemplate jdbcTemplate;

    public SchemeService(JdbcTemplate jdbcTemplate){
        this.jdbcTemplate = jdbcTemplate;
    }

    public String getPublicSchemaSummary(){
        String sql = """
                SELECT table_name, column_name, data_type
                FROM information_schema.columns
                WHERE table_schema = 'public'
                ORDER BY table_name, ordinal_position
                """;

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);

        Map<String, List<String>> grouped = rows.stream()
                .collect(Collectors.groupingBy(
                        r -> r.get("table_name").toString(),
                        Collectors.mapping(
                                r -> r.get("column_name") + " (" + r.get("data_type") + ")",
                                Collectors.toList()
                        )
                ));
        return grouped.entrySet().stream()
                .map(e-> "Table " + e.getKey() + ": " + String.join(", ", e.getValue()))
                .collect(Collectors.joining("\n"));
    }
}
