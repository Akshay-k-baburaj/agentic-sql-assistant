# Self-Reflecting Agentic SQL Generator & Analytics Assistant

A Spring Boot & Spring AI backend service that translates natural-language analytics questions into read-only SQL queries across relational databases, validates them at the AST level, executes them via `JdbcTemplate`, and automatically self-corrects failed queries using a bounded retry loop.

---

## Features

- **Database-Agnostic Schema Introspection:** Uses JDBC `DatabaseMetaData` in `SchemeService` to automatically detect the database dialect (PostgreSQL, MySQL, SQL Server, Oracle, etc.) and extract live table and column metadata without database-specific queries.
- **Self-Correction Loop (ReAct-Style):** Catches `DataAccessException` or validation errors at runtime and feeds the error message back to the LLM (up to 3 attempts) to repair the query automatically.
- **AST-Level Read-Only Guardrails:** Parses every generated query with JSqlParser (`SqlValidator`) to enforce a single `SELECT` / `WITH` statement, restrict access to discovered tables/schema, and block dangerous database functions, `SELECT INTO`, and row-locking clauses.
- **Execution Bounds & Error Sanitization:** Enforces a 10-second query/transaction timeout, caps results at 100 rows (`JdbcTemplate.setMaxRows`), and returns generic error responses without leaking SQL or database internals.
- **Endpoint Security:** Protects all endpoints with stateless HTTP Basic Authentication (`SecurityConfig`) and disables Swagger UI / OpenAPI docs by default.
- **Zero-Cost Cloud LLM Integration:** Connects to Groq's OpenAI-compatible inference API (`openai/gpt-oss-120b` by default, configurable via `GROQ_MODEL`) using Spring AI's `ChatClient` without requiring local GPU hardware.

---

## Tech Stack

- **Language:** Java 21
- **Framework:** Spring Boot 4.2.0, Spring Security
- **AI Integration:** Spring AI 2.1.0 (`spring-ai-starter-model-openai`)
- **Database & Persistence:** Spring JDBC (`JdbcTemplate`), bundled drivers for PostgreSQL, MySQL, SQL Server, and Oracle
- **SQL Parsing & Validation:** JSqlParser 5.1, Jakarta Validation
- **API Docs:** Springdoc OpenAPI (`springdoc-openapi-starter-webmvc-ui`, disabled by default)
- **Build Tool:** Maven

---

## Architecture Flow

```text
User Question (POST /api/sql/ask, HTTP Basic Auth)
       │
       ▼
SqlController ──► Validates request (@NotBlank, max 500 chars)
       │
       ▼
SchemeService ──► Reads JDBC DatabaseMetaData (dialect, schema, tables, columns)
       │
       ▼
SqlAgentService ──► Generates raw SQL via Spring AI ChatClient
       │
       ▼
SqlValidator (JSqlParser AST) ──► Enforces single SELECT, table/schema allowlist, blocked functions
       │
       ▼
JdbcTemplate Execution (max 100 rows, 10s timeout, read-only tx)
   ├── Success ──► Returns JSON (question, attempts, rows)
   └── Error ──► Feeds SQL + error back to LLM (max 3 retries)
```

---

## Configuration

Set environment variables before running (works with any supported JDBC database without changing code):

| Variable | Description | Default |
|---|---|---|
| `DB_URL` | JDBC connection URL (e.g. `jdbc:postgresql://...`, `jdbc:mysql://...`) | `jdbc:postgresql://localhost:5432/agentic_sql_db` |
| `DB_USERNAME` | Database username | `postgres` |
| `DB_PASSWORD` | Database password | *(required)* |
| `APP_DB_SCHEMA` | Target schema override (optional; auto-detected from connection if omitted) | *(empty)* |
| `GROQ_API_KEY` | Groq API key | *(required)* |
| `APP_USERNAME` | HTTP Basic Auth username | `admin` |
| `APP_PASSWORD` | HTTP Basic Auth password | `dev-password` |
| `SWAGGER_ENABLED` | Enable OpenAPI / Swagger UI (`true` / `false`) | `false` |

---

## Quick Start (Postman)

1. Start the application:
   ```bash
   mvn spring-boot:run
   ```
2. Send a `POST` request to `http://localhost:8080/api/sql/ask`:
   - **Authorization:** Basic Auth (`admin` / `dev-password` by default)
   - **Body (`application/json`):**
     ```json
     {
       "question": "Show total orders per customer"
     }
     ```
