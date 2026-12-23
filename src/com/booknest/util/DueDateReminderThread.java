package com.booknest.util;

import com.booknest.db.DatabaseConnection;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class DueDateReminderThread extends Thread {
    @Override
    public void run() {
        String sql = "SELECT issue_id, student_id, book_id FROM IssuedBooks " +
                     "WHERE return_date IS NULL AND DATEDIFF(CURRENT_DATE, issue_date) > 14";
        try (Connection conn = DatabaseConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                System.out.println("[REMINDER] Overdue Alert -> Issue ID: " + rs.getInt("issue_id") +
                                   " | Student ID: " + rs.getInt("student_id"));
            }
        } catch (SQLException e) {
            System.err.println("[Reminder Thread Error] " + e.getMessage());
        }
    }
}
