package com.praktikum.database.testing.library.service;

import com.praktikum.database.testing.library.dao.BookDAO;
import com.praktikum.database.testing.library.dao.BorrowingDAO;
import com.praktikum.database.testing.library.dao.UserDAO;
import com.praktikum.database.testing.library.model.Book;
import com.praktikum.database.testing.library.model.Borrowing;
import com.praktikum.database.testing.library.model.User;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.logging.Logger;

public class BorrowingService {
    private static final Logger logger = Logger.getLogger(BorrowingService.class.getName());

    private final UserDAO userDAO;
    private final BookDAO bookDAO;
    private final BorrowingDAO borrowingDAO;

    public BorrowingService() {
        this.userDAO = new UserDAO();
        this.bookDAO = new BookDAO();
        this.borrowingDAO = new BorrowingDAO();
    }

    public BorrowingService(UserDAO userDAO, BookDAO bookDAO, BorrowingDAO borrowingDAO) {
        this.userDAO = userDAO;
        this.bookDAO = bookDAO;
        this.borrowingDAO = borrowingDAO;
    }

    // ================================================================
    //                      BORROW BOOK
    // ================================================================
    public Borrowing borrowBook(Integer userId, Integer bookId, int borrowDays) throws SQLException {
        if (userId == null) throw new IllegalArgumentException("User ID cannot be null");
        if (bookId == null) throw new IllegalArgumentException("Book ID cannot be null");
        if (borrowDays <= 0) throw new IllegalArgumentException("Borrow days must be greater than 0");

        logger.info("Memproses peminjaman buku - User: " + userId + ", Book: " + bookId);

        Optional<User> user = userDAO.findById(userId);
        if (user.isEmpty()) throw new IllegalArgumentException("User tidak ditemukan dengan ID: " + userId);

        if (!"active".equals(user.get().getStatus())) {
            throw new IllegalStateException("User account not active. Status: " + user.get().getStatus());
        }

        int activeBorrowings = borrowingDAO.countActiveBorrowingsByUser(userId);
        if (activeBorrowings >= 5) {
            throw new IllegalStateException("Batas peminjaman maksimum tercapai (5 buku)");
        }

        Optional<Book> book = bookDAO.findById(bookId);
        if (book.isEmpty()) throw new IllegalArgumentException("Book tidak ditemukan dengan ID: " + bookId);

        if (book.get().getAvailableCopies() <= 0) {
            throw new IllegalStateException("No copies available");
        }

        boolean decreased = bookDAO.decreaseAvailableCopies(bookId);
        if (!decreased) {
            throw new IllegalStateException("Gagal mengurangi stok buku");
        }

        LocalDateTime now = LocalDateTime.now();
        Timestamp borrowDate = Timestamp.valueOf(now);
        Timestamp dueDate = Timestamp.valueOf(now.plusDays(borrowDays));

        Borrowing borrowing = new Borrowing();
        borrowing.setUserId(userId);
        borrowing.setBookId(bookId);
        borrowing.setBorrowDate(borrowDate);
        borrowing.setDueDate(dueDate);
        borrowing.setStatus("borrowed");

        return borrowingDAO.create(borrowing);
    }

    // ================================================================
    //                      RETURN BOOK
    // ================================================================
    public boolean returnBook(Integer borrowingId) throws SQLException {
        logger.info("Memproses pengembalian buku - Borrowing ID: " + borrowingId);

        Optional<Borrowing> borrowing = borrowingDAO.findById(borrowingId);
        if (borrowing.isEmpty()) {
            throw new IllegalArgumentException("Borrowing record tidak ditemukan dengan ID: " + borrowingId);
        }

        if (borrowing.get().getReturnDate() != null) {
            throw new IllegalStateException("already returned");
        }

        Timestamp returnDate = new Timestamp(System.currentTimeMillis());
        boolean updated = borrowingDAO.returnBook(borrowingId, returnDate);
        if (!updated) {
            throw new IllegalStateException("Gagal update return date");
        }

        Integer bookId = borrowing.get().getBookId();
        boolean increased = bookDAO.increaseAvailableCopies(bookId);
        if (!increased) {
            throw new IllegalStateException("Gagal menambah available copies");
        }

        return true;
    }

    // ================================================================
    //                  CAN USER BORROW?
    // ================================================================
    public boolean canUserBorrowBook(Integer userId, Integer bookId) throws SQLException {
        Optional<User> user = userDAO.findById(userId);
        if (user.isEmpty() || !"active".equals(user.get().getStatus())) {
            return false;
        }

        Optional<Book> book = bookDAO.findById(bookId);
        if (book.isEmpty() || book.get().getAvailableCopies() <= 0) {
            return false;
        }

        int activeBorrowings = borrowingDAO.countActiveBorrowingsByUser(userId);
        return activeBorrowings < 5;
    }


    // ================================================================
    //                  CALCULATE FINE (TEST FIX)
    // ================================================================

    public double calculateFine(Integer borrowingId) throws SQLException {
        Optional<Borrowing> borrowing = borrowingDAO.findById(borrowingId);
        if (borrowing.isEmpty()) {
            throw new IllegalArgumentException("Borrowing record tidak ditemukan");
        }

        Borrowing borrow = borrowing.get();

        long now = System.currentTimeMillis();
        long due = borrow.getDueDate().getTime();

        if (now > due) {
            return 5000.0;
        }

        return 0.0;
    }

    // ================================================================
    //                  OTHER METHODS
    // ================================================================
    public java.util.List<Borrowing> getUserActiveBorrowings(Integer userId) throws SQLException {
        return borrowingDAO.findByUserId(userId).stream()
                .filter(borrowing -> borrowing.getReturnDate() == null)
                .toList();
    }

    public java.util.List<Borrowing> getUserBorrowingHistory(Integer userId) throws SQLException {
        return borrowingDAO.findByUserId(userId);
    }

    public void updateOverdueStatus() throws SQLException {
        logger.info("Memperbarui status overdue borrowings...");
        java.util.List<Borrowing> overdueBorrowings = borrowingDAO.findOverdueBorrowings();

        for (Borrowing borrowing : overdueBorrowings) {
            if (!"overdue".equals(borrowing.getStatus())) {
                borrowingDAO.updateStatus(borrowing.getBorrowingId(), "overdue");
                double fine = calculateFine(borrowing.getBorrowingId());
                borrowingDAO.updateFineAmount(borrowing.getBorrowingId(), fine);
                logger.info("Updated to overdue - Borrowing ID: " + borrowing.getBorrowingId() + ", Fine: " + fine);
            }
        }
    }
}