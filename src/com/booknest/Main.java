package com.booknest;

import com.booknest.model.Librarian;
import com.booknest.model.Student;
import com.booknest.model.User;
import com.booknest.service.Library;
import com.booknest.util.DueDateReminderThread;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        DueDateReminderThread reminder = new DueDateReminderThread();
        reminder.setDaemon(true);
        reminder.start();

        User librarian = new Librarian(501, "Meera Nair", "meera@booknest.org", "LIB-01");
        User student = new Student(101, "Aarav Sharma", "aarav@college.edu", "Computer Science");
        librarian.displayRole();
        student.displayRole();

        Library library = new Library();
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.println("\n--- BookNest Menu ---");
            System.out.println("1. Add Book\n2. Search Book by ID\n3. Search Book by Title\n4. Issue Book\n5. Return Book\n6. Exit");
            System.out.print("Choose option: ");
            int choice = scanner.nextInt();
            scanner.nextLine();

            switch (choice) {
                case 1:
                    System.out.print("Title: ");
                    String title = scanner.nextLine();
                    System.out.print("Author: ");
                    String author = scanner.nextLine();
                    System.out.print("Copies: ");
                    int copies = scanner.nextInt();
                    library.addBook(title, author, copies);
                    break;
                case 2:
                    System.out.print("Enter Book ID: ");
                    library.searchBook(scanner.nextInt());
                    break;
                case 3:
                    System.out.print("Enter Title Keyword: ");
                    library.searchBook(scanner.nextLine());
                    break;
                case 4:
                    System.out.print("Enter Book ID: ");
                    int bId = scanner.nextInt();
                    System.out.print("Enter Student ID: ");
                    int sId = scanner.nextInt();
                    library.issueBook(bId, sId);
                    break;
                case 5:
                    System.out.print("Enter Issue ID: ");
                    int iId = scanner.nextInt();
                    System.out.print("Enter Book ID: ");
                    int retBookId = scanner.nextInt();
                    library.returnBook(iId, retBookId);
                    break;
                case 6:
                    System.out.println("Exiting BookNest.");
                    scanner.close();
                    return;
                default:
                    System.out.println("Invalid option.");
            }
        }
    }
}
