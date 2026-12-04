package com.wembleyibarra.creditscoring.model;

import java.util.Map;

/**
 * Error body for every 4xx/5xx the API returns. A client should never have
 * to guess why a request failed: the field that failed is named.
 */
public record ApiError(
        String timestamp,
        int status,
        String error,
        Map<String, String> fields
) {
}
