package com.akshay.agentic_sql_assistant;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sql")
public class SqlController {

    private final SqlAgentService sqlAgentService;

    public SqlController(SqlAgentService sqlAgentService) {
        this.sqlAgentService = sqlAgentService;
    }

    public record AskRequest(
            @NotBlank(message = "Question must not be blank.")
            @Size(max = 500, message = "Question must not exceed 500 characters.")
            String question
    ) {}

    @PostMapping("/ask")
    public ResponseEntity<SqlAgentService.QueryResult> ask(@Valid @RequestBody AskRequest request) {
        return ResponseEntity.ok(sqlAgentService.ask(request.question()));
    }
}

