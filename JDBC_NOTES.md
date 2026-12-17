# JDBC Notes

## Statement vs PreparedStatement

### The experiment

`SqlInjectionDemo` searches the `people` table by name twice for each input: once with `Statement` (string concatenation) and once with `PreparedStatement` (`?` placeholder).

| Input | Statement | PreparedStatement |
|---|---|---|
| `Maria Garcia` | 2 rows (both Maria Garcia) | 2 rows (same) |
| `' OR '1'='1` | **all 20 people** | 0 rows |
| `' UNION SELECT id, name FROM countries --` | **all 30 countries** (data from another table) | 0 rows |

### Why Statement is vulnerable

The input becomes part of the SQL text:

```sql
SELECT id, full_name FROM people WHERE full_name = '' OR '1'='1'
```

The quote in the input closes the string literal, and the rest is parsed as SQL. `'1'='1'` is always true, so the filter disappears. With `UNION` the attacker appends a second query and reads another table. `--` comments out the trailing quote.

### Why PreparedStatement is safe

The SQL text is fixed (`WHERE full_name = ?`) and is sent separately from the values. The database parses the query structure first. `setString(1, input)` then supplies the whole input as one text value. Whatever it contains, it can only be compared with `full_name`; it can never become SQL. Nobody is called `' OR '1'='1`, so the result is empty.

### Other differences

| | Statement | PreparedStatement |
|---|---|---|
| Parameters | String concatenation | `?` placeholders + `setString`, `setInt`, `setObject`… |
| SQL injection | Vulnerable with user input | Safe for values |
| Types | Everything is text; you format dates and quote strings yourself | The driver converts Java types (`LocalDate`, `UUID`, `null`) |
| Reuse | Parsed every time | Can be reused with different values; the driver can cache the plan on the server |
| Batches | `addBatch(String sql)` | `addBatch()` with the same statement and new values |
| Readability | Quotes mixed with Java strings | SQL reads as SQL |

### Limits

- Placeholders only replace **values**. Table names, column names and `ASC`/`DESC` cannot be parameters. When they come from the user, validate them against a whitelist in Java.
- `Statement` is still fine for fixed SQL with no input, such as DDL in a setup script.

### Takeaways

- Never build SQL by concatenating user input.
- Use `PreparedStatement` for any query with values.
- Close `Connection`, `Statement` and `ResultSet` with try-with-resources.
