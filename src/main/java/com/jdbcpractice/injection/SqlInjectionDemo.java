package com.jdbcpractice.injection;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Compares Statement and PreparedStatement with the same user input.
 * Uses the people table of the countries practice database (read-only queries).
 */
public final class SqlInjectionDemo {

    private SqlInjectionDemo() {
    }

    public static void main(String[] args) throws SQLException {
        String url = requiredEnv("DB_URL");
        String user = requiredEnv("DB_USER");
        String password = requiredEnv("DB_PASSWORD");

        String[] inputs = {
            "Maria Garcia",                                    // normal input
            "' OR '1'='1",                                     // always-true condition
            "' UNION SELECT id, name FROM countries --",       // reads another table
        };

        try (Connection connection = DriverManager.getConnection(url, user, password)) {
            for (String input : inputs) {
                System.out.println("Input: " + input);
                System.out.println("  Statement         -> " + findByNameUnsafe(connection, input));
                System.out.println("  PreparedStatement -> " + findByNameSafe(connection, input));
                System.out.println();
            }
        }
    }

    // UNSAFE: the input is concatenated into the SQL text, so it can change the query itself.
    static List<String> findByNameUnsafe(Connection connection, String name) throws SQLException {
        String sql = "SELECT id, full_name FROM people WHERE full_name = '" + name + "'";
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            return readRows(resultSet);
        }
    }

    // SAFE: the SQL text is fixed; the input is sent separately as a value for the ? placeholder.
    static List<String> findByNameSafe(Connection connection, String name) throws SQLException {
        String sql = "SELECT id, full_name FROM people WHERE full_name = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);
            try (ResultSet resultSet = statement.executeQuery()) {
                return readRows(resultSet);
            }
        }
    }

    private static List<String> readRows(ResultSet resultSet) throws SQLException {
        List<String> rows = new ArrayList<>();
        while (resultSet.next()) {
            rows.add(resultSet.getInt("id") + ":" + resultSet.getString("full_name"));
        }
        return rows;
    }

    private static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing environment variable " + name);
        }
        return value;
    }
}
