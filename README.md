# jdbc-practice

JDBC exercises for Module 4 (Grid Dynamics Java internship):

1. `Statement` vs `PreparedStatement` with a SQL injection example.
2. Connection pooling with a multi-threaded workload (coming next).

## Requirements

- Java 21 (`./mvnw -v` must show 21)
- The PostgreSQL database from [countries-sql](https://github.com/joherrera-prog/countries-sql) running in Docker (`countries-postgres`, host port 5433). This project only reads its `people` and `countries` tables.

## Setup

```bash
cp .env.example .env   # then fill in the same user and password as countries-sql
```

## Run the SQL injection demo

```bash
set -a; source .env; set +a   # export the variables in .env to this shell
./mvnw -q compile exec:java
```

## Run the connection pooling benchmark

```bash
set -a; source .env; set +a
./mvnw -q compile exec:java -Dexec.mainClass=com.jdbcpractice.pooling.PoolingBenchmark -Dexec.args="20 10"
```

Arguments: number of threads and HikariCP pool size (defaults: 20 and 10). Each thread runs
`SELECT pg_sleep(1)` once; the program prints the total time with a single shared connection and
with the pool. Results and analysis are in `JDBC_NOTES.md`.

## Project structure

```text
src/main/java/com/jdbcpractice/injection/SqlInjectionDemo.java
src/main/java/com/jdbcpractice/pooling/SingleConnectionDataSource.java
src/main/java/com/jdbcpractice/pooling/PoolingBenchmark.java
JDBC_NOTES.md   # findings and comparisons
```
