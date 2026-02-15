package io.quarkiverse.wiremock.autostub.deployment.models;

import java.util.Map;

public record ApiResponseInfo(
        int statusCode,
        String example,
        int delay,
        int collectionSize,
        Map<String, String> extensions
) {}

