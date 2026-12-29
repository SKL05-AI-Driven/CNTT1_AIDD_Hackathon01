package com.booknest.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.booknest.dto.CreateLoanRequest;
import com.booknest.exception.ApiException;
import com.booknest.model.Book;
import com.booknest.model.Loan;
import com.booknest.model.LoanStatus;
import com.booknest.model.Member;
import com.booknest.repository.BookRepository;
import com.booknest.repository.LoanRepository;
import com.booknest.repository.MemberRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class LoanServiceTest {
  private static final String TODAY = "2026-12-22";

  @Mock
  private LoanRepository loanRepository;

  @Mock
  private BookRepository bookRepository;

  @Mock
  private MemberRepository memberRepository;

  private LoanService loanService;

  @BeforeEach
  void setUp() {
    loanService = new LoanService(loanRepository, bookRepository, memberRepository, TODAY);
  }

  private Book book(Long id, String title, int price, int dailyFine) {
    Book b = new Book();
    b.setId(id);
    b.setTitle(title);
    b.setAuthor("Author " + id);
    b.setPrice(price);
    b.setDailyFine(dailyFine);
    return b;
  }

  private Member member(Long id, String name, int points) {
    Member m = new Member();
    m.setId(id);
    m.setFullName(name);
    m.setPoints(points);
    return m;
  }

  private Loan loan(Long id, Book b, Member m, String borrowDate, String dueDate, LoanStatus status) {
    Loan l = new Loan();
    l.setId(id);
    l.setBook(b);
    l.setMember(m);
    l.setBorrowDate(LocalDate.parse(borrowDate));
    l.setDueDate(LocalDate.parse(dueDate));
    l.setStatus(status);
    return l;
  }

  @Test
  void listLoans_searchesCaseInsensitivelyAndTrimsKeyword() {
    Book hp = book(3L, "Harry Potter and the Chamber of Secrets", 150_000, 5_000);
    Book cc = book(5L, "Clean Code", 320_000, 10_000);
    Member m1 = member(1L, "Nguyen Thu Trang", 40);
    Member m2 = member(2L, "Le Minh Khoa", 15);
    Loan l1 = loan(1L, hp, m1, "2026-12-22", "2027-01-05", LoanStatus.RESERVED);
    Loan l2 = loan(2L, cc, m2, "2026-12-24", "2027-01-07", LoanStatus.RESERVED);

    when(loanRepository.findAllByOrderByIdAsc()).thenReturn(List.of(l1, l2));

    assertEquals(List.of(l1), loanService.listLoans(null, "harry", null));
    assertEquals(List.of(l2), loanService.listLoans(null, "  Clean Code  ", null));
    assertEquals(List.of(l1, l2), loanService.listLoans(null, "   ", null));
  }

  @Test
  void listLoans_combinesStatusKeywordAndMemberId() {
    Book hp = book(3L, "Harry Potter and the Chamber of Secrets", 150_000, 5_000);
    Member m1 = member(1L, "Member One", 40);
    Member m3 = member(3L, "Member Three", 5);
    Loan l1 = loan(1L, hp, m1, "2026-12-22", "2027-01-05", LoanStatus.RESERVED);
    Loan l10 = loan(10L, hp, m3, "2026-12-12", "2026-12-26", LoanStatus.BORROWED);

    when(memberRepository.existsById(3L)).thenReturn(true);
    when(loanRepository.findAllByOrderByIdAsc()).thenReturn(List.of(l1, l10));

    List<Loan> result = loanService.listLoans("BORROWED", "  HARRY ", "3");
    assertEquals(List.of(l10), result);
  }

  @Test
  void listLoans_rejectsInvalidMemberIdWith400AndMissingMemberWith404() {
    for (String badId : List.of("0", "-1", "abc", "1.5", "  ")) {
      ApiException ex = assertThrows(ApiException.class, () -> loanService.listLoans(null, null, badId));
      assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus(), "Expected 400 for memberId=" + badId);
    }

    when(memberRepository.existsById(999L)).thenReturn(false);
    ApiException notFound = assertThrows(ApiException.class, () -> loanService.listLoans(null, null, "999"));
    assertEquals(HttpStatus.NOT_FOUND, notFound.getStatus());
  }

  @Test
  void pickUpLoan_succeedsOnHoldWindowBoundariesAndKeepsDates() {
    Book b = book(3L, "Harry Potter", 150_000, 5_000);
    Member m = member(1L, "Member One", 40);
    Loan dayOne = loan(1L, b, m, "2026-12-22", "2027-01-05", LoanStatus.RESERVED);
    Loan dayThree = loan(4L, b, m, "2026-12-20", "2027-01-03", LoanStatus.RESERVED);

    when(loanRepository.findById(1L)).thenReturn(Optional.of(dayOne));
    when(loanRepository.findById(4L)).thenReturn(Optional.of(dayThree));
    when(loanRepository.save(any(Loan.class))).thenAnswer(inv -> inv.getArgument(0));

    Loan picked1 = loanService.pickUpLoan(1L);
    assertEquals(LoanStatus.BORROWED, picked1.getStatus());
    assertEquals(LocalDate.parse("2026-12-22"), picked1.getBorrowDate());
    assertEquals(LocalDate.parse("2027-01-05"), picked1.getDueDate());

    Loan picked4 = loanService.pickUpLoan(4L);
    assertEquals(LoanStatus.BORROWED, picked4.getStatus());
    assertEquals(LocalDate.parse("2026-12-20"), picked4.getBorrowDate());
    assertEquals(LocalDate.parse("2027-01-03"), picked4.getDueDate());
  }

  @Test
  void pickUpLoan_rejectsTooEarlyExpiredWrongStatusAndMissingLoan() {
    Book b = book(1L, "Book", 80_000, 3_000);
    Member m = member(1L, "Member", 10);
    Loan tooEarly = loan(2L, b, m, "2026-12-24", "2027-01-07", LoanStatus.RESERVED);
    Loan expired = loan(3L, b, m, "2026-12-18", "2027-01-01", LoanStatus.RESERVED);
    Loan borrowed = loan(5L, b, m, "2026-12-10", "2026-12-24", LoanStatus.BORROWED);

    when(loanRepository.findById(2L)).thenReturn(Optional.of(tooEarly));
    when(loanRepository.findById(3L)).thenReturn(Optional.of(expired));
    when(loanRepository.findById(5L)).thenReturn(Optional.of(borrowed));
    when(loanRepository.findById(999L)).thenReturn(Optional.empty());

    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> loanService.pickUpLoan(2L)).getStatus());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> loanService.pickUpLoan(3L)).getStatus());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> loanService.pickUpLoan(5L)).getStatus());
    assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> loanService.pickUpLoan(999L)).getStatus());
  }

  @Test
  void createLoan_enforcesActiveLoanLimitOf3() {
    Member m = member(1L, "Member One", 40);
    Book b = book(1L, "Book", 79_000, 3_000);
    CreateLoanRequest req = new CreateLoanRequest();
    req.setMemberId(1L);
    req.setBookId(1L);
    req.setBorrowDate("2026-12-25");

    when(memberRepository.findById(1L)).thenReturn(Optional.of(m));
    when(bookRepository.findById(1L)).thenReturn(Optional.of(b));
    when(loanRepository.countByMemberIdAndStatusIn(eq(1L), anyList())).thenReturn(3L);

    ApiException ex = assertThrows(ApiException.class, () -> loanService.createLoan(req));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
  }
}
