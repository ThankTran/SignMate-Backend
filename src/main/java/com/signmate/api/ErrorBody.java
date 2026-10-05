package com.signmate.api;

import java.util.*;
import org.slf4j.MDC;

public final class ErrorBody {

    private ErrorBody() {}

    public static Map<String, Object> of(int status, String code, String message) {
        Map<String, Object> result = new LinkedHashMap<>();

        result.put("status", status);
        result.put("code", code);
        result.put("message", message);
        result.put("requestId", MDC.get("requestId"));

        return result;
    }
}
