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

## Project structure

```text
src/main/java/com/jdbcpractice/injection/SqlInjectionDemo.java
JDBC_NOTES.md   # findings and comparisons
```
