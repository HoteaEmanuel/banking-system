package com.example.common.security;

import io.swagger.v3.oas.annotations.Hidden;

/** The authenticated user behind a request, for the service layer's ownership checks. */
@Hidden   // resolved from the gateway headers, not an API parameter: keep it out of the OpenAPI spec
public record Caller(String userId, boolean admin) {
}
