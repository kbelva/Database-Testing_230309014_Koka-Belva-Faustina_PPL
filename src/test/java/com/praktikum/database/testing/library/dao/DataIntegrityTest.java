package com.praktikum.database.testing.library.dao;

import com.github.javafaker.Faker;
import com.praktikum.database.testing.library.BaseDatabaseTest;
import com.praktikum.database.testing.library.model.Borrowing;
import com.praktikum.database.testing.library.model.User;
import com.praktikum.database.testing.library.model.Book;
import com.praktikum.database.testing.library.utils.IndonesianFakerHelper;
import org.junit.jupiter.api.*;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("Data Integrity Test Suite")
public class DataIntegrityTest extends BaseDatabaseTest {

    private static UserDAO userDAO;
    private static BookDAO bookDAO;
    private static BorrowingDAO borrowingDAO;
    private static Faker faker;

    private static List<Integer> testUserIds;
    private static List<Integer> testBookIds;
    private static List<Integer> testBorrowingIds;

    @BeforeAll
    static void setUpAll() {
        logger.info("Starting Data Integrity Tests");

        userDAO = new UserDAO();
        bookDAO = new BookDAO();
        borrowingDAO = new BorrowingDAO();
        faker = IndonesianFakerHelper.getFaker();

        testUserIds = new java.util.ArrayList<>();
        testBookIds = new java.util.ArrayList<>();
        testBorrowingIds = new java.util.ArrayList<>();
    }

    @AfterAll
    static void tearDownAll() {
        logger.info("Data Integrity Tests Completed");
        cleanupTestData();
    }

    private static void cleanupTestData() {
        logger.info("Cleaning up all test data...");

        for (Integer id : testBorrowingIds) {
            try { borrowingDAO.delete(id); } catch (Exception ignored) {}
        }

        for (Integer id : testBookIds) {
            try { bookDAO.delete(id); } catch (Exception ignored) {}
        }

        for (Integer id : testUserIds) {
            try { userDAO.delete(id); } catch (Exception ignored) {}
        }
    }

    // -----------------------------------------------------------
    // FOREIGN KEY TESTS
    // -----------------------------------------------------------

    @Test
    @Order(1)
    @DisplayName("TC301: Valid borrowing with correct foreign keys")
    void testForeignKey_ValidBorrowing() throws SQLException {
        User user = userDAO.create(createTestUser());
        Book book = bookDAO.create(createTestBook());

        testUserIds.add(user.getUserId());
        testBookIds.add(book.getBookId());

        Borrowing borrowing = Borrowing.builder()
                .userId(user.getUserId())
                .bookId(book.getBookId())
                .dueDate(Timestamp.valueOf(LocalDateTime.now().plusDays(14)))
                .status("borrowed")
                .build();

        Borrowing created = borrowingDAO.create(borrowing);
        testBorrowingIds.add(created.getBorrowingId());

        assertThat(created).isNotNull();
        assertThat(created.getBorrowingId()).isNotNull();
    }

    @Test
    @Order(2)
    @DisplayName("TC302: Invalid user_id should fail")
    void testForeignKey_InvalidUserId() {
        Borrowing borrowing = Borrowing.builder()
                .userId(999999)
                .bookId(1)
                .dueDate(Timestamp.valueOf(LocalDateTime.now().plusDays(14)))
                .build();

        assertThatThrownBy(() -> borrowingDAO.create(borrowing))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("foreign key");
    }

    @Test
    @Order(3)
    @DisplayName("TC303: Invalid book_id should fail")
    void testForeignKey_InvalidBookId() {
        Borrowing borrowing = Borrowing.builder()
                .userId(1)
                .bookId(999999)
                .dueDate(Timestamp.valueOf(LocalDateTime.now().plusDays(14)))
                .build();

        assertThatThrownBy(() -> borrowingDAO.create(borrowing))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("foreign key");
    }

    // -----------------------------------------------------------
    // CHECK CONSTRAINT TESTS
    // -----------------------------------------------------------

