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

## Connection pooling

### Experiment

`PoolingBenchmark` starts N threads at the same moment (a `CountDownLatch`). Each thread borrows a
connection, runs `SELECT pg_sleep(1)` once and closes it. The same workload runs twice:

1. `SingleConnectionDataSource`: my own `DataSource` that opens one physical connection and returns it
   on every `getConnection()`. It hands out a proxy whose `close()` does nothing, otherwise the first
   thread that closes it would break every other thread.
2. HikariCP with `maximumPoolSize = minimumIdle = POOL_SIZE`.

```bash
set -a; source .env; set +a
./mvnw -q compile exec:java -Dexec.mainClass=com.jdbcpractice.pooling.PoolingBenchmark -Dexec.args="20 10"
```

### Results (PostgreSQL 17 in Docker, local machine, 2026-12-21)

| Threads | Data source | Connections | Total time | Expected |
|---|---|---|---|---|
| 20 | Single shared connection | 1 | 20.18 s | 20 × 1 s |
| 20 | HikariCP, pool warmed up | 10 | 2.02 s | 2 waves × 1 s |
| 20 | HikariCP, pool warmed up | 20 | 1.01 s | 1 wave × 1 s |
| 20 | HikariCP, pool still filling (first version of the benchmark) | 10 | 2.38 s | — |
| 20 | HikariCP, pool still filling (first version of the benchmark) | 20 | 1.88 s | — |

### Why the results differ

- **One connection serializes everything.** A JDBC connection runs one statement at a time, so 20
  threads queue behind it: total ≈ threads × query time, no matter how many threads there are.
- **A pool runs up to `POOL_SIZE` statements in parallel.** Total ≈ ⌈threads / pool size⌉ × query time.
  Threads beyond the pool size wait for a connection to be returned (`close()` returns it to the pool).
- **Opening a connection is expensive.** Each one needs a TCP connection, authentication and a new
  PostgreSQL backend process. In the first version Hikari was still opening its idle connections in the
  background while the timing ran; that added about 0.4–0.9 s. Waiting for a full pool
  (`awaitFullPool`) removed it. That cost is exactly what a pool saves on every request.
- **The shared connection is not fair.** With one connection the "fastest" thread varied between 4 s
  and 19 s across runs: the driver's internal lock does not serve threads in arrival order, and a
  thread's `close()` can wait behind other threads' queries.

### Pooling: why, advantages and disadvantages

**Why.** Opening a physical connection per request is slow and unbounded; sharing one connection
removes the opening cost but serializes all work. A pool keeps a bounded set of open connections and
lends them out.

**Advantages**
- Reuses connections, so requests skip TCP, authentication and backend start-up.
- Allows real parallelism up to the pool size.
- Caps the load on the database (`max_connections`) instead of opening one connection per thread.
- Adds operational features: connection validation, timeouts, leak detection and metrics.

**Disadvantages**
- Sizing matters: too small and threads wait (`connectionTimeout`); too large and the database is
  overloaded by processes and context switches. Bigger is not faster once the database is the bottleneck.
- Idle connections hold memory on both sides even when there is no traffic.
- Session state (transaction isolation, `search_path`, temporary tables) can leak between borrowers
  if code changes it and does not reset it.
- One more dependency and configuration surface; a connection not closed is a leak that empties the pool.
