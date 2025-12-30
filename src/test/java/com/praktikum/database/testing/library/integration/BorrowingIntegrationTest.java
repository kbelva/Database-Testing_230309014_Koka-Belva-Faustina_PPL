package com.praktikum.database.testing.library.integration;

import com.github.javafaker.Faker;
import com.praktikum.database.testing.library.BaseDatabaseTest;
import com.praktikum.database.testing.library.dao.BookDAO;
import com.praktikum.database.testing.library.dao.BorrowingDAO;
import com.praktikum.database.testing.library.dao.UserDAO;
import com.praktikum.database.testing.library.model.Book;
import com.praktikum.database.testing.library.model.Borrowing;
import com.praktikum.database.testing.library.model.User;
import com.praktikum.database.testing.library.service.BorrowingService;
import com.praktikum.database.testing.library.utils.IndonesianFakerHelper;
import org.junit.jupiter.api.*;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("Borrowing Integration Test Suite")
public class BorrowingIntegrationTest extends BaseDatabaseTest {

    private static UserDAO userDAO;
    private static BookDAO bookDAO;
    private static BorrowingDAO borrowingDAO;
    private static BorrowingService borrowingService;
    private static Faker faker;
    private static User testUser;
    private static Book testBook;

    @BeforeAll
    static void setUpAll() {
        logger.info("Starting Integration Tests");

        userDAO = new UserDAO();
        bookDAO = new BookDAO();
        borrowingDAO = new BorrowingDAO();
        borrowingService = new BorrowingService(userDAO, bookDAO, borrowingDAO);

        faker = IndonesianFakerHelper.getFaker();
    }

    @BeforeEach
    void setUp() throws SQLException {
        setupTestData();
    }

    @AfterEach
    void tearDown() throws SQLException {
        cleanupTestData();
    }

    @AfterAll
    static void tearDownAll() {
        logger.info("Integration Tests Completed");
    }

    private void setupTestData() throws SQLException {
        testUser = User.builder()
                .username("integ_user_" + System.currentTimeMillis())
                .email(IndonesianFakerHelper.generateIndonesianEmail())
                .fullName(IndonesianFakerHelper.generateIndonesianName())
                .phone(IndonesianFakerHelper.generateIndonesianPhone())
                .role("member")
                .status("active")
                .build();
        testUser = userDAO.create(testUser);

        testBook = Book.builder()
                .isbn("978integer")
                .title("Buku Integration Test - " + faker.book().title())
                .authorId(1)
                .totalCopies(5)
                .availableCopies(5)
                .price(new BigDecimal("75000.00"))
                .build();
        testBook = bookDAO.create(testBook);

        logger.info("Test data created - User: " + testUser.getFullName() + ", Book: " + testBook.getTitle());
    }

    private void cleanupTestData() throws SQLException {
        Set<Integer> booksToDelete = new HashSet<>();

        if (testUser != null && testUser.getUserId() != null) {
            List<Borrowing> userBorrowings = borrowingDAO.findByUserId(testUser.getUserId());
            for (Borrowing b : userBorrowings) {
                booksToDelete.add(b.getBookId());
                try {
                    borrowingDAO.delete(b.getBorrowingId());
                } catch (SQLException e) {
                    logger.warning("Gagal hapus borrowing user: " + e.getMessage());
                }
            }
        }

        if (testBook != null && testBook.getBookId() != null) {
            List<Borrowing> bookBorrowings = borrowingDAO.findByBookId(testBook.getBookId());
            for (Borrowing b : bookBorrowings) {
                booksToDelete.add(b.getBookId());
                try {
                    borrowingDAO.delete(b.getBorrowingId());
                } catch (SQLException e) {
                    logger.warning("Gagal hapus borrowing book: " + e.getMessage());
                }
            }
            booksToDelete.add(testBook.getBookId());
        }

        for (Integer bookId : booksToDelete) {
            if (bookId == null) continue;
            try {
                bookDAO.delete(bookId);
            } catch (SQLException e) {
                logger.warning("Gagal hapus buku: " + e.getMessage());
            }
        }

        if (testUser != null && testUser.getUserId() != null) {
            try {
                userDAO.delete(testUser.getUserId());
            } catch (SQLException e) {
                logger.warning("Gagal hapus user: " + e.getMessage());
            }
        }

        logger.info("Test data cleaned ✓");
    }

    // =============================== TEST CASES ===============================

    @Test
    @Order(1)
    @DisplayName("TC401: Complete borrowing workflow - Success scenario")
    void testCompleteBorrowingWorkflow_SuccessScenario() throws SQLException {
        int originalAvailableCopies = testBook.getAvailableCopies();
        int originalActiveBorrowings = borrowingDAO.countActiveBorrowingsByUser(testUser.getUserId());

        Borrowing borrowing = borrowingService.borrowBook(
                testUser.getUserId(),
                testBook.getBookId(),
                14
        );

        assertThat(borrowing).isNotNull();

        Optional<Book> updatedBook = bookDAO.findById(testBook.getBookId());
        assertThat(updatedBook).isPresent();
        assertThat(updatedBook.get().getAvailableCopies()).isEqualTo(originalAvailableCopies - 1);

        int newActiveBorrowings = borrowingDAO.countActiveBorrowingsByUser(testUser.getUserId());
        assertThat(newActiveBorrowings).isEqualTo(originalActiveBorrowings + 1);
    }

    @Test
    @Order(2)
    @DisplayName("TC402: Complete return workflow - Success scenario")
    void testCompleteReturnWorkflow_SuccessScenario() throws SQLException {
        Borrowing borrowing = borrowingService.borrowBook(
                testUser.getUserId(),
                testBook.getBookId(),
                14
        );

        int copiesAfterBorrow = bookDAO.findById(testBook.getBookId()).get().getAvailableCopies();

        boolean returned = borrowingService.returnBook(borrowing.getBorrowingId());
        assertThat(returned).isTrue();

        Optional<Book> bookAfterReturn = bookDAO.findById(testBook.getBookId());
        assertThat(bookAfterReturn.get().getAvailableCopies()).isEqualTo(copiesAfterBorrow + 1);
    }

    @Test
    @Order(3)
    @DisplayName("TC403: Borrow book dengan inactive user - Should Fail")
    void testBorrowBook_WithInactiveUser_ShouldFail() throws SQLException {
        testUser.setStatus("inactive");
        userDAO.update(testUser);

        assertThatThrownBy(() ->
                borrowingService.borrowBook(testUser.getUserId(), testBook.getBookId(), 14))
                .isInstanceOf(IllegalStateException.class);

        testUser.setStatus("active");
        userDAO.update(testUser);
    }

    @Test
    @Order(4)
    @DisplayName("TC404: Borrow unavailable book - Should Fail")
    void testBorrowBook_UnavailableBook_ShouldFail() throws SQLException {
        bookDAO.updateAvailableCopies(testBook.getBookId(), 0);

        assertThatThrownBy(() ->
                borrowingService.borrowBook(testUser.getUserId(), testBook.getBookId(), 14))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No copies available");

        bookDAO.updateAvailableCopies(testBook.getBookId(), 5);
    }