    @Test
    @Order(6)
    void testCheckConstraint_DueDateAfterBorrowDate() throws SQLException {
        User user = userDAO.create(createTestUser());
        Book book = bookDAO.create(createTestBook());

        Timestamp past = Timestamp.valueOf(LocalDateTime.now().minusDays(1));

        assertThatThrownBy(() -> {
            borrowingDAO.create(
                    Borrowing.builder()
                            .userId(user.getUserId())
                            .bookId(book.getBookId())
                            .dueDate(past)
                            .build()
            );
        }).isInstanceOf(SQLException.class);
    }

    @Test
    @Order(7)
    void testCheckConstraint_AvailableCopiesInvalid() {
        Book invalidBook = createTestBook();
        invalidBook.setTotalCopies(5);
        invalidBook.setAvailableCopies(10);

        assertThatThrownBy(() -> bookDAO.create(invalidBook))
                .isInstanceOf(SQLException.class);
    }

    @Test
    @Order(8)
    void testCheckConstraint_InvalidUserRole() {
        User invalid = createTestUser();
        invalid.setRole("superadmin");

        assertThatThrownBy(() -> userDAO.create(invalid))
                .isInstanceOf(SQLException.class);
    }

    // -----------------------------------------------------------
    // UNIQUE CONSTRAINT TESTS
    // -----------------------------------------------------------

    @Test
    @Order(11)
    void testUniqueConstraint_Username() throws SQLException {
        User u1 = userDAO.create(createTestUser());
        testUserIds.add(u1.getUserId());

        User u2 = createTestUser();
        u2.setUsername(u1.getUsername());

        assertThatThrownBy(() -> userDAO.create(u2))
                .isInstanceOf(SQLException.class);
    }

    @Test
    @Order(12)
    void testUniqueConstraint_Email() throws SQLException {
        User u1 = userDAO.create(createTestUser());
        testUserIds.add(u1.getUserId());

        User u2 = createTestUser();
        u2.setEmail(u1.getEmail());

        assertThatThrownBy(() -> userDAO.create(u2))
                .isInstanceOf(SQLException.class);
    }

    // -----------------------------------------------------------
    // NOT NULL CONSTRAINT TESTS
    // -----------------------------------------------------------

    @Test
    @Order(14)
    void testNotNull_Username() {
        User user = createTestUser();
        user.setUsername(null);

        assertThatThrownBy(() -> userDAO.create(user))
                .isInstanceOf(SQLException.class);
    }

    @Test
    @Order(16)
    void testNotNull_BookTitle() {
        Book book = createTestBook();
        book.setTitle(null);

        assertThatThrownBy(() -> bookDAO.create(book))
                .isInstanceOf(SQLException.class);
    }

    // -----------------------------------------------------------
    // TRIGGER TESTS
    // -----------------------------------------------------------

    @Test
    @Order(18)
    void testTrigger_UpdateUserUpdatedAt() throws Exception {
        User user = userDAO.create(createTestUser());
        testUserIds.add(user.getUserId());

        Timestamp before = user.getUpdatedAt();
        Thread.sleep(1500);

        user.setFullName("Updated");
        userDAO.update(user);

        Optional<User> updated = userDAO.findById(user.getUserId());
        assertThat(updated.get().getUpdatedAt()).isAfter(before);
    }

    // -----------------------------------------------------------
    // HELPER METHODS (INI YANG SEBELUMNYA ERROR)
    // -----------------------------------------------------------

    private User createTestUser() {
        return User.builder()
                .username("user_" + System.currentTimeMillis())
                .email(IndonesianFakerHelper.generateIndonesianEmail())
                .fullName(IndonesianFakerHelper.generateIndonesianName())
                .phone(IndonesianFakerHelper.generateIndonesianPhone())
                .role("member")
                .status("active")
                .build();
    }

    private Book createTestBook() {
        return Book.builder()
                .isbn("978id" + System.currentTimeMillis())
                .title("Buku Test " + faker.book().title())
                .authorId(1)
                .publisherId(1)
                .categoryId(1)
                .publicationYear(2023)
                .pages(300)
                .language("Indonesia")
                .description("Desc test")
                .totalCopies(5)
                .availableCopies(5)
                .price(new java.math.BigDecimal("75000"))
                .location("Rak Test")
                .status("available")
                .build();
    }
}