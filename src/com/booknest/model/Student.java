package com.booknest.model;

public class Student extends User {
    private String department;

    public Student(int userId, String name, String email, String department) {
        super(userId, name, email);
        this.department = department;
    }

    public String getDepartment() { return department; }

    @Override
    public void displayRole() {
        System.out.println("Role: Student | Name: " + name + " | Dept: " + department);
    }
}
