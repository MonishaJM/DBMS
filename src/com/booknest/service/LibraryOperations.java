package com.booknest.service;

public interface LibraryOperations {
    void issueBook(int bookId, int studentId);
    void returnBook(int issueId, int bookId);
}
