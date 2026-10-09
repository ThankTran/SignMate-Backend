package com.signmate.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.signmate.api.ErrorBody;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Bounds JSON bodies, including requests without Content-Length. */
@Component
@Order(-99) // After Spring Security (-100), whose CorsFilter adds response headers.
public class RequestBodyLimitFilter extends OncePerRequestFilter {

    private final ObjectMapper json;
    private final int maxBytes;

    public RequestBodyLimitFilter(
        ObjectMapper json,
        @Value("${app.max-request-bytes:1048576}") int maxBytes
    ) {
        this.json = json;
        if (maxBytes < 1 || maxBytes == Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid request body limit");
        }
        this.maxBytes = maxBytes;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain chain
    ) throws IOException, ServletException {
        if (!java.util.Set.of("POST", "PUT", "PATCH", "DELETE").contains(request.getMethod())) {
            chain.doFilter(request, response);

            return;
        }

        byte[] bytes =
            request.getContentLengthLong() > maxBytes
                ? null
                : request.getInputStream().readNBytes(maxBytes + 1);

        if (bytes == null || bytes.length > maxBytes) {
            response.setStatus(413);
            response.setContentType("application/json");
            json.writeValue(
                response.getOutputStream(),
                ErrorBody.of(413, "PAYLOAD_TOO_LARGE", "Request body exceeds the allowed size")
            );

            return;
        }

        chain.doFilter(
            new HttpServletRequestWrapper(request) {
                @Override
                public ServletInputStream getInputStream() {
                    ByteArrayInputStream input = new ByteArrayInputStream(bytes);

                    return new ServletInputStream() {
                        public int read() {
                            return input.read();
                        }

                        public boolean isFinished() {
                            return input.available() == 0;
                        }

                        public boolean isReady() {
                            return true;
                        }

                        public void setReadListener(ReadListener listener) {
                            throw new UnsupportedOperationException(
                                "Nonblocking request bodies are not supported"
                            );
                        }
                    };
                }

                @Override
                public BufferedReader getReader() {
                    return new BufferedReader(
                        new InputStreamReader(
                            getInputStream(),
                            java.nio.charset.StandardCharsets.UTF_8
                        )
                    );
                }
            },
            response
        );
    }
}
