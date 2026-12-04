package com.bankace.common.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {
    @RestController
    static class Ctl {
        @GetMapping("/biz") String biz() { throw new BusinessException(CommonErrorCode.BUSINESS_RULE, "x", List.of("d")); }
        @GetMapping("/deny") String deny() { throw new AccessDeniedException("no"); }
        @GetMapping("/boom") String boom() { throw new IllegalStateException("secret stack"); }
    }

    MockMvc mvc;

    @BeforeEach void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new Ctl()).setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test void businessExceptionMapsToApiError() throws Exception {
        mvc.perform(get("/biz").header("X-Request-Id", "req-1"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COM-4220"))
                .andExpect(jsonPath("$.details[0]").value("d"))
                .andExpect(jsonPath("$.traceId").value("req-1"));
    }

    @Test void accessDeniedMapsTo4030() throws Exception {
        mvc.perform(get("/deny")).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COM-4030"));
    }

    @Test void unknownExceptionIs500WithoutLeak() throws Exception {
        mvc.perform(get("/boom")).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("COM-5000"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret"))));
    }
}
