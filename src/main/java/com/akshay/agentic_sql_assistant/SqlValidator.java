package com.akshay.agentic_sql_assistant;

import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.ExpressionVisitorAdapter;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.FromItem;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.ParenthesedSelect;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SelectItem;
import net.sf.jsqlparser.statement.select.SetOperationList;
import net.sf.jsqlparser.statement.select.WithItem;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class SqlValidator {

    private static final Pattern CODE_FENCE_PATTERN =
            Pattern.compile("^```(?:sql)?\\s*(.*?)\\s*```$", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private static final Set<String> BLOCKED_FUNCTIONS = Set.of(
            "pg_read_file",
            "pg_read_binary_file",
            "pg_ls_dir",
            "pg_stat_file",
            "pg_stat_activity",
            "pg_sleep",
            "pg_sleep_for",
            "pg_sleep_until",
            "pg_terminate_backend",
            "pg_cancel_backend",
            "pg_reload_conf",
            "pg_rotate_logfile",
            "lo_import",
            "lo_export",
            "lo_get",
            "lo_put",
            "dblink",
            "dblink_exec",
            "dblink_connect",
            "query_to_xml",
            "query_to_json",
            "copy_to",
            "set_config",
            "current_setting",
            "inet_server_addr",
            "inet_client_addr",
            "version",
            "sleep",
            "benchmark",
            "load_file",
            "xp_cmdshell",
            "openrowset",
            "opendatasource",
            "utl_http",
            "utl_file",
            "dbms_pipe",
            "dbms_ldap"
    );

    public String sanitizeSql(String rawSql) {
        if (rawSql == null || rawSql.isBlank()) {
            throw new SecurityException("Generated SQL is empty.");
        }
        String trimmed = rawSql.trim();
        Matcher matcher = CODE_FENCE_PATTERN.matcher(trimmed);
        if (matcher.matches()) {
            trimmed = matcher.group(1).trim();
        }
        if (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty()) {
            throw new SecurityException("Generated SQL is empty.");
        }
        return trimmed;
    }

    public void validateReadOnly(String sql, Set<String> allowedTables) {
        validateReadOnly(sql, allowedTables, null);
    }

    public void validateReadOnly(String sql, Set<String> allowedTables, String allowedSchema) {
        Statements statements;
        try {
            statements = CCJSqlParserUtil.parseStatements(sql);
        } catch (JSQLParserException ex) {
            throw new SecurityException("Invalid SQL syntax: " + ex.getMessage());
        }

        if (statements == null || statements.size() != 1) {
            throw new SecurityException("Only a single SQL statement is allowed.");
        }

        Statement statement = statements.get(0);
        if (!(statement instanceof Select select)) {
            throw new SecurityException("Only SELECT statements are allowed.");
        }

        Set<String> normalizedAllowedTables = new HashSet<>();
        for (String table : allowedTables) {
            normalizedAllowedTables.add(table.toLowerCase(Locale.ROOT));
        }

        validateSelect(select, normalizedAllowedTables, allowedSchema, new HashSet<>());
    }

    private void validateSelect(Select select, Set<String> allowedTables, String allowedSchema, Set<String> cteNames) {
        Set<String> currentCtes = new HashSet<>(cteNames);
        List<WithItem<?>> withItems = select.getWithItemsList();
        if (withItems != null) {
            for (WithItem<?> withItem : withItems) {
                if (withItem.getAlias() != null && withItem.getAlias().getName() != null) {
                    currentCtes.add(withItem.getAlias().getName().toLowerCase(Locale.ROOT));
                }
                if (withItem.getSelect() != null) {
                    validateSelect(withItem.getSelect(), allowedTables, allowedSchema, currentCtes);
                } else {
                    throw new SecurityException("Non-SELECT CTE is not allowed.");
                }
            }
        }

        if (select instanceof PlainSelect plainSelect) {
            validatePlainSelect(plainSelect, allowedTables, allowedSchema, currentCtes);
        } else if (select instanceof SetOperationList setOpList) {
            if (setOpList.getSelects() != null) {
                for (Select subSelect : setOpList.getSelects()) {
                    validateSelect(subSelect, allowedTables, allowedSchema, currentCtes);
                }
            }
        } else if (select instanceof ParenthesedSelect parenthesedSelect) {
            if (parenthesedSelect.getSelect() != null) {
                validateSelect(parenthesedSelect.getSelect(), allowedTables, allowedSchema, currentCtes);
            }
        } else {
            throw new SecurityException("Unsupported SELECT structure.");
        }
    }

    private void validatePlainSelect(PlainSelect plainSelect, Set<String> allowedTables, String allowedSchema, Set<String> cteNames) {
        if (plainSelect.getIntoTables() != null && !plainSelect.getIntoTables().isEmpty()) {
            throw new SecurityException("SELECT INTO is not allowed.");
        }
        if (plainSelect.getForMode() != null) {
            throw new SecurityException("Row-locking clauses (FOR UPDATE/SHARE) are not allowed.");
        }

        validateFromItem(plainSelect.getFromItem(), allowedTables, allowedSchema, cteNames);

        if (plainSelect.getJoins() != null) {
            for (Join join : plainSelect.getJoins()) {
                validateFromItem(join.getFromItem(), allowedTables, allowedSchema, cteNames);
                if (join.getOnExpressions() != null) {
                    for (Expression onExpr : join.getOnExpressions()) {
                        validateExpression(onExpr, allowedTables, allowedSchema, cteNames);
                    }
                }
            }
        }

        if (plainSelect.getSelectItems() != null) {
            for (SelectItem<?> item : plainSelect.getSelectItems()) {
                if (item.getExpression() != null) {
                    validateExpression(item.getExpression(), allowedTables, allowedSchema, cteNames);
                }
            }
        }

        validateExpression(plainSelect.getWhere(), allowedTables, allowedSchema, cteNames);
        validateExpression(plainSelect.getHaving(), allowedTables, allowedSchema, cteNames);
    }

    private void validateFromItem(FromItem fromItem, Set<String> allowedTables, String allowedSchema, Set<String> cteNames) {
        if (fromItem == null) {
            return;
        }
        if (fromItem instanceof Table table) {
            String schemaName = table.getSchemaName();
            if (schemaName != null) {
                String cleanSchema = schemaName.replaceAll("[\"`\\[\\]]", "");
                if (allowedSchema == null || allowedSchema.isBlank() || !cleanSchema.equalsIgnoreCase(allowedSchema)) {
                    throw new SecurityException("Access to schema '" + schemaName + "' is not allowed.");
                }
            }
            String tableName = table.getName().replaceAll("[\"`\\[\\]]", "").toLowerCase(Locale.ROOT);
            if (!allowedTables.contains(tableName) && !cteNames.contains(tableName)) {
                throw new SecurityException("Access to table '" + table.getName() + "' is not allowed.");
            }
        } else if (fromItem instanceof ParenthesedSelect subSelect) {
            validateSelect(subSelect.getSelect(), allowedTables, allowedSchema, cteNames);
        } else {
            throw new SecurityException("Unsupported FROM item: " + fromItem.getClass().getSimpleName());
        }
    }

    private void validateExpression(Expression expression, Set<String> allowedTables, String allowedSchema, Set<String> cteNames) {
        if (expression == null) {
            return;
        }
        expression.accept(new ExpressionVisitorAdapter<Void>() {
            @Override
            public <S> Void visit(Function function, S context) {
                String fnName = function.getName() != null
                        ? function.getName().toLowerCase(Locale.ROOT)
                        : "";
                if (BLOCKED_FUNCTIONS.contains(fnName)) {
                    throw new SecurityException("Function '" + function.getName() + "' is not allowed.");
                }
                if (function.getParameters() != null) {
                    for (Expression param : function.getParameters()) {
                        validateExpression(param, allowedTables, allowedSchema, cteNames);
                    }
                }
                return null;
            }

            @Override
            public <S> Void visit(ParenthesedSelect subSelect, S context) {
                if (subSelect.getSelect() != null) {
                    validateSelect(subSelect.getSelect(), allowedTables, allowedSchema, cteNames);
                }
                return null;
            }

            @Override
            public <S> Void visit(Select subSelect, S context) {
                validateSelect(subSelect, allowedTables, allowedSchema, cteNames);
                return null;
            }
        });
    }
}


