package com.example.productcatalog;

import com.example.productcatalog.configs.GatewayFilter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

class PublicBatchFilterTest {
    private final GatewayFilter filter = new GatewayFilter("x".repeat(32));

    @Test
    void anonymousBatchCanPassWithoutCookiesOrCsrf() throws Exception {
        assertEquals(200, status("POST", "/products/by-ids"));
    }

    @Test
    void onlyExactBatchPostIsExemptFromWriteProtection() throws Exception {
        assertEquals(401, status("POST", "/products"));
        assertEquals(401, status("POST", "/products/by-ids/"));
        assertEquals(401, status("POST", "/products/search/reindex"));
        assertEquals(401, status("DELETE", "/products/by-ids"));
        assertEquals(401, status("PUT", "/products/by-ids"));
    }

    private int status(String method, String path) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        request.addHeader("X-User-Roles", "ROLE_ADMIN");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        if (response.getStatus() == 200) {
            assertSame(request, chain.getRequest());
        }
        return response.getStatus();
    }
}
