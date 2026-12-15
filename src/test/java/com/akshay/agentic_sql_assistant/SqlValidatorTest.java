package com.akshay.agentic_sql_assistant;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SqlValidatorTest {

    private final SqlValidator validator = new SqlValidator();
    private final Set<String> allowedTables = Set.of("customers", "products", "orders");

    @Test
    void allowsValidSelectWithJoin() {
        String sql = "SELECT c.name, SUM(o.quantity) FROM customers c JOIN orders o ON c.id = o.customer_id GROUP BY c.name LIMIT 10";
        assertDoesNotThrow(() -> validator.validateReadOnly(sql, allowedTables));
    }

    @Test
    void allowsValidCte() {
        String sql = "WITH top_orders AS (SELECT customer_id, quantity FROM orders) SELECT c.name, t.quantity FROM customers c JOIN top_orders t ON c.id = t.customer_id";
        assertDoesNotThrow(() -> validator.validateReadOnly(sql, allowedTables));
    }

    @Test
    void sanitizesMarkdownFenceAndTrailingSemicolon() {
        String raw = "```sql\nSELECT name FROM products;\n```";
        assertEquals("SELECT name FROM products", validator.sanitizeSql(raw));
    }

    @Test
    void rejectsMultipleStatements() {
        String sql = "SELECT * FROM customers; DROP TABLE customers";
        assertThrows(SecurityException.class, () -> validator.validateReadOnly(sql, allowedTables));
    }

    @Test
    void rejectsDmlStatements() {
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("DELETE FROM orders", allowedTables));
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("UPDATE products SET price = 0", allowedTables));
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("INSERT INTO customers (name, city) VALUES ('a', 'b')", allowedTables));
    }

    @Test
    void rejectsDisallowedSchemaAndSystemTables() {
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("SELECT * FROM pg_catalog.pg_roles", allowedTables));
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("SELECT * FROM information_schema.tables", allowedTables));
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("SELECT * FROM pg_stat_activity", allowedTables));
    }

    @Test
    void rejectsDangerousFunctions() {
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("SELECT pg_sleep(5) FROM customers", allowedTables));
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("SELECT pg_read_file('/etc/passwd') FROM customers", allowedTables));
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("SELECT version() FROM customers", allowedTables));
    }

    @Test
    void rejectsForUpdateAndSelectInto() {
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("SELECT * FROM customers FOR UPDATE", allowedTables));
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("SELECT * INTO temp_table FROM customers", allowedTables));
    }

    @Test
    void enforcesAllowedSchemaAndMultiDbBlockedFunctions() {
        assertDoesNotThrow(() -> validator.validateReadOnly("SELECT * FROM public.customers", allowedTables, "public"));
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("SELECT * FROM other_schema.customers", allowedTables, "public"));
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("SELECT sleep(5) FROM customers", allowedTables, "my_db"));
        assertThrows(SecurityException.class, () -> validator.validateReadOnly("SELECT xp_cmdshell('whoami') FROM customers", allowedTables, "dbo"));
    }
}

