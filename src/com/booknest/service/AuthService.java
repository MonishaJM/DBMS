package com.booknest.service;

import com.booknest.db.DatabaseConnection;
import com.booknest.model.Librarian;
import com.booknest.model.Student;
import com.booknest.util.TransactionLogger;
import java.sql.*;

public class AuthService {

    public static class RegisterResult {
        public final boolean success;
        public final int userId;
        public final String studentCode;
        public final String message;

        public RegisterResult(boolean success, int userId, String studentCode, String message) {
            this.success = success;
            this.userId = userId;
            this.studentCode = studentCode;
            this.message = message;
        }
    }

    public AuthService() {
        ensureSchemaColumns();
    }

    private void ensureSchemaColumns() {
        try (Connection conn = DatabaseConnection.getConnection();
             Statement stmt = conn.createStatement()) {
            try {
                stmt.executeUpdate("ALTER TABLE Students ADD COLUMN password_hash VARCHAR(255) NOT NULL DEFAULT 'pass123'");
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate("ALTER TABLE Students MODIFY department VARCHAR(50) DEFAULT 'General'");
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate("ALTER TABLE Students MODIFY user_id INT AUTO_INCREMENT");
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate("ALTER TABLE Librarians ADD COLUMN password_hash VARCHAR(255) NOT NULL DEFAULT 'admin123'");
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate(
                    "INSERT INTO Librarians (user_id, name, email, employee_code, password_hash) " +
                    "VALUES (501, 'Meera Nair', 'meera@booknest.org', 'LIB-01', 'admin123') " +
                    "ON DUPLICATE KEY UPDATE employee_code = 'LIB-01', password_hash = 'admin123'"
                );
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS BookIssues (" +
                    "report_id INT PRIMARY KEY AUTO_INCREMENT, " +
                    "book_id INT, " +
                    "student_id INT, " +
                    "description TEXT NOT NULL, " +
                    "status VARCHAR(20) NOT NULL DEFAULT 'Open', " +
                    "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, " +
                    "FOREIGN KEY (book_id) REFERENCES Books(book_id), " +
                    "FOREIGN KEY (student_id) REFERENCES Students(user_id)" +
                    ") AUTO_INCREMENT = 901"
                );
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate("UPDATE Students SET password_hash = 'pass123' WHERE user_id = 101 AND password_hash = '1234'");
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate("INSERT IGNORE INTO Books (book_id, title, author, available_copies) VALUES " +
                    "(3, 'Introduction to Algorithms', 'Thomas H. Cormen', 4), " +
                    "(4, 'Database System Concepts', 'Abraham Silberschatz', 1)");
            } catch (SQLException ignored) {}
        } catch (SQLException e) {
            System.err.println("[Schema Check Warning] " + e.getMessage());
        }
    }

    public RegisterResult registerStudent(String name, String email, String department, String password) {
        if (name == null || name.trim().isEmpty() || email == null || email.trim().isEmpty() || password == null || password.isEmpty()) {
            return new RegisterResult(false, -1, null, "Username, email, and password are required.");
        }

        String dept = (department == null || department.trim().isEmpty()) ? "General" : department.trim();
        String cleanEmail = email.trim().toLowerCase();
        String cleanName = name.trim();

        try (Connection conn = DatabaseConnection.getConnection()) {
            try (PreparedStatement checkStmt = conn.prepareStatement("SELECT user_id FROM Students WHERE LOWER(email) = ?")) {
                checkStmt.setString(1, cleanEmail);
                ResultSet rs = checkStmt.executeQuery();
                if (rs.next()) {
                    int existingId = rs.getInt("user_id");
                    return new RegisterResult(false, existingId, String.valueOf(existingId),
                        "This Email ID is already registered (Your Student ID is " + existingId + ").");
                }
            }

            int nextId = 101;
            try (Statement maxStmt = conn.createStatement();
                 ResultSet rs = maxStmt.executeQuery("SELECT COALESCE(MAX(user_id), 100) + 1 AS next_id FROM Students")) {
                if (rs.next()) {
                    nextId = Math.max(101, rs.getInt("next_id"));
                }
            }

            String insertSql = "INSERT INTO Students (user_id, name, email, department, password_hash) VALUES (?, ?, ?, ?, ?)";
            try (PreparedStatement insertStmt = conn.prepareStatement(insertSql)) {
                insertStmt.setInt(1, nextId);
                insertStmt.setString(2, cleanName);
                insertStmt.setString(3, cleanEmail);
                insertStmt.setString(4, dept);
                insertStmt.setString(5, password);
                insertStmt.executeUpdate();
            }

            System.out.println("REGISTERED STUDENT: ID " + nextId + " (" + cleanEmail + ")");
            TransactionLogger.log("REGISTERED STUDENT: ID " + nextId + " - " + cleanEmail);
            return new RegisterResult(true, nextId, String.valueOf(nextId), "Registration successful! Your Student ID is " + nextId);

        } catch (SQLException e) {
            System.err.println("Registration failed: " + e.getMessage());
            return new RegisterResult(false, -1, null, "Database Error: " + e.getMessage());
        }
    }

    public Student authenticateStudent(String identifier, String password) {
        if (identifier == null || password == null) return null;
        String cleanId = identifier.trim();
        String numericPart = cleanId.toUpperCase().startsWith("STU-") ? cleanId.substring(4).trim() : cleanId;

        Integer parsedId = null;
        try {
            parsedId = Integer.parseInt(numericPart);
        } catch (NumberFormatException ignored) {}

        String sql = (parsedId != null)
            ? "SELECT user_id, name, email, department, password_hash FROM Students WHERE user_id = ? OR LOWER(email) = LOWER(?) OR LOWER(name) = LOWER(?)"
            : "SELECT user_id, name, email, department, password_hash FROM Students WHERE LOWER(email) = LOWER(?) OR LOWER(name) = LOWER(?)";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            if (parsedId != null) {
                stmt.setInt(1, parsedId);
                stmt.setString(2, cleanId);
                stmt.setString(3, cleanId);
            } else {
                stmt.setString(1, cleanId);
                stmt.setString(2, cleanId);
            }

            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                String storedPass = rs.getString("password_hash");
                if (storedPass != null && storedPass.equals(password)) {
                    return new Student(
                        rs.getInt("user_id"),
                        rs.getString("name"),
                        rs.getString("email"),
                        rs.getString("department")
                    );
                }
            }
        } catch (SQLException e) {
            System.err.println("Student login error: " + e.getMessage());
        }
        return null;
    }

    public Librarian authenticateLibrarian(String identifier, String password) {
        if (identifier == null || password == null) return null;
        String cleanId = identifier.trim();

        String sql = "SELECT user_id, name, email, employee_code, password_hash FROM Librarians " +
                     "WHERE UPPER(employee_code) = UPPER(?) OR LOWER(email) = LOWER(?)";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cleanId);
            stmt.setString(2, cleanId);

            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                String storedPass = rs.getString("password_hash");
                if (storedPass != null && storedPass.equals(password)) {
                    return new Librarian(
                        rs.getInt("user_id"),
                        rs.getString("name"),
                        rs.getString("email"),
                        rs.getString("employee_code")
                    );
                }
            }
        } catch (SQLException e) {
            System.err.println("Librarian login error: " + e.getMessage());
        }
        return null;
    }
}
