# Self-Reflecting Agentic SQL Generator & Analytics Assistant

A Spring Boot & Spring AI backend service that translates natural-language analytics questions into read-only PostgreSQL queries, executes them via `JdbcTemplate`, and automatically self-corrects failed queries using a bounded retry loop.

---

## Features

- **Dynamic Schema Introspection:** Extracts live table and column metadata from PostgreSQL's `information_schema.columns` so the LLM writes queries grounded in the actual database schema.
- **Self-Correction Loop (ReAct-Style):** Catches `DataAccessException` / PostgreSQL syntax or column errors at runtime and feeds the exact database error message back to the LLM (up to 3 attempts) to repair the query automatically.
- **Read-Only Guardrails:** Validates every generated query before execution, strictly allowing `SELECT` / `WITH` statements and blocking DDL/DML mutations (`INSERT`, `UPDATE`, `DELETE`, `DROP`, `ALTER`, `TRUNCATE`, `CREATE`, `GRANT`, `REVOKE`).
- **Zero-Cost Cloud LLM Integration:** Connects to Groq's OpenAI-compatible inference API (`llama-3.3-70b-versatile`) using Spring AI's `ChatClient` without requiring local GPU hardware.
- **Interactive API Docs:** Includes Springdoc OpenAPI / Swagger UI for testing endpoints directly in the browser.

---

## Tech Stack

- **Language:** Java 21
- **Framework:** Spring Boot 4.2.0
- **AI Integration:** Spring AI 2.1.0 (`spring-ai-starter-model-openai`)
- **Database & Persistence:** PostgreSQL, Spring JDBC (`JdbcTemplate`)
- **Validation & Docs:** Jakarta Validation, Springdoc OpenAPI (`springdoc-openapi-starter-webmvc-ui`)
- **Build Tool:** Maven

---

## Architecture Flow

```text
User Question (POST /api/sql/ask)
       │
       ▼
SchemaService ──► Reads PostgreSQL information_schema
       │
       ▼
SqlAgentService ──► Generates raw SQL via Spring AI ChatClient
       │
       ▼
Read-Only Guardrail ──► Blocks non-SELECT / DDL / DML keywords
       │
       ▼
JdbcTemplate Execution
   ├── Success ──► Returns JSON (question, sqlUsed, attempts, rows)
   └── DataAccessException ──► Feeds SQL + PostgreSQL error back to LLM (max 3 retries)