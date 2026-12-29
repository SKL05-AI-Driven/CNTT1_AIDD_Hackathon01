package com.booknest.service;

import com.booknest.dto.CreateLoanRequest;
import com.booknest.dto.MemberReportItem;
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
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoanService {
  public static final int LOAN_DAYS = 14;
  public static final int MAX_ACTIVE_LOANS = 3;
  public static final int HOLD_DAYS = 2;
  public static final int SINGLE_RATE_LATE_DAYS = 3;
  public static final int MAX_OVERDUE_DAYS_TO_RENEW = 5;
  public static final int MAX_RENEWAL_COUNT = 2;
  public static final int MAX_EXTRA_DAYS = 7;
  public static final int MEMBER_RENEWAL_DAY_QUOTA = 10;
  public static final int ON_TIME_RETURN_BONUS_POINTS = 10;
  public static final int SEVERE_LATE_THRESHOLD_DAYS = 4;
  public static final int SEVERE_LATE_PENALTY_POINTS = 10;
  public static final int MINOR_DAMAGE_FEE_PERCENT = 20;
  public static final int MINOR_DAMAGE_MIN_FEE = 10_000;
  public static final int MINOR_DAMAGE_PENALTY_POINTS = 5;
  public static final String CONDITION_GOOD = "GOOD";
  public static final String CONDITION_MINOR_DAMAGE = "MINOR_DAMAGE";
  private static final List<LoanStatus> ACTIVE_STATUSES = List.of(LoanStatus.RESERVED, LoanStatus.BORROWED);

  private final LoanRepository loanRepository;
  private final BookRepository bookRepository;
  private final MemberRepository memberRepository;
  private final RenewalHistoryRepository renewalHistoryRepository;
  private final String configuredToday;

  public LoanService(
      LoanRepository loanRepository,
      BookRepository bookRepository,
      MemberRepository memberRepository,
      RenewalHistoryRepository renewalHistoryRepository,
      @Value("${booknest.today:2026-12-22}") String configuredToday) {
    this.loanRepository = loanRepository;
    this.bookRepository = bookRepository;
    this.memberRepository = memberRepository;
    this.renewalHistoryRepository = renewalHistoryRepository;
    this.configuredToday = configuredToday;
  }

  public static int calculateLateFine(int dailyFine, int bookPrice, long lateDays) {
    if (lateDays <= 0 || dailyFine <= 0 || bookPrice <= 0) {
      return 0;
    }
    long singleDays = Math.min(lateDays, SINGLE_RATE_LATE_DAYS);
    long doubleDays = Math.max(lateDays - SINGLE_RATE_LATE_DAYS, 0);
    long rawFine = singleDays * dailyFine + doubleDays * 2L * dailyFine;
    return (int) Math.min(rawFine, bookPrice);
  }

  public static int calculateMinorDamageFee(int bookPrice) {
    if (bookPrice <= 0) {
      return 0;
    }
    long percentageFee = ((long) bookPrice * MINOR_DAMAGE_FEE_PERCENT) / 100L;
    long flooredFee = Math.max(MINOR_DAMAGE_MIN_FEE, percentageFee);
    return (int) Math.min(flooredFee, bookPrice);
  }

  public LocalDate getToday() {
    return LocalDate.parse(configuredToday);
  }

  public LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || !rawDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM-DD date");
    }
    try {
      return LocalDate.parse(rawDate);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid calendar date");
    }
  }

  public List<Book> listBooks() {
    return bookRepository.findAllByOrderByIdAsc();
  }

  public List<Member> listMembers() {
    return memberRepository.findAllByOrderByIdAsc();
  }

  public List<Loan> listLoans(String statusFilter, String keywordFilter, String memberIdFilter) {
    LoanStatus status = null;
    if (statusFilter != null && !statusFilter.isEmpty()) {
      try {
        status = LoanStatus.valueOf(statusFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid status filter");
      }
    }

    Long memberId = null;
    if (memberIdFilter != null && !memberIdFilter.isEmpty()) {
      if (!memberIdFilter.matches("^[1-9]\\d{0,17}$")) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "memberId must be a positive integer");
      }
      memberId = Long.parseLong(memberIdFilter);
      if (!memberRepository.existsById(memberId)) {
        throw new ApiException(HttpStatus.NOT_FOUND, "Member not found");
      }
    }

    String keyword = keywordFilter == null ? "" : keywordFilter.trim().toLowerCase(Locale.ROOT);

    List<Loan> loans = loanRepository.findAllByOrderByIdAsc();
    if (status != null) {
      final LoanStatus targetStatus = status;
      loans = loans.stream().filter(l -> l.getStatus() == targetStatus).toList();
    }
    if (!keyword.isEmpty()) {
      loans = loans.stream()
          .filter(l -> l.getBook().getTitle().toLowerCase(Locale.ROOT).contains(keyword))
          .toList();
    }
    if (memberId != null) {
      final Long targetMemberId = memberId;
      loans = loans.stream()
          .filter(l -> l.getMember().getId().equals(targetMemberId))
          .toList();
    }
    return loans;
  }

  private Loan findLoan(Long loanId) {
    return loanRepository.findById(loanId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Loan not found"));
  }

  public Loan pickUpLoan(Long loanId) {
    Loan loan = findLoan(loanId);
    if (loan.getStatus() != LoanStatus.RESERVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only RESERVED loans can be picked up");
    }
    LocalDate today = getToday();
    LocalDate lastHoldDate = loan.getBorrowDate().plusDays(HOLD_DAYS);
    if (today.isBefore(loan.getBorrowDate()) || today.isAfter(lastHoldDate)) {
      throw new ApiException(HttpStatus.CONFLICT, "Loan can only be picked up from borrowDate to borrowDate + 2 days");
    }
    loan.setStatus(LoanStatus.BORROWED);
    return loanRepository.save(loan);
  }

  public Map<String, Object> getLoanDetail(Long loanId) {
    Loan loan = findLoan(loanId);
    List<RenewalHistory> history = renewalHistoryRepository.findByLoanIdOrderByIdAsc(loanId);
    return Map.of("loan", loan, "history", history);
  }

  @Transactional
  public Map<String, Object> renewLoan(Long loanId, Integer extraDays) {
    if (extraDays == null || extraDays < 1 || extraDays > MAX_EXTRA_DAYS) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "extraDays must be an integer from 1 to 7");
    }
    Loan loan = findLoan(loanId);
    if (loan.getStatus() != LoanStatus.BORROWED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only BORROWED loans can be renewed");
    }
    LocalDate today = getToday();
    LocalDate oldDueDate = loan.getDueDate();
    long overdueDays = Math.max(ChronoUnit.DAYS.between(oldDueDate, today), 0);
    if (overdueDays > MAX_OVERDUE_DAYS_TO_RENEW) {
      throw new ApiException(HttpStatus.CONFLICT, "Loan is more than 5 days overdue and cannot be renewed");
    }
    if (loan.getRenewalCount() >= MAX_RENEWAL_COUNT) {
      throw new ApiException(HttpStatus.CONFLICT, "Maximum renewal count (2) reached");
    }
    int usedDays = loanRepository.findByMemberIdAndStatus(loan.getMember().getId(), LoanStatus.BORROWED).stream()
        .mapToInt(Loan::getRenewedDays)
        .sum();
    if (usedDays + extraDays > MEMBER_RENEWAL_DAY_QUOTA) {
      throw new ApiException(HttpStatus.CONFLICT, "Member renewal quota (10 days on BORROWED loans) exceeded");
    }

    int fine = calculateLateFine(loan.getBook().getDailyFine(), loan.getBook().getPrice(), overdueDays);
    LocalDate newDueDate = (overdueDays > 0 ? today : oldDueDate).plusDays(extraDays);
    loan.setDueDate(newDueDate);
    loan.setRenewalCount(loan.getRenewalCount() + 1);
    loan.setRenewedDays(loan.getRenewedDays() + extraDays);
    loan.setRenewalFine(loan.getRenewalFine() + fine);
    Loan saved = loanRepository.save(loan);

    RenewalHistory historyEntry = new RenewalHistory();
    historyEntry.setLoanId(loanId);
    historyEntry.setOldDueDate(oldDueDate);
    historyEntry.setNewDueDate(newDueDate);
    historyEntry.setExtraDays(extraDays);
    historyEntry.setFine(fine);
    historyEntry.setRenewedDate(today);
    renewalHistoryRepository.save(historyEntry);

    List<RenewalHistory> history = renewalHistoryRepository.findByLoanIdOrderByIdAsc(loanId);
    return Map.of("loan", saved, "fine", fine, "history", history);
  }

  @Transactional
  public Loan returnLoan(Long loanId, String condition) {
    if (!CONDITION_GOOD.equals(condition) && !CONDITION_MINOR_DAMAGE.equals(condition)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "condition must be GOOD or MINOR_DAMAGE");
    }
    Loan loan = findLoan(loanId);
    if (loan.getStatus() != LoanStatus.BORROWED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only BORROWED loans can be returned");
    }

    LocalDate today = getToday();
    long lateDays = Math.max(ChronoUnit.DAYS.between(loan.getDueDate(), today), 0);
    int lateFine = calculateLateFine(loan.getBook().getDailyFine(), loan.getBook().getPrice(), lateDays);
    boolean isMinorDamage = CONDITION_MINOR_DAMAGE.equals(condition);
    int damageFee = isMinorDamage ? calculateMinorDamageFee(loan.getBook().getPrice()) : 0;

    int rawPointsDelta;
    if (isMinorDamage) {
      rawPointsDelta = lateDays >= SEVERE_LATE_THRESHOLD_DAYS
          ? -(SEVERE_LATE_PENALTY_POINTS + MINOR_DAMAGE_PENALTY_POINTS)
          : -MINOR_DAMAGE_PENALTY_POINTS;
    } else if (lateDays == 0) {
      rawPointsDelta = ON_TIME_RETURN_BONUS_POINTS;
    } else if (lateDays < SEVERE_LATE_THRESHOLD_DAYS) {
      rawPointsDelta = 0;
    } else {
      rawPointsDelta = -SEVERE_LATE_PENALTY_POINTS;
    }

    Member member = loan.getMember();
    int currentPoints = member.getPoints();
    int updatedPoints = Math.max(0, currentPoints + rawPointsDelta);
    int actualPointsChange = updatedPoints - currentPoints;
    member.setPoints(updatedPoints);
    memberRepository.save(member);

    loan.setLateFine(lateFine);
    loan.setDamageFee(damageFee);
    loan.setPointsChange(actualPointsChange);
    loan.setReturnCondition(condition);
    loan.setReturnedDate(today);
    loan.setStatus(LoanStatus.RETURNED);
    return loanRepository.save(loan);
  }

  public Map<String, Object> getMemberReport(String rawFrom, String rawTo) {
    LocalDate from = parseStrictDate(rawFrom, "from");
    LocalDate to = parseStrictDate(rawTo, "to");
    if (from.isAfter(to)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "from date must not be after to date");
    }

    List<Loan> returnedLoans = loanRepository.findByStatusAndReturnedDateBetweenOrderByMemberIdAscIdAsc(
        LoanStatus.RETURNED, from, to);

    Map<Long, ReportAccumulator> grouped = new TreeMap<>();
    for (Loan loan : returnedLoans) {
      Long memberId = loan.getMember().getId();
      ReportAccumulator acc = grouped.computeIfAbsent(
          memberId, id -> new ReportAccumulator(id, loan.getMember().getFullName()));
      acc.returnedCount++;
      if (loan.getReturnedDate().isAfter(loan.getDueDate())) {
        acc.lateCount++;
      }
      acc.totalFine += loan.getRenewalFine() + loan.getLateFine();
    }

    List<MemberReportItem> items = new ArrayList<>();
    for (ReportAccumulator acc : grouped.values()) {
      items.add(new MemberReportItem(acc.memberId, acc.fullName, acc.returnedCount, acc.lateCount, acc.totalFine));
    }
    return Map.of("from", from.toString(), "to", to.toString(), "items", items);
  }

  private static class ReportAccumulator {
    final Long memberId;
    final String fullName;
    int returnedCount;
    int lateCount;
    int totalFine;

    ReportAccumulator(Long memberId, String fullName) {
      this.memberId = memberId;
      this.fullName = fullName;
    }
  }

  public Loan createLoan(CreateLoanRequest request) {
    if (request == null || request.getMemberId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "memberId is required");
    }
    if (request.getBookId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "bookId is required");
    }
    LocalDate borrowDate = parseStrictDate(request.getBorrowDate(), "borrowDate");
    if (borrowDate.isBefore(getToday())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "borrowDate cannot be in the past");
    }
    Member member = memberRepository.findById(request.getMemberId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Member not found"));
    Book book = bookRepository.findById(request.getBookId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Book not found"));
    if (loanRepository.countByMemberIdAndStatusIn(member.getId(), ACTIVE_STATUSES) >= MAX_ACTIVE_LOANS) {
      throw new ApiException(HttpStatus.CONFLICT, "A member holds at most 3 loans (RESERVED or BORROWED)");
    }

    Loan loan = new Loan();
    loan.setBook(book);
    loan.setMember(member);
    loan.setBorrowDate(borrowDate);
    loan.setDueDate(borrowDate.plusDays(LOAN_DAYS));
    loan.setStatus(LoanStatus.RESERVED);
    return loanRepository.save(loan);
  }
}
