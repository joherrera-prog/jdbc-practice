package com.jdbcpractice.pooling;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;

/**
 * Runs the same workload (N threads, each executing SELECT pg_sleep(1) once) against
 * a single shared connection and against a HikariCP pool, and prints the total time.
 *
 * Usage: ./mvnw -q compile exec:java -Dexec.mainClass=com.jdbcpractice.pooling.PoolingBenchmark
 *        -Dexec.args="THREADS POOL_SIZE"   (defaults: 20 10)
 */
public final class PoolingBenchmark {

    private static final String LONG_QUERY = "SELECT pg_sleep(1)";

    private PoolingBenchmark() {
    }

    public static void main(String[] args) throws Exception {
        int threads = args.length > 0 ? Integer.parseInt(args[0]) : 20;
        int poolSize = args.length > 1 ? Integer.parseInt(args[1]) : 10;
        String url = requiredEnv("DB_URL");
        String user = requiredEnv("DB_USER");
        String password = requiredEnv("DB_PASSWORD");

        System.out.printf("Workload: %d threads, each runs \"%s\" once%n%n", threads, LONG_QUERY);

        try (SingleConnectionDataSource single = new SingleConnectionDataSource(url, user, password)) {
            report("Single shared connection", 1, run(single, threads));
        }

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(url);
        config.setUsername(user);
        config.setPassword(password);
        config.setMaximumPoolSize(poolSize);
        config.setMinimumIdle(poolSize);
        config.setPoolName("benchmark-pool");
        try (HikariDataSource pool = new HikariDataSource(config)) {
            awaitFullPool(pool.getHikariPoolMXBean(), poolSize);
            report("HikariCP pool", poolSize, run(pool, threads));
        }
    }

    // Start all threads at the same moment and wait until every query has finished.
    private static Result run(DataSource dataSource, int threads) throws Exception {
        warmUp(dataSource);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Long>> tasks = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            tasks.add(executor.submit(() -> {
                start.await();
                long begin = System.nanoTime();
                try (Connection connection = dataSource.getConnection();
                     PreparedStatement statement = connection.prepareStatement(LONG_QUERY)) {
                    statement.execute();
                }
                return System.nanoTime() - begin;
            }));
        }
        long begin = System.nanoTime();
        start.countDown();
        long slowest = 0;
        long fastest = Long.MAX_VALUE;
        for (Future<Long> task : tasks) {
            long elapsed = task.get();
            slowest = Math.max(slowest, elapsed);
            fastest = Math.min(fastest, elapsed);
        }
        long total = System.nanoTime() - begin;
        executor.shutdown();
        return new Result(Duration.ofNanos(total), Duration.ofNanos(fastest), Duration.ofNanos(slowest));
    }

    // Open the connections before timing so both runs measure only the workload.
    private static void warmUp(DataSource dataSource) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.isValid(5);
        }
    }

    // Hikari opens idle connections in the background; wait so the timing excludes that cost.
    private static void awaitFullPool(HikariPoolMXBean pool, int size) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (pool.getTotalConnections() < size) {
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("Pool did not open " + size + " connections in 30s");
            }
            Thread.sleep(20);
        }
    }

    private static void report(String name, int connections, Result result) {
        System.out.printf("%-26s connections=%-3d total=%6.2fs  fastest thread=%5.2fs  slowest thread=%5.2fs%n",
                name, connections, seconds(result.total()), seconds(result.fastest()),
                seconds(result.slowest()));
    }

    private static double seconds(Duration duration) {
        return duration.toMillis() / 1000.0;
    }

    private static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing environment variable " + name);
        }
        return value;
    }

    private record Result(Duration total, Duration fastest, Duration slowest) {
    }
}
