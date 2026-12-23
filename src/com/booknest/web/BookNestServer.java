package com.booknest.web;

import com.booknest.db.DatabaseConnection;
import com.booknest.model.Book;
import com.booknest.model.Librarian;
import com.booknest.model.Student;
import com.booknest.service.AuthService;
import com.booknest.service.Library;
import com.booknest.util.DueDateReminderThread;
import com.booknest.util.TransactionLogger;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.*;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class BookNestServer {
    private static final int PORT = 8080;

    public static void main(String[] args) throws IOException {
        DueDateReminderThread reminder = new DueDateReminderThread();
        reminder.setDaemon(true);
        reminder.start();

        AuthService authService = new AuthService();
        Library library = new Library();

        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);

        // Health endpoint
        server.createContext("/api/health", exchange -> {
            if (handleCors(exchange)) return;
            boolean dbOk = false;
            String dbMsg = "OK";
            try (Connection conn = DatabaseConnection.getConnection()) {
                dbOk = conn != null && !conn.isClosed();
            } catch (SQLException e) {
                dbMsg = e.getMessage();
            }
            String json = String.format("{\"status\":\"ok\",\"database\":%b,\"message\":\"%s\"}", dbOk, escapeJson(dbMsg));
            sendJson(exchange, 200, json);
        });

        // Student Registration
        server.createContext("/api/register", exchange -> {
            if (handleCors(exchange)) return;
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"status\":\"error\",\"message\":\"Method not allowed\"}");
                return;
            }
            Map<String, String> body = parseJsonBody(readBody(exchange));
            String username = body.getOrDefault("username", body.get("name"));
            String email = body.get("email");
            String department = body.getOrDefault("department", "General");
            String password = body.get("password");

            AuthService.RegisterResult res = authService.registerStudent(username, email, department, password);
            if (res.success) {
                String json = String.format(
                    "{\"status\":\"success\",\"success\":true,\"studentId\":%d,\"userId\":%d,\"studentCode\":\"%s\",\"message\":\"%s\"}",
                    res.userId, res.userId, escapeJson(res.studentCode), escapeJson(res.message)
                );
                sendJson(exchange, 200, json);
            } else {
                String json = String.format(
                    "{\"status\":\"error\",\"success\":false,\"message\":\"%s\"}",
                    escapeJson(res.message)
                );
                sendJson(exchange, 400, json);
            }
        });

        // Student Login (supports both /api/login and /api/login/student)
        server.createContext("/api/login", exchange -> {
            if (handleCors(exchange)) return;
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"status\":\"error\",\"message\":\"Method not allowed\"}");
                return;
            }
            Map<String, String> body = parseJsonBody(readBody(exchange));
            String identifier = body.getOrDefault("identifier", body.getOrDefault("studentId", body.get("email")));
            String password = body.get("password");

            Student s = authService.authenticateStudent(identifier, password);
            if (s != null) {
                String json = String.format(
                    "{\"status\":\"success\",\"success\":true,\"role\":\"student\",\"studentId\":%d,\"userId\":%d,\"username\":\"%s\",\"name\":\"%s\",\"email\":\"%s\",\"department\":\"%s\"}",
                    s.getUserId(), s.getUserId(), escapeJson(s.getName()), escapeJson(s.getName()), escapeJson(s.getEmail()), escapeJson(s.getDepartment())
                );
                sendJson(exchange, 200, json);
            } else {
                sendJson(exchange, 401, "{\"status\":\"error\",\"success\":false,\"message\":\"Invalid Student ID, Username/Email, or Password.\"}");
            }
        });

        // Librarian Login (supports both /api/librarian/login and /api/login/librarian)
        server.createContext("/api/librarian/login", exchange -> {
            if (handleCors(exchange)) return;
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"status\":\"error\",\"message\":\"Method not allowed\"}");
                return;
            }
            Map<String, String> body = parseJsonBody(readBody(exchange));
            String identifier = body.getOrDefault("identifier", body.getOrDefault("employeeCode", body.get("email")));
            String password = body.get("password");

            Librarian lib = authService.authenticateLibrarian(identifier, password);
            if (lib != null) {
                String json = String.format(
                    "{\"status\":\"success\",\"success\":true,\"role\":\"librarian\",\"librarianId\":%d,\"code\":\"%s\",\"username\":\"%s\",\"name\":\"%s\",\"email\":\"%s\"}",
                    lib.getUserId(), escapeJson(lib.getEmployeeCode()), escapeJson(lib.getName()), escapeJson(lib.getName()), escapeJson(lib.getEmail())
                );
                sendJson(exchange, 200, json);
            } else {
                sendJson(exchange, 401, "{\"status\":\"error\",\"success\":false,\"message\":\"Invalid Librarian Code/Email or Password.\"}");
            }
        });

        // Books list & Add Book
        server.createContext("/api/books", exchange -> {
            if (handleCors(exchange)) return;
            String method = exchange.getRequestMethod().toUpperCase();
            if ("GET".equals(method)) {
                try {
                    List<Book> books = library.getAllBooks();
                    StringBuilder sb = new StringBuilder("[");
                    for (int i = 0; i < books.size(); i++) {
                        Book b = books.get(i);
                        if (i > 0) sb.append(",");
                        sb.append(String.format(
                            "{\"bookId\":%d,\"title\":\"%s\",\"author\":\"%s\",\"availableCopies\":%d}",
                            b.getBookId(), escapeJson(b.getTitle()), escapeJson(b.getAuthor()), b.getAvailableCopies()
                        ));
                    }
                    sb.append("]");
                    sendJson(exchange, 200, sb.toString());
                } catch (SQLException e) {
                    sendJson(exchange, 500, "{\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
                }
            } else if ("POST".equals(method)) {
                Map<String, String> body = parseJsonBody(readBody(exchange));
                String title = body.get("title");
                String author = body.get("author");
                int copies = Integer.parseInt(body.getOrDefault("copies", "1"));
                int newId = library.addBookAndReturnId(title, author, copies);
                if (newId > 0) {
                    sendJson(exchange, 200, String.format("{\"status\":\"success\",\"success\":true,\"bookId\":%d}", newId));
                } else {
                    sendJson(exchange, 500, "{\"status\":\"error\",\"success\":false,\"message\":\"Failed to add book.\"}");
                }
            } else {
                sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            }
        });

        // Borrow / Issue Book
        server.createContext("/api/issue", exchange -> {
            if (handleCors(exchange)) return;
            Map<String, String> body = parseJsonBody(readBody(exchange));
            int bookId = Integer.parseInt(body.getOrDefault("bookId", "0"));
            String rawStudent = body.getOrDefault("studentId", "0").toUpperCase().replace("STU-", "").trim();
            int studentId = Integer.parseInt(rawStudent);
            int borrowId = library.issueBookAndReturnId(bookId, studentId);
            if (borrowId > 0) {
                sendJson(exchange, 200, String.format("{\"status\":\"success\",\"success\":true,\"borrowId\":%d,\"message\":\"Book borrowed successfully!\"}", borrowId));
            } else {
                sendJson(exchange, 400, "{\"status\":\"error\",\"success\":false,\"message\":\"Book unavailable or invalid IDs.\"}");
            }
        });

        // Return Book
        server.createContext("/api/return", exchange -> {
            if (handleCors(exchange)) return;
            Map<String, String> body = parseJsonBody(readBody(exchange));
            int issueId = Integer.parseInt(body.getOrDefault("borrowId", body.getOrDefault("issueId", "0")));
            int bookId = Integer.parseInt(body.getOrDefault("bookId", "0"));
            String res = library.returnBookWeb(issueId, bookId);
            if ("OK".equals(res)) {
                sendJson(exchange, 200, "{\"status\":\"success\",\"success\":true,\"message\":\"Book returned successfully!\"}");
            } else {
                sendJson(exchange, 400, "{\"status\":\"error\",\"success\":false,\"message\":\"" + escapeJson(res) + "\"}");
            }
        });

        // Active & Historical Borrowed Books
        server.createContext("/api/issued", exchange -> {
            if (handleCors(exchange)) return;
            String sql = "SELECT i.issue_id, i.book_id, b.title, b.author, i.student_id, s.name AS student_name, i.issue_date, i.return_date " +
                         "FROM IssuedBooks i " +
                         "JOIN Books b ON i.book_id = b.book_id " +
                         "JOIN Students s ON i.student_id = s.user_id " +
                         "ORDER BY i.issue_id DESC";
            try (Connection conn = DatabaseConnection.getConnection();
                 Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(sql)) {
                StringBuilder sb = new StringBuilder("[");
                boolean first = true;
                while (rs.next()) {
                    if (!first) sb.append(",");
                    first = false;
                    String retDate = rs.getString("return_date");
                    sb.append(String.format(
                        "{\"borrowId\":%d,\"issueId\":%d,\"bookId\":%d,\"title\":\"%s\",\"author\":\"%s\",\"studentId\":%d,\"studentName\":\"%s\",\"borrowDate\":\"%s\",\"returned\":%b,\"returnDate\":%s}",
                        rs.getInt("issue_id"),
                        rs.getInt("issue_id"),
                        rs.getInt("book_id"),
                        escapeJson(rs.getString("title")),
                        escapeJson(rs.getString("author")),
                        rs.getInt("student_id"),
                        escapeJson(rs.getString("student_name")),
                        rs.getString("issue_date"),
                        retDate != null,
                        retDate == null ? "null" : "\"" + escapeJson(retDate) + "\""
                    ));
                }
                sb.append("]");
                sendJson(exchange, 200, sb.toString());
            } catch (SQLException e) {
                sendJson(exchange, 500, "{\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
            }
        });

        // Report Issue (POST /api/report-issue)
        server.createContext("/api/report-issue", exchange -> {
            if (handleCors(exchange)) return;
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"status\":\"error\",\"message\":\"Method not allowed\"}");
                return;
            }
            Map<String, String> body = parseJsonBody(readBody(exchange));
            int bookId = Integer.parseInt(body.getOrDefault("bookId", "0"));
            int studentId = Integer.parseInt(body.getOrDefault("studentId", "0"));
            String description = body.getOrDefault("description", "Issue reported");

            String sql = "INSERT INTO BookIssues (book_id, student_id, description, status) VALUES (?, ?, ?, 'Open')";
            try (Connection conn = DatabaseConnection.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                stmt.setInt(1, bookId);
                stmt.setInt(2, studentId);
                stmt.setString(3, description);
                stmt.executeUpdate();
                int reportId = 901;
                ResultSet rs = stmt.getGeneratedKeys();
                if (rs.next()) reportId = rs.getInt(1);
                TransactionLogger.log("REPORTED ISSUE #" + reportId + ": Book " + bookId + " by Student " + studentId);
                sendJson(exchange, 200, String.format("{\"status\":\"success\",\"reportId\":%d}", reportId));
            } catch (SQLException e) {
                sendJson(exchange, 500, "{\"status\":\"error\",\"message\":\"" + escapeJson(e.getMessage()) + "\"}");
            }
        });

        // List & Resolve Book Issues (GET /api/issues, POST /api/issues/resolve)
        server.createContext("/api/issues", exchange -> {
            if (handleCors(exchange)) return;
            String path = exchange.getRequestURI().getPath();
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod()) && path.endsWith("/resolve")) {
                Map<String, String> body = parseJsonBody(readBody(exchange));
                int reportId = Integer.parseInt(body.getOrDefault("reportId", "0"));
                try (Connection conn = DatabaseConnection.getConnection();
                     PreparedStatement stmt = conn.prepareStatement("UPDATE BookIssues SET status = 'Resolved' WHERE report_id = ?")) {
                    stmt.setInt(1, reportId);
                    stmt.executeUpdate();
                    sendJson(exchange, 200, "{\"status\":\"success\"}");
                } catch (SQLException e) {
                    sendJson(exchange, 500, "{\"status\":\"error\",\"message\":\"" + escapeJson(e.getMessage()) + "\"}");
                }
                return;
            }

            String sql = "SELECT bi.report_id, bi.book_id, b.title AS book_title, bi.student_id, s.name AS student_name, bi.description, bi.status " +
                         "FROM BookIssues bi " +
                         "LEFT JOIN Books b ON bi.book_id = b.book_id " +
                         "LEFT JOIN Students s ON bi.student_id = s.user_id " +
                         "ORDER BY bi.report_id DESC";
            try (Connection conn = DatabaseConnection.getConnection();
                 Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(sql)) {
                StringBuilder sb = new StringBuilder("[");
                boolean first = true;
                while (rs.next()) {
                    if (!first) sb.append(",");
                    first = false;
                    int bId = rs.getInt("book_id");
                    String bTitle = rs.getString("book_title");
                    String sName = rs.getString("student_name");
                    sb.append(String.format(
                        "{\"reportId\":%d,\"bookId\":%d,\"bookTitle\":\"%s\",\"studentId\":%d,\"studentName\":\"%s\",\"description\":\"%s\",\"status\":\"%s\"}",
                        rs.getInt("report_id"),
                        bId,
                        escapeJson(bTitle != null ? bTitle : "Book #" + bId),
                        rs.getInt("student_id"),
                        escapeJson(sName != null ? sName : "Student"),
                        escapeJson(rs.getString("description")),
                        escapeJson(rs.getString("status"))
                    ));
                }
                sb.append("]");
                sendJson(exchange, 200, sb.toString());
            } catch (SQLException e) {
                sendJson(exchange, 500, "{\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
            }
        });

        // Serve Frontend static files directly at http://localhost:8080/
        server.createContext("/", exchange -> {
            String reqPath = exchange.getRequestURI().getPath();
            if ("/".equals(reqPath)) reqPath = "/index.html";
            Path filePath = Paths.get("Frontend" + reqPath).normalize();
            if (!filePath.startsWith(Paths.get("Frontend")) || !Files.exists(filePath) || Files.isDirectory(filePath)) {
                String msg = "404 Not Found";
                exchange.sendResponseHeaders(404, msg.length());
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(msg.getBytes(StandardCharsets.UTF_8));
                }
                return;
            }
            String contentType = "text/plain";
            if (reqPath.endsWith(".html")) contentType = "text/html; charset=UTF-8";
            else if (reqPath.endsWith(".css")) contentType = "text/css; charset=UTF-8";
            else if (reqPath.endsWith(".js")) contentType = "application/javascript; charset=UTF-8";

            byte[] bytes = Files.readAllBytes(filePath);
            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        server.setExecutor(null);
        server.start();
        System.out.println("====================================================");
        System.out.println(" BookNest Auth & Library API running on http://localhost:" + PORT);
        System.out.println(" Open http://localhost:" + PORT + " in your browser!");
        System.out.println("====================================================");
    }

    private static boolean handleCors(HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return true;
        }
        return false;
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(exchange.getRequestBody(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }

    private static Map<String, String> parseJsonBody(String json) {
        Map<String, String> map = new HashMap<>();
        if (json == null || json.isEmpty()) return map;
        Pattern p = Pattern.compile("\"([^\"]+)\"\\s*:\\s*(?:\"([^\"]*)\"|(-?\\d+(?:\\.\\d+)?|true|false|null))");
        Matcher m = p.matcher(json);
        while (m.find()) {
            String key = m.group(1);
            String val = m.group(2) != null ? m.group(2) : m.group(3);
            if (!"null".equals(val)) {
                map.put(key, val);
            }
        }
        return map;
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", " ")
                .replace("\r", " ");
    }
}
