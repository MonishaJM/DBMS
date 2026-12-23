package com.booknest.service;

import com.booknest.db.DatabaseConnection;
import com.booknest.model.Book;
import com.booknest.util.TransactionLogger;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class Library implements LibraryOperations {

    public List<Book> getAllBooks() throws SQLException {
        List<Book> list = new ArrayList<>();
        String sql = "SELECT book_id, title, author, available_copies FROM Books ORDER BY book_id ASC";
        try (Connection conn = DatabaseConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                list.add(new Book(
                    rs.getInt("book_id"),
                    rs.getString("title"),
                    rs.getString("author"),
                    rs.getInt("available_copies")
                ));
            }
        }
        return list;
    }

    public int addBookAndReturnId(String title, String author, int copies) {
        String sql = "INSERT INTO Books (title, author, available_copies) VALUES (?, ?, ?)";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            stmt.setString(1, title);
            stmt.setString(2, author);
            stmt.setInt(3, copies);
            stmt.executeUpdate();
            int newId = -1;
            ResultSet rs = stmt.getGeneratedKeys();
            if (rs.next()) {
                newId = rs.getInt(1);
            }
            System.out.println("Book added: " + title + " (ID: " + newId + ")");
            TransactionLogger.log("ADDED BOOK: " + title);
            return newId;
        } catch (SQLException e) {
            e.printStackTrace();
            return -1;
        }
    }

    public boolean addBook(String title, String author, int copies) {
        return addBookAndReturnId(title, author, copies) > 0;
    }

    public void searchBook(int bookId) {
        String sql = "SELECT * FROM Books WHERE book_id = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, bookId);
            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                Book b = new Book(rs.getInt("book_id"), rs.getString("title"),
                                  rs.getString("author"), rs.getInt("available_copies"));
                System.out.println("Found: " + b);
            } else {
                System.out.println("No book found with ID: " + bookId);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public void searchBook(String titleKeyword) {
        String sql = "SELECT * FROM Books WHERE title LIKE ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, "%" + titleKeyword + "%");
            ResultSet rs = stmt.executeQuery();
            boolean found = false;
            while (rs.next()) {
                found = true;
                Book b = new Book(rs.getInt("book_id"), rs.getString("title"),
                                  rs.getString("author"), rs.getInt("available_copies"));
                System.out.println("Found: " + b);
            }
            if (!found) {
                System.out.println("No books matching: " + titleKeyword);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    @Override
    public void issueBook(int bookId, int studentId) {
        issueBookWeb(bookId, studentId);
    }

    public int issueBookAndReturnId(int bookId, int studentId) {
        String checkSql = "SELECT available_copies FROM Books WHERE book_id = ?";
        String issueSql = "INSERT INTO IssuedBooks (book_id, student_id) VALUES (?, ?)";
        String updateSql = "UPDATE Books SET available_copies = available_copies - 1 WHERE book_id = ?";

        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);

            try (PreparedStatement checkStmt = conn.prepareStatement(checkSql)) {
                checkStmt.setInt(1, bookId);
                ResultSet rs = checkStmt.executeQuery();
                if (!rs.next() || rs.getInt("available_copies") <= 0) {
                    return -1;
                }
            }

            try (PreparedStatement issueStmt = conn.prepareStatement(issueSql, Statement.RETURN_GENERATED_KEYS);
                 PreparedStatement updateStmt = conn.prepareStatement(updateSql)) {
                issueStmt.setInt(1, bookId);
                issueStmt.setInt(2, studentId);
                issueStmt.executeUpdate();

                int issueId = 1;
                ResultSet keys = issueStmt.getGeneratedKeys();
                if (keys.next()) {
                    issueId = keys.getInt(1);
                }

                updateStmt.setInt(1, bookId);
                updateStmt.executeUpdate();

                conn.commit();
                TransactionLogger.log("ISSUED: Book " + bookId + " to Student " + studentId);
                return issueId;
            } catch (SQLException ex) {
                conn.rollback();
                ex.printStackTrace();
                return -1;
            }
        } catch (SQLException e) {
            e.printStackTrace();
            return -1;
        }
    }

    public String issueBookWeb(int bookId, int studentId) {
        int id = issueBookAndReturnId(bookId, studentId);
        return id > 0 ? "OK" : "Book unavailable or invalid Student/Book ID.";
    }

    @Override
    public void returnBook(int issueId, int bookId) {
        returnBookWeb(issueId, bookId);
    }

    public String returnBookWeb(int issueId, int bookId) {
        String findBookSql = "SELECT book_id FROM IssuedBooks WHERE issue_id = ? AND return_date IS NULL";
        String returnSql = "UPDATE IssuedBooks SET return_date = CURRENT_DATE WHERE issue_id = ? AND return_date IS NULL";
        String updateSql = "UPDATE Books SET available_copies = available_copies + 1 WHERE book_id = ?";

        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            int actualBookId = bookId;
            if (actualBookId <= 0) {
                try (PreparedStatement findStmt = conn.prepareStatement(findBookSql)) {
                    findStmt.setInt(1, issueId);
                    ResultSet rs = findStmt.executeQuery();
                    if (!rs.next()) {
                        return "Invalid Issue ID or book already returned.";
                    }
                    actualBookId = rs.getInt("book_id");
                }
            }

            try (PreparedStatement returnStmt = conn.prepareStatement(returnSql);
                 PreparedStatement updateStmt = conn.prepareStatement(updateSql)) {
                returnStmt.setInt(1, issueId);
                int rows = returnStmt.executeUpdate();

                if (rows > 0) {
                    updateStmt.setInt(1, actualBookId);
                    updateStmt.executeUpdate();
                    conn.commit();
                    TransactionLogger.log("RETURNED: Issue ID " + issueId + " (Book " + actualBookId + ")");
                    return "OK";
                } else {
                    conn.rollback();
                    return "Invalid Issue ID or book already returned.";
                }
            } catch (SQLException ex) {
                conn.rollback();
                return "Database error returning book: " + ex.getMessage();
            }
        } catch (SQLException e) {
            return "Connection error: " + e.getMessage();
        }
    }
}
