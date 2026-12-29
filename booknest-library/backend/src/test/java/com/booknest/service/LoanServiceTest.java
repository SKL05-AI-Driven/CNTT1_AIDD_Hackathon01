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
import com.booknest.model.RenewalHistory;
import com.booknest.repository.BookRepository;
import com.booknest.repository.LoanRepository;
import com.booknest.repository.MemberRepository;
import com.booknest.repository.RenewalHistoryRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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

  @Mock
  private RenewalHistoryRepository renewalHistoryRepository;

  private LoanService loanService;

  @BeforeEach
  void setUp() {
    loanService = new LoanService(loanRepository, bookRepository, memberRepository, renewalHistoryRepository, TODAY);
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

  @Test
  void calculateLateFine_appliesTieredRatesAndCapsAtBookPrice() {
    assertEquals(0, LoanService.calculateLateFine(4_000, 100_000, 0));
    assertEquals(15_000, LoanService.calculateLateFine(5_000, 160_000, 3));
    assertEquals(28_000, LoanService.calculateLateFine(4_000, 100_000, 5));
    assertEquals(79_000, LoanService.calculateLateFine(3_000, 79_000, 22));
  }

  @Test
  void renewLoan_notOverdueAndDueToday_chargesZeroAndExtendsFromOldDueDate() {
    Book b = book(2L, "How to Win Friends", 86_000, 3_000);
    Member m = member(1L, "Member One", 40);
    Loan futureDue = loan(5L, b, m, "2026-12-10", "2026-12-24", LoanStatus.BORROWED);
    List<RenewalHistory> savedLogs = new ArrayList<>();

    when(loanRepository.findById(5L)).thenReturn(Optional.of(futureDue));
    when(loanRepository.findByMemberIdAndStatus(1L, LoanStatus.BORROWED)).thenReturn(List.of(futureDue));
    when(loanRepository.save(any(Loan.class))).thenAnswer(inv -> inv.getArgument(0));
    when(renewalHistoryRepository.save(any(RenewalHistory.class))).thenAnswer(inv -> {
      RenewalHistory h = inv.getArgument(0);
      savedLogs.add(h);
      return h;
    });
    when(renewalHistoryRepository.findByLoanIdOrderByIdAsc(5L)).thenAnswer(inv -> savedLogs);

    Map<String, Object> result = loanService.renewLoan(5L, 3);
    Loan updated = (Loan) result.get("loan");
    assertEquals(0, result.get("fine"));
    assertEquals(LocalDate.parse("2026-12-27"), updated.getDueDate());
    assertEquals(1, updated.getRenewalCount());
    assertEquals(3, updated.getRenewedDays());
    assertEquals(0, updated.getRenewalFine());

    assertEquals(1, savedLogs.size());
    assertEquals(LocalDate.parse("2026-12-24"), savedLogs.get(0).getOldDueDate());
    assertEquals(LocalDate.parse("2026-12-27"), savedLogs.get(0).getNewDueDate());
    assertEquals(3, savedLogs.get(0).getExtraDays());
    assertEquals(0, savedLogs.get(0).getFine());
    assertEquals(LocalDate.parse(TODAY), savedLogs.get(0).getRenewedDate());

    Loan dueToday = loan(20L, b, m, "2026-12-08", "2026-12-22", LoanStatus.BORROWED);
    when(loanRepository.findById(20L)).thenReturn(Optional.of(dueToday));
    Map<String, Object> todayRes = loanService.renewLoan(20L, 2);
    assertEquals(0, todayRes.get("fine"));
    assertEquals(LocalDate.parse("2026-12-24"), ((Loan) todayRes.get("loan")).getDueDate());
  }

  @Test
  void renewLoan_overdue1To5Days_chargesCorrectlyAndExtendsFromToday() {
    Book hp = book(7L, "Harry Potter", 160_000, 5_000);
    Member m2 = member(2L, "Le Minh Khoa", 15);
    Loan overdue3 = loan(6L, hp, m2, "2026-12-05", "2026-12-19", LoanStatus.BORROWED);

    when(loanRepository.findById(6L)).thenReturn(Optional.of(overdue3));
    when(loanRepository.findByMemberIdAndStatus(2L, LoanStatus.BORROWED)).thenReturn(List.of(overdue3));
    when(loanRepository.save(any(Loan.class))).thenAnswer(inv -> inv.getArgument(0));
    when(renewalHistoryRepository.save(any(RenewalHistory.class))).thenAnswer(inv -> inv.getArgument(0));

    Map<String, Object> res3 = loanService.renewLoan(6L, 7);
    assertEquals(15_000, res3.get("fine"));
    assertEquals(LocalDate.parse("2026-12-29"), ((Loan) res3.get("loan")).getDueDate());

    ArgumentCaptor<RenewalHistory> captor = ArgumentCaptor.forClass(RenewalHistory.class);
    verify(renewalHistoryRepository).save(captor.capture());
    assertEquals(LocalDate.parse("2026-12-19"), captor.getValue().getOldDueDate());
    assertEquals(LocalDate.parse("2026-12-29"), captor.getValue().getNewDueDate());

    // Overdue 4 days: 3 * 4000 + 1 * 8000 = 20000
    Book cheap = book(9L, "Test Book 4d", 100_000, 4_000);
    Loan overdue4 = loan(40L, cheap, m2, "2026-12-04", "2026-12-18", LoanStatus.BORROWED);
    when(loanRepository.findById(40L)).thenReturn(Optional.of(overdue4));
    Map<String, Object> res4 = loanService.renewLoan(40L, 2);
    assertEquals(20_000, res4.get("fine"));
    assertEquals(LocalDate.parse("2026-12-24"), ((Loan) res4.get("loan")).getDueDate());

    // Overdue 5 days with book price cap: raw 3*4000 + 2*8000 = 28000, capped at 25000
    Book capped = book(10L, "Capped Book 5d", 25_000, 4_000);
    Loan overdue5 = loan(41L, capped, m2, "2026-12-03", "2026-12-17", LoanStatus.BORROWED);
    when(loanRepository.findById(41L)).thenReturn(Optional.of(overdue5));
    Map<String, Object> res5 = loanService.renewLoan(41L, 3);
    assertEquals(25_000, res5.get("fine"));
    assertEquals(LocalDate.parse("2026-12-25"), ((Loan) res5.get("loan")).getDueDate());
  }

  @Test
  void renewLoan_allowsSecondRenewalAndExact10DayQuota_blocksThirdAndOverQuotaAndOverdue6() {
    Book b = book(3L, "Harry Potter", 150_000, 5_000);
    Member m3 = member(3L, "Pham Bao Ngoc", 5);
    Loan l9 = loan(9L, b, m3, "2026-12-08", "2026-12-29", LoanStatus.BORROWED);
    l9.setRenewalCount(2);
    l9.setRenewedDays(7);
    Loan l10 = loan(10L, b, m3, "2026-12-12", "2026-12-26", LoanStatus.BORROWED);
    l10.setRenewalCount(1);
    l10.setRenewedDays(0);

    when(loanRepository.findById(9L)).thenReturn(Optional.of(l9));
    when(loanRepository.findById(10L)).thenReturn(Optional.of(l10));
    when(loanRepository.findByMemberIdAndStatus(3L, LoanStatus.BORROWED)).thenReturn(List.of(l9, l10));
    when(loanRepository.save(any(Loan.class))).thenAnswer(inv -> inv.getArgument(0));
    when(renewalHistoryRepository.save(any(RenewalHistory.class))).thenAnswer(inv -> inv.getArgument(0));

    // 3rd renewal blocked
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> loanService.renewLoan(9L, 1)).getStatus());

    // 7 + 4 = 11 > 10 blocked
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> loanService.renewLoan(10L, 4)).getStatus());

    // 7 + 3 = 10 allowed on 2nd renewal (RETURNED loan #17 is excluded because query only returns BORROWED)
    Map<String, Object> ok = loanService.renewLoan(10L, 3);
    assertEquals(2, ((Loan) ok.get("loan")).getRenewalCount());
    assertEquals(3, ((Loan) ok.get("loan")).getRenewedDays());
    assertEquals(LocalDate.parse("2026-12-29"), ((Loan) ok.get("loan")).getDueDate());

    // Overdue 6 days blocked
    Loan overdue6 = loan(7L, b, m3, "2026-12-02", "2026-12-16", LoanStatus.BORROWED);
    when(loanRepository.findById(7L)).thenReturn(Optional.of(overdue6));
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> loanService.renewLoan(7L, 1)).getStatus());
  }

  @Test
  void renewLoan_rejectsInvalidExtraDaysWrongStatusesAndMissingLoan() {
    for (Integer bad : List.of(0, -1, 8)) {
      assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> loanService.renewLoan(5L, bad)).getStatus());
    }
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> loanService.renewLoan(5L, null)).getStatus());

    Book b = book(1L, "Book", 80_000, 3_000);
    Member m = member(1L, "Member", 10);
    for (LoanStatus status : List.of(LoanStatus.RESERVED, LoanStatus.RETURNED, LoanStatus.CANCELLED)) {
      Loan l = loan(1L, b, m, "2026-12-22", "2027-01-05", status);
      when(loanRepository.findById(1L)).thenReturn(Optional.of(l));
      assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> loanService.renewLoan(1L, 2)).getStatus());
    }

    when(loanRepository.findById(999L)).thenReturn(Optional.empty());
    assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> loanService.renewLoan(999L, 2)).getStatus());
  }
}
