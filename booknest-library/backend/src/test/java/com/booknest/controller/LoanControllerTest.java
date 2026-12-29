package com.booknest.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.booknest.exception.ApiException;
import com.booknest.model.Book;
import com.booknest.model.Loan;
import com.booknest.model.LoanStatus;
import com.booknest.model.Member;
import com.booknest.service.LoanService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(LoanController.class)
class LoanControllerTest {
  @Autowired
  private MockMvc mockMvc;

  @MockBean
  private LoanService loanService;

  @Test
  void listLoans_passesMemberIdAndReturnsFilteredLoans() throws Exception {
    Book b = new Book();
    b.setId(3L);
    b.setTitle("Harry Potter and the Chamber of Secrets");
    Member m = new Member();
    m.setId(3L);
    m.setFullName("Pham Bao Ngoc");
    Loan l = new Loan();
    l.setId(10L);
    l.setBook(b);
    l.setMember(m);
    l.setBorrowDate(LocalDate.parse("2026-12-12"));
    l.setDueDate(LocalDate.parse("2026-12-26"));
    l.setStatus(LoanStatus.BORROWED);

    when(loanService.listLoans("BORROWED", "harry", "3")).thenReturn(List.of(l));

    mockMvc.perform(get("/api/loans")
            .param("status", "BORROWED")
            .param("keyword", "harry")
            .param("memberId", "3"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loans[0].id").value(10))
        .andExpect(jsonPath("$.loans[0].status").value("BORROWED"));
  }

  @Test
  void pickUpLoan_returnsUpdatedLoanOrErrorJson() throws Exception {
    Loan l = new Loan();
    l.setId(1L);
    l.setStatus(LoanStatus.BORROWED);
    l.setBorrowDate(LocalDate.parse("2026-12-22"));
    l.setDueDate(LocalDate.parse("2027-01-05"));

    when(loanService.pickUpLoan(1L)).thenReturn(l);
    when(loanService.pickUpLoan(2L))
        .thenThrow(new ApiException(HttpStatus.CONFLICT, "Loan can only be picked up from borrowDate to borrowDate + 2 days"));

    mockMvc.perform(post("/api/loans/1/pickup"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loan.id").value(1))
        .andExpect(jsonPath("$.loan.status").value("BORROWED"));

    mockMvc.perform(post("/api/loans/2/pickup"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").isNotEmpty());
  }

  @Test
  void renewLoan_parsesStrictIntegerAndRejectsNonIntegers() throws Exception {
    when(loanService.renewLoan(any(Long.class), isNull()))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "extraDays must be an integer from 1 to 7"));

    for (String badJson : List.of(
        "{\"extraDays\":2.5}",
        "{\"extraDays\":3.0}",
        "{\"extraDays\":\"3\"}",
        "{\"extraDays\":\"abc\"}",
        "{\"extraDays\":true}",
        "{\"extraDays\":null}",
        "{}")) {
      mockMvc.perform(post("/api/loans/5/renew")
              .contentType(MediaType.APPLICATION_JSON)
              .content(badJson))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.error").isNotEmpty());
    }

    mockMvc.perform(post("/api/loans/5/renew"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").isNotEmpty());

    Loan renewed = new Loan();
    renewed.setId(5L);
    renewed.setStatus(LoanStatus.BORROWED);
    renewed.setDueDate(LocalDate.parse("2026-12-27"));
    when(loanService.renewLoan(5L, 3)).thenReturn(Map.of("loan", renewed, "fine", 0, "history", List.of()));

    mockMvc.perform(post("/api/loans/5/renew")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"extraDays\":3}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fine").value(0))
        .andExpect(jsonPath("$.loan.dueDate").value("2026-12-27"));
  }

  @Test
  void getLoanDetail_returnsLoanAndHistory() throws Exception {
    Loan l = new Loan();
    l.setId(6L);
    l.setStatus(LoanStatus.BORROWED);
    when(loanService.getLoanDetail(6L)).thenReturn(Map.of("loan", l, "history", List.of()));

    mockMvc.perform(get("/api/loans/6"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loan.id").value(6))
        .andExpect(jsonPath("$.history").isArray());
  }

  @Test
  void returnLoan_defaultsMissingConditionToGoodAndRejectsInvalidType() throws Exception {
    Loan returned = new Loan();
    returned.setId(20L);
    returned.setStatus(LoanStatus.RETURNED);
    returned.setReturnCondition("GOOD");
    returned.setPointsChange(10);

    when(loanService.returnLoan(20L, "GOOD")).thenReturn(returned);
    when(loanService.returnLoan(20L, "__INVALID__"))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "condition must be GOOD or MINOR_DAMAGE"));

    mockMvc.perform(post("/api/loans/20/return"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loan.status").value("RETURNED"))
        .andExpect(jsonPath("$.loan.pointsChange").value(10));

    mockMvc.perform(post("/api/loans/20/return")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loan.returnCondition").value("GOOD"));

    mockMvc.perform(post("/api/loans/20/return")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"condition\":123}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").isNotEmpty());
  }
}
