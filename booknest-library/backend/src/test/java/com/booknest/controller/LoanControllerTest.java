package com.booknest.controller;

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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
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
}