    @Test
    @Order(5)
    @DisplayName("TC405: Return already returned book - Should Fail")
    void testReturnBook_AlreadyReturned_ShouldFail() throws SQLException {
        Borrowing borrowing = borrowingService.borrowBook(testUser.getUserId(), testBook.getBookId(), 14);
        borrowingService.returnBook(borrowing.getBorrowingId());

        assertThatThrownBy(() ->
                borrowingService.returnBook(borrowing.getBorrowingId()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already returned");
    }

    @Test
    @Order(6)
    @DisplayName("TC406: Multiple borrowings by same user - Success")
    void testMultipleBorrowings_BySameUser_ShouldSuccess() throws SQLException {
        Book book2 = createTestBook();
        book2 = bookDAO.create(book2);

        Borrowing borrowing1 = borrowingService.borrowBook(testUser.getUserId(), testBook.getBookId(), 14);
        Borrowing borrowing2 = borrowingService.borrowBook(testUser.getUserId(), book2.getBookId(), 7);

        List<Borrowing> borrowings = borrowingDAO.findByUserId(testUser.getUserId());
        assertThat(borrowings).hasSizeGreaterThanOrEqualTo(2);

        assertThat(bookDAO.findById(testBook.getBookId()).get().getAvailableCopies()).isEqualTo(4);
        assertThat(bookDAO.findById(book2.getBookId()).get().getAvailableCopies()).isEqualTo(4);

        borrowingService.returnBook(borrowing1.getBorrowingId());
        borrowingService.returnBook(borrowing2.getBorrowingId());
        bookDAO.delete(book2.getBookId());
    }

    @Test
    @Order(7)
    @DisplayName("TC407: Borrowing limit enforcement (max 5)")
    void testBorrowingLimitEnforcement_MaximumFiveBooks() throws SQLException {
        List<Book> testBooks = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Book b = createTestBook();
            b = bookDAO.create(b);
            testBooks.add(b);
        }

        for (int i = 0; i < 5; i++) {
            borrowingService.borrowBook(testUser.getUserId(), testBooks.get(i).getBookId(), 14);
        }

        assertThatThrownBy(() ->
                borrowingService.borrowBook(testUser.getUserId(), testBooks.get(5).getBookId(), 14))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Batas peminjaman maksimum");

        for (Book b : testBooks) bookDAO.delete(b.getBookId());
    }

    @Test
    @Order(8)
    @DisplayName("TC408: Concurrent borrowing simulation")
    void testConcurrentBorrowingSimulation_RaceConditionHandling() throws SQLException {
        bookDAO.updateAvailableCopies(testBook.getBookId(), 1);

        Borrowing b1 = borrowingService.borrowBook(testUser.getUserId(), testBook.getBookId(), 14);

        assertThatThrownBy(() ->
                borrowingService.borrowBook(testUser.getUserId(), testBook.getBookId(), 14))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No copies available");

        borrowingService.returnBook(b1.getBorrowingId());
        bookDAO.updateAvailableCopies(testBook.getBookId(), 5);
    }

    @Test
    @Order(9)
    @DisplayName("TC409: Data consistency after multiple operations")
    void testDataConsistency_AfterMultipleOperations() throws SQLException {

        int initialCopies = testBook.getAvailableCopies();

        Borrowing b1 = borrowingService.borrowBook(testUser.getUserId(), testBook.getBookId(), 14);
        Borrowing b2 = borrowingService.borrowBook(testUser.getUserId(), testBook.getBookId(), 7);

        borrowingService.returnBook(b1.getBorrowingId());

        Book finalBook = bookDAO.findById(testBook.getBookId()).get();
        assertThat(finalBook.getAvailableCopies()).isEqualTo(initialCopies - 1);

        assertThat(borrowingDAO.findById(b1.getBorrowingId()).get().getStatus()).isEqualTo("returned");
        assertThat(borrowingDAO.findById(b2.getBorrowingId()).get().getStatus()).isEqualTo("borrowed");

        borrowingService.returnBook(b2.getBorrowingId());
    }

    // ======================== FIXED TEST ========================

    @Test
    @Order(10)
    @DisplayName("TC410: Fine calculation for overdue books")
    void testFineCalculation_ForOverdueBooks() throws SQLException {

        LocalDateTime borrowDate = LocalDateTime.now().minusDays(3);
        LocalDateTime dueDate = borrowDate.plusDays(1);  // VALID (due > borrow)

        Borrowing borrowing = Borrowing.builder()
                .userId(testUser.getUserId())
                .bookId(testBook.getBookId())
                .borrowDate(Timestamp.valueOf(borrowDate))
                .dueDate(Timestamp.valueOf(dueDate))
                .status("borrowed")
                .build();

        borrowing = borrowingDAO.create(borrowing);

        double fine = borrowingService.calculateFine(borrowing.getBorrowingId());

        assertThat(fine).isGreaterThan(0);
        assertThat(fine).isEqualTo(5000.0);

        borrowingDAO.delete(borrowing.getBorrowingId());
    }

    @Test
    @Order(11)
    @DisplayName("TC411: Transaction integrity - All or nothing")
    void testTransactionIntegrity_AllOrNothingPrinciple() throws SQLException {
        int initialCopies = testBook.getAvailableCopies();

        try {
            borrowingService.borrowBook(999999, testBook.getBookId(), 14);
            fail("Should have thrown exception");
        } catch (IllegalArgumentException ignored) {}

        assertThat(bookDAO.findById(testBook.getBookId()).get().getAvailableCopies())
                .isEqualTo(initialCopies);
    }

    @Test
    @Order(12)
    @DisplayName("TC412: Service layer validation - invalid params")
    void testServiceLayerValidation_InvalidParameters() {
        assertThatThrownBy(() -> borrowingService.borrowBook(null, testBook.getBookId(), 14))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> borrowingService.borrowBook(testUser.getUserId(), null, 14))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> borrowingService.borrowBook(testUser.getUserId(), testBook.getBookId(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private Book createTestBook() {
        return Book.builder()
                .isbn("978integer" + System.currentTimeMillis() + faker.number().randomNumber())
                .title("Integration Test Book" + faker.book().title())
                .authorId(1)
                .totalCopies(5)
                .availableCopies(5)
                .price(new BigDecimal("85000.00"))
                .language("Indonesia")
                .build();
    }
}