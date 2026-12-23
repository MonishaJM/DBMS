package com.booknest.model;

public class Librarian extends User {
    private String employeeCode;

    public Librarian(int userId, String name, String email, String employeeCode) {
        super(userId, name, email);
        this.employeeCode = employeeCode;
    }

    public String getEmployeeCode() { return employeeCode; }

    @Override
    public void displayRole() {
        System.out.println("Role: Librarian | Name: " + name + " | Code: " + employeeCode);
    }
}
