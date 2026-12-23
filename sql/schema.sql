CREATE DATABASE IF NOT EXISTS booknest_db;
USE booknest_db;

CREATE TABLE IF NOT EXISTS Books (
    book_id INT PRIMARY KEY AUTO_INCREMENT,
    title VARCHAR(150) NOT NULL,
    author VARCHAR(100) NOT NULL,
    available_copies INT NOT NULL
);

CREATE TABLE IF NOT EXISTS Students (
    user_id INT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(100) UNIQUE NOT NULL,
    department VARCHAR(50) DEFAULT 'General',
    password_hash VARCHAR(255) NOT NULL DEFAULT 'pass123'
) AUTO_INCREMENT = 101;

CREATE TABLE IF NOT EXISTS Librarians (
    user_id INT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(100) UNIQUE NOT NULL,
    employee_code VARCHAR(20) UNIQUE NOT NULL,
    password_hash VARCHAR(255) NOT NULL DEFAULT 'admin123'
) AUTO_INCREMENT = 501;

CREATE TABLE IF NOT EXISTS IssuedBooks (
    issue_id INT PRIMARY KEY AUTO_INCREMENT,
    book_id INT,
    student_id INT,
    issue_date DATE DEFAULT (CURRENT_DATE),
    return_date DATE NULL,
    FOREIGN KEY (book_id) REFERENCES Books(book_id),
    FOREIGN KEY (student_id) REFERENCES Students(user_id)
);

CREATE TABLE IF NOT EXISTS BookIssues (
    report_id INT PRIMARY KEY AUTO_INCREMENT,
    book_id INT,
    student_id INT,
    description TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'Open',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (book_id) REFERENCES Books(book_id),
    FOREIGN KEY (student_id) REFERENCES Students(user_id)
) AUTO_INCREMENT = 901;

INSERT IGNORE INTO Books (book_id, title, author, available_copies) VALUES
(1, 'Effective Java', 'Joshua Bloch', 3),
(2, 'Clean Code', 'Robert C. Martin', 2),
(3, 'Introduction to Algorithms', 'Thomas H. Cormen', 4),
(4, 'Database System Concepts', 'Abraham Silberschatz', 1);

INSERT IGNORE INTO Students (user_id, name, email, department, password_hash) VALUES
(101, 'Aarav Sharma', 'aarav@college.edu', 'Computer Science', 'pass123');

INSERT IGNORE INTO Librarians (user_id, name, email, employee_code, password_hash) VALUES
(501, 'Meera Nair', 'meera@booknest.org', 'LIB-01', 'admin123');
