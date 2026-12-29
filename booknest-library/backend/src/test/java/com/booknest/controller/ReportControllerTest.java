package com.booknest.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.booknest.dto.MemberReportItem;
import com.booknest.exception.ApiException;
import com.booknest.service.LoanService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ReportController.class)
class ReportControllerTest {
  @Autowired
  private MockMvc mockMvc;

  @MockBean
  private LoanService loanService;

  @Test
  void getMemberReport_returnsItemsOr400OnInvalidDates() throws Exception {
    MemberReportItem item = new MemberReportItem(3L, "Pham Bao Ngoc", 1, 1, 56_000);
    when(loanService.getMemberReport("2026-12-01", "2026-12-21"))
        .thenReturn(Map.of("from", "2026-12-01", "to", "2026-12-21", "items", List.of(item)));
    when(loanService.getMemberReport("2026-12-25", "2026-12-20"))
        .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "from date must not be after to date"));

    mockMvc.perform(get("/api/reports/members")
            .param("from", "2026-12-01")
            .param("to", "2026-12-21"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].memberId").value(3))
        .andExpect(jsonPath("$.items[0].totalFine").value(56000));

    mockMvc.perform(get("/api/reports/members")
            .param("from", "2026-12-25")
            .param("to", "2026-12-20"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").isNotEmpty());
  }
}
