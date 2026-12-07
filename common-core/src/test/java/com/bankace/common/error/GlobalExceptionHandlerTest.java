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
        @GetMapping("/optimistic") String optimistic() {
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(Object.class, "id-1");
        }
        @GetMapping("/pessimistic") String pessimistic() {
            throw new org.springframework.dao.PessimisticLockingFailureException("lock");
        }
        @GetMapping("/lock-timeout") String lockTimeout() {
            throw new org.springframework.dao.CannotAcquireLockException("lock timeout");
        }
    }

    record Dto(@jakarta.validation.constraints.NotBlank String name) {}

    @RestController
    static class Ctl2 {
        @org.springframework.web.bind.annotation.PostMapping("/valid")
        String valid(@jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody Dto d) { return "ok"; }

        @org.springframework.web.bind.annotation.PostMapping("/json")
        String json(@org.springframework.web.bind.annotation.RequestBody Dto d) { return "ok"; }

        @GetMapping("/param")
        String param(@org.springframework.web.bind.annotation.RequestParam @jakarta.validation.constraints.Min(1) int n) { return "ok"; }

        @GetMapping("/cv")
        String cv() {
            var v = jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator().validate(new Dto(""));
            throw new jakarta.validation.ConstraintViolationException(v);
        }

        @GetMapping("/nf")
        String nf() throws Exception {
            throw new org.springframework.web.servlet.resource.NoResourceFoundException(org.springframework.http.HttpMethod.GET, "/nf");
        }

        @GetMapping("/rse")
        String rse() {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT, "dup");
        }
    }

    MockMvc mvc2() {
        return MockMvcBuilders.standaloneSetup(new Ctl2()).setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test void notFoundIs404() throws Exception {
        mvc2().perform(get("/nf")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("COM-4040"));
    }

    @Test void methodNotAllowedIs405() throws Exception {
        mvc2().perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/param"))
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.code").value("COM-4050"));
    }

    @Test void malformedJsonIs400() throws Exception {
        mvc2().perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/json")
                .contentType("application/json").content("{bad"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COM-4000"));
    }

    @Test void responseStatusExceptionKeepsStatus() throws Exception {
        mvc2().perform(get("/rse")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COM-4090"));
    }

    @Test void beanValidationListsFieldErrors() throws Exception {
        mvc2().perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/valid")
                .contentType("application/json").content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COM-4000"))
                .andExpect(jsonPath("$.details[0]").value(org.hamcrest.Matchers.startsWith("name:")));
    }

    @Test void parameterValidationIs400() throws Exception {
        mvc2().perform(get("/param").param("n", "0"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COM-4000"))
                .andExpect(jsonPath("$.details").isNotEmpty());
    }

    @Test void constraintViolationIs400() throws Exception {
        mvc2().perform(get("/cv")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COM-4000")).andExpect(jsonPath("$.details[0]").isNotEmpty());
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

    @Test void lockConflictsMapTo409() throws Exception {
        for (String p : List.of("/optimistic", "/pessimistic", "/lock-timeout")) {
            mvc.perform(get(p).header("X-Request-Id", "req-9")).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("COM-4090"))
                    .andExpect(jsonPath("$.traceId").value("req-9"));
        }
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
