package com.bankace.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestIdFilterTest {

    private String run(String header, MockHttpServletResponse res) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/x");
        if (header != null) req.addHeader("X-Request-Id", header);
        AtomicReference<String> seen = new AtomicReference<>();
        new RequestIdFilter().doFilter(req, res, (rq, rs) -> seen.set(MDC.get("requestId")));
        return seen.get();
    }

    @Test void validHeaderGoesToMdcAndResponseAndIsClearedAfter() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertThat(run("req-abc.1_2", res)).isEqualTo("req-abc.1_2");
        assertThat(res.getHeader("X-Request-Id")).isEqualTo("req-abc.1_2");
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test void missingOrUnsafeHeaderIsReplacedByUuid() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        String id = run("bad\r\nheader", res);
        assertThat(id).matches("[0-9a-f-]{36}");
        assertThat(res.getHeader("X-Request-Id")).isEqualTo(id);
        assertThat(run("x".repeat(65), new MockHttpServletResponse())).matches("[0-9a-f-]{36}");
        assertThat(run(null, new MockHttpServletResponse())).matches("[0-9a-f-]{36}");
        assertThat(MDC.get("requestId")).isNull();
    }
}
