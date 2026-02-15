package io.quarkiverse.wiremock.autostub.deployment;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkiverse.wiremock.autostub.WireMockAutoStubConfig;
import io.quarkiverse.wiremock.autostub.deployment.models.ApiResponseInfo;
import io.quarkiverse.wiremock.autostub.deployment.util.InstancioFakerProvider;
import io.quarkiverse.wiremock.autostub.deployment.util.TypeHandler;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.builditem.GeneratedResourceBuildItem;
import io.quarkus.logging.Log;
import io.smallrye.config.SmallRyeConfig;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jboss.jandex.AnnotationInstance;
import org.jboss.jandex.AnnotationTarget;
import org.jboss.jandex.AnnotationValue;
import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.DotName;
import org.jboss.jandex.MethodInfo;
import org.jboss.jandex.Type;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

import static io.quarkiverse.wiremock.autostub.WiremockAutoStubConstants.COLLECTION_SIZE;
import static io.quarkiverse.wiremock.autostub.WiremockAutoStubConstants.DELAY;
import static io.quarkiverse.wiremock.autostub.WiremockAutoStubConstants.EXAMPLE;
import static io.quarkiverse.wiremock.autostub.WiremockAutoStubConstants.HEADER;
import static io.quarkiverse.wiremock.autostub.WiremockAutoStubConstants.PATH;
import static io.quarkiverse.wiremock.autostub.WiremockAutoStubConstants.QUERYPARAM;
import static io.quarkiverse.wiremock.autostub.deployment.util.InstancioFakerProvider.MAPPER;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

public class WireMockRestClientStubGenerator {

    private static final String CLIENT_CREDENTIALS = "client_credentials";
    private static final String PASSWORD = "password";

    private final WireMockAutoStubConfig config;
    private final InstancioFakerProvider fakerProvider;

    public WireMockRestClientStubGenerator(WireMockAutoStubConfig config) {
        this.config = config;
        this.fakerProvider = new InstancioFakerProvider(config.fakerLocale(), config.defaultCollectionSize(), config.fieldMappings());
    }

    public void generateStubsForClient(ClassInfo clientInterface, BuildProducer<GeneratedResourceBuildItem> generatedResourceProducer) throws IOException {
        var clientName = clientInterface.simpleName();
        var basePath = extractBasePath(clientInterface);

        // Collect interface-level annotations
        var interfaceHeaders = extractHeaders(clientInterface);
        var interfaceQueryParams = extractQueryParams(clientInterface);
        extractBasicAuth(clientInterface, interfaceHeaders);
        var oidcServers = extractOidcClientServers(clientInterface, interfaceHeaders);

        Log.infof("Analyzing REST client: %s (base path: %s)", clientName, basePath);

        var stubs = generateStubsForMethod(basePath, clientInterface.methods(), interfaceHeaders, interfaceQueryParams);
        saveStubFile(stubs, clientInterface.simpleName(), generatedResourceProducer);
        saveOidcClientServer(oidcServers);
    }

    private ArrayNode generateStubsForMethod(String basePath, List<MethodInfo> methods, Map<String, String> interfaceHeaders, Map<String, String> interfaceQueryParams) {
        var result = MAPPER.createArrayNode();
        for (var method : methods) {
            if (method.isDefault()) {
                continue;
            }

            var httpMethod = extractHttpMethod(method);
            if (httpMethod == null) {
                continue;
            }

            var methodPath = extractMethodPath(method);
            var fullPath = combinePaths(basePath, methodPath);

            // Merge method-level params with interface-level params
            var headers = new HashMap<>(interfaceHeaders);
            headers.putAll(extractHeaders(method));

            var queryParams = new HashMap<>(interfaceQueryParams);
            queryParams.putAll(extractQueryParams(method));

            // Extract path parameters
            var pathParams = extractPathParameters(method);

            // Analyze APIResponse annotations
            var responses = extractApiResponses(method);

            // If no specific responses defined, create default one
            if (responses.isEmpty()) {
                Log.debug("No APIResponses found, creating a default one");
                responses.add(createDefaultResponse(determineStatusCode(httpMethod, -1)));
            }

            // Generate stub for each response
            for (var i = 0; i < responses.size(); i++) {
                var response = responses.get(i);
                var overriddenPath = overridePathIfNeeded(fullPath, response.extensions());
                var stub = createWireMockStub(
                        httpMethod,
                        overriddenPath,
                        pathParams,
                        headers,
                        queryParams,
                        response,
                        method.returnType()
                );
                var holder = MAPPER.createObjectNode();
                holder.put("javaMethod", method.name());
                holder.put("stub", stub);
                result.add(holder);
            }
        }
        return result;
    }

    private ObjectNode createWireMockStub(String httpMethod, String path, List<String> pathParams, Map<String, String> headers, Map<String, String> queryParams, ApiResponseInfo response, Type returnType) {
        var request = MAPPER.createObjectNode();
        var responseNode = MAPPER.createObjectNode();
        var stub = MAPPER.createObjectNode();

        // Build request matcher
        request.put("method", httpMethod);

        var actualStatusCode = determineStatusCode(httpMethod, response.statusCode());
        responseNode.put("status", actualStatusCode);

        // Handle path parameters
        var urlPathPattern = convertToWireMockPattern(path, pathParams);
        request.put("urlPathPattern", urlPathPattern);

        stub.put("priority", actualStatusCode != 401 ? config.stubPriority() : config.stubPriority() + 5);

        // Add headers to request
        if (!headers.isEmpty() && actualStatusCode != 401) {
            var headersNode = MAPPER.createObjectNode();
            headers.forEach((key, value) -> headersNode.put(key, MAPPER.createObjectNode().put("equalTo", value)));
            request.set("headers", headersNode);
        }

        // Add query parameters to request
        var queries = extractQueryParamsFromExtensions(response.extensions());
        if (!queries.isEmpty() || !queryParams.isEmpty()) {
            var queryParamsNode = MAPPER.createObjectNode();
            if (!queries.isEmpty()) {
                queries.forEach((key, value) -> queryParamsNode.set(key, value));
            }
            if (!queryParams.isEmpty()) {
                queryParams.forEach((key, value) -> queryParamsNode.put(key, MAPPER.createObjectNode().put("equalTo", value)));
            }
            request.set("queryParameters", queryParamsNode);
        }

        stub.set("request", request);

        if (response.delay() > 0) {
            responseNode.put("fixedDelayMilliseconds", response.delay());
        }

        // Generate response body if needed
        if (shouldGenerateBody(returnType, actualStatusCode, response.extensions())) {
            var responseBody = generateResponseBody(
                    returnType,
                    response.example(),
                    response.collectionSize(),
                    response.extensions()
            );

            addResponseBody(responseNode, responseBody, returnType, response.extensions());
            responseNode.set("transformers", toJsonTree("[\"response-template\"]"));
        }

        // Add response headers
        addResponseHeaders(responseNode, response.extensions(), returnType, path, httpMethod);
        stub.set("response", responseNode);

        return stub;
    }

    private int determineStatusCode(String httpMethod, int statusCode) {
        if (statusCode > 0) {
            return statusCode;
        }

        return switch (httpMethod) {
            case "POST" -> 201;
            case "DELETE" -> 204;
            default -> this.config.defaultStatusCode();
        };
    }

    private Object generateResponseBody(Type returnType, String example, int collectionSize, Map<String, String> extensions) {
        return fakerProvider.generateResponse(returnType, example, collectionSize, extensions);
    }

    private void addResponseBody(ObjectNode responseNode, Object responseBody, Type returnType, Map<String, String> extensions) {
        if (responseBody == null) {
            // For null responses, WireMock will send empty body
            return;
        }

        if (extensions != null && !extensions.getOrDefault(EXAMPLE, "").isBlank()) {
            responseNode.put("body", extensions.get(EXAMPLE));
            return;
        }

        // Handle RestResponse structure
        if (TypeHandler.isRestResponse(returnType) && responseBody instanceof Map<?, ?> restResponseMap) {
            handleRestResponse(responseNode, restResponseMap, returnType);
            return;
        }

        // Normal response
        addBodyContent(responseNode, responseBody, returnType);
    }

    private static JsonNode toJsonTree(String exampleBody) {
        try {
            return MAPPER.readTree(exampleBody);
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }

    private void handleRestResponse(ObjectNode responseNode, Map<?, ?> restResponseMap, Type returnType) {
        // Extract status from RestResponse structure
        var status = restResponseMap.get("status");
        if (status instanceof Number) {
            responseNode.put("status", ((Number) status).intValue());
        }

        // Extract headers
        var headers = restResponseMap.get("headers");
        if (headers instanceof Map) {
            var existingHeaders = responseNode.get("headers");
            var headersNode = existingHeaders != null ?
                    (ObjectNode) existingHeaders : MAPPER.createObjectNode();

            ((Map<?, ?>) headers).forEach((key, value) -> {
                if (key != null && value != null) {
                    var headerArray = MAPPER.createArrayNode();
                    headerArray.add(value.toString());
                    headersNode.set(key.toString(), headerArray);
                }
            });

            responseNode.set("headers", headersNode);
        }

        // Extract content
        var content = restResponseMap.get("content");
        if (content != null) {
            var innerType = TypeHandler.getRestResponseType(returnType);
            addBodyContent(responseNode, content, innerType);
        }
    }

    private void addBodyContent(ObjectNode responseNode, Object content, Type contentType) {
        if (content == null) {
            // Null content = no body
            return;
        }

        // Determine how to format the response based on type
        if (shouldGenerateJsonBody(contentType)) {
            responseNode.set("jsonBody", toJsonTree((String) content));
        } else {
            // For primitives, strings, etc.
            responseNode.put("body", content.toString());
        }
    }

    private void addResponseHeaders(ObjectNode responseNode, Map<String, String> extensions, Type returnType, String path, String httpMethod) {
        var headersNode = MAPPER.createObjectNode();
        var addedHeaders = false;

        // Add Content-Type header based on response type
        if (shouldGenerateJsonBody(returnType) && !extensions.containsKey("x-wiremock-header-Content-Type")) {
            headersNode.put("Content-Type", "application/json");
            addedHeaders = true;
        }

        // Add Location header for POST with void return
        if (shouldAddLocationHeader(returnType, httpMethod)) {
            var location = config.baseUrl().orElse("") + path + "/" + ThreadLocalRandom.current().nextInt(1000);
            headersNode.put("Location", location);
            addedHeaders = true;
        }

        // Add headers from extensions
        extensions.forEach((key, value) -> {
            if (key.startsWith(HEADER)) {
                var headerName = key.substring(HEADER.length());
                headersNode.put(headerName, value);
            }
        });

        if (addedHeaders || !headersNode.isEmpty()) {
            responseNode.set("headers", headersNode);
        }
    }

    private boolean shouldGenerateBody(Type returnType, int statusCode, Map<String, String> extensions) {
        extensions.put("x-wiremock-response-status", String.valueOf(statusCode));

        if (statusCode >= 400) {
            var generateErrorBody = extensions.getOrDefault(EXAMPLE, "");
            return !generateErrorBody.isBlank();
        }

        var exampleResponse = extensions.get(EXAMPLE);
        if (exampleResponse != null && !exampleResponse.isBlank()) {
            return true;
        }

        // Check for explicit error status
        if (TypeHandler.shouldGenerateNull(extensions)) {
            return false;
        }

        // For RestResponse with content
        if (TypeHandler.isRestResponse(returnType) && !TypeHandler.isVoid(TypeHandler.getRestResponseType(returnType))) {
            return true;
        }

        // Don't generate body for void return types
        return !TypeHandler.isVoid(returnType);
    }

    private boolean shouldGenerateJsonBody(Type returnType) {
        // JSON body for complex types
        return !TypeHandler.isPrimitive(returnType) &&
               !TypeHandler.isBoxed(returnType) &&
               !TypeHandler.isString(returnType) &&
               !TypeHandler.isVoid(returnType);
    }

    private boolean shouldAddLocationHeader(Type returnType, String httpMethod) {
        return TypeHandler.isVoid(returnType) && "post".equalsIgnoreCase(httpMethod);
    }

    private String convertToWireMockPattern(String path, List<String> pathParams) {
        var pattern = path;
        for (var param : pathParams) {
            pattern = pattern.replace("{" + param + "}", "[^/]+");
        }
        return pattern;
    }

    private void saveStubFile(ArrayNode stubs, String clientName, BuildProducer<GeneratedResourceBuildItem> producer) throws IOException {
        var fileName = "%s-%s-%s-%d-%d.json";
        var index = 1;
        for (var holder : stubs) {
            var stub = holder.get("stub");
            var json = MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(stub);
            var outputPath = Paths.get(
                    config.outputDirectory(),
                    fileName.formatted(
                            clientName,
                            holder.get("javaMethod").asText(),
                            stub.get("request").get("method").asText(),
                            stub.get("response").get("status").asInt(),
                            index++
                    )
            );

            Files.createDirectories(outputPath.getParent());
            Files.writeString(outputPath, json, UTF_8);

            // Register as generated resource
            producer.produce(new GeneratedResourceBuildItem("META-INF/wiremock/autostub/" + fileName, json.getBytes(UTF_8)));
            Log.infof("Generated WireMock stub: %s", outputPath);
        }
    }

    private void saveOidcClientServer(Map<String, String> grantTypes) throws IOException {
        if (grantTypes.isEmpty()) {
            Log.debug("no oauth clients found");
            return;
        }

        var outputPath = Paths.get(config.outputDirectory());
        Files.createDirectories(outputPath);

        for (var grantType : grantTypes.values()) {
            var resourceName = switch (grantType) {
                case "client", CLIENT_CREDENTIALS -> "oauth-client-credentials-mock.json";
                case PASSWORD -> "oauth-password-mock.json";
                default -> null;
            };

            if (resourceName == null) {
                continue;
            }

            try (var in = getClass().getClassLoader().getResourceAsStream(resourceName)) {
                if (in == null) {
                    throw new FileNotFoundException("Resource not found: " + resourceName);
                }
                Files.copy(in, outputPath.resolve(resourceName), REPLACE_EXISTING);
            }
        }
    }

    private List<ApiResponseInfo> extractApiResponses(MethodInfo method) {
        var responses = new ArrayList<ApiResponseInfo>();

        // Get ALL APIResponse annotations (not just one)
        var apiResponseAnnotations = method.annotations().stream()
                .filter(ann -> {
                    var name = ann.name().toString();
                    return name.contains("APIResponse") && !name.contains("APIResponses");
                })
                .toList();

        // Also check for @APIResponses (container for multiple @APIResponse)
        var apiResponsesContainer = method.annotation(DotName.createSimple("org.eclipse.microprofile.openapi.annotations.responses.APIResponses"));

        if (apiResponsesContainer != null) {
            // Extract responses from the container
            var value = apiResponsesContainer.value("value");
            if (value != null) {
                var nestedResponses = value.asNestedArray();
                for (var nestedResponse : nestedResponses) {
                    responses.add(extractApiResponseFromAnnotation(nestedResponse));
                }
            }
        }

        // Also handle individual @APIResponse annotations
        for (var response : apiResponseAnnotations) {
            responses.add(extractApiResponseFromAnnotation(response));
        }

        return responses;
    }

    private ApiResponseInfo extractApiResponseFromAnnotation(AnnotationInstance response) {
        var statusCode = extractStatusCode(response);
        var extensions = extractExtensions(response);

        var example = extensions.get(EXAMPLE);
        var delay = Integer.parseInt(extensions.getOrDefault(DELAY, "0"));
        var size = Integer.parseInt(extensions.getOrDefault(COLLECTION_SIZE, String.valueOf(config.defaultCollectionSize())));

        return new ApiResponseInfo(statusCode, example, delay, size, extensions);
    }

    private ApiResponseInfo createDefaultResponse(int status) {
        return new ApiResponseInfo(
                status,
                null,
                config.defaultDelay(),
                config.defaultCollectionSize(),
                new HashMap<>()
        );
    }

    private int extractStatusCode(AnnotationInstance response) {
        var statusCodeValue = response.value("responseCode");
        if (statusCodeValue != null) {
            return Integer.parseInt(statusCodeValue.asString());
        }
        return -1;
    }

    private Map<String, String> extractExtensions(AnnotationInstance response) {
        var extensions = new HashMap<String, String>();
        var extensionsValue = response.value("extensions");

        if (extensionsValue != null) {
            var extensionArray = extensionsValue.asNestedArray();
            for (var extension : extensionArray) {
                var name = extension.value("name").asString();
                var value = extension.value("value").asString();
                extensions.put(name, value);
            }
        }

        return extensions;
    }

    private String extractBasePath(ClassInfo classInfo) {
        var pathAnn = classInfo.classAnnotation(DotName.createSimple("jakarta.ws.rs.Path"));
        return pathAnn != null ? pathAnn.value().asString() : "";
    }

    private String extractHttpMethod(MethodInfo method) {
        for (var annotation : method.annotations()) {
            var name = annotation.toString();
            if (name.contains("GET") || name.contains("POST") ||
                name.contains("PUT") || name.contains("DELETE") ||
                name.contains("PATCH")) {
                return name.substring(1);
            }
        }
        return null;
    }

    private Map<String, String> extractHeaders(AnnotationTarget target) {
        return extractParams(target, Set.of(
                                     "org.eclipse.microprofile.rest.client.annotation.ClientHeaderParam",
                                     "io.quarkus.rest.client.reactive.ClientHeaderParam"
                             )
        );
    }

    private Map<String, String> extractQueryParams(AnnotationTarget target) {
        return extractParams(target, Set.of(
                                     "org.eclipse.microprofile.rest.client.annotation.ClientQueryParam",
                                     "io.quarkus.rest.client.reactive.ClientQueryParam"
                             )
        );
    }

    private Map<String, ObjectNode> extractQueryParamsFromExtensions(Map<String, String> extensions) {
        var result = Map.<String, ObjectNode>of();
        if (extensions != null && !extensions.isEmpty()) {
            var queries = extensions.entrySet().stream()
                    .filter(ext -> ext.getKey().contains(QUERYPARAM))
                    .toList();

            if (!queries.isEmpty()) {
                result = new HashMap<>();
                for (var qp : queries) {
                    var paramName = qp.getKey().substring(QUERYPARAM.length());
                    var value = qp.getValue();
                    var operator = "equalTo";
                    if (value.indexOf(':') > 0) {
                        var split = value.split(":");
                        operator = split[0];
                        value = split[1];
                    }
                    result.put(paramName, MAPPER.createObjectNode().put(operator, value));
                }
            }
        }
        return result;
    }

    private Map<String, String> extractParams(AnnotationTarget target, Set<String> annotationNames) {
        var result = new HashMap<String, String>();
        var annotations = target instanceof ClassInfo ci ? ci.classAnnotations() : ((MethodInfo) target).annotations();

        for (var ann : annotations) {
            var annotationName = ann.name().toString();

            if (annotationNames.contains(annotationName)) {
                extractParamValue(ann, result);
            }

            // Also check for container annotations
            if (annotationName.endsWith("Params")) {
                var value = ann.value("value");
                if (value != null) {
                    var nestedParams = value.asNestedArray();
                    for (var param : nestedParams) {
                        extractParamValue(param, result);
                    }
                }
            }
        }

        return result;
    }

    private void extractParamValue(AnnotationInstance param, Map<String, String> result) {
        var nameValue = param.value("name");
        if (nameValue == null) {
            return;
        }

        var key = nameValue.asString();

        // Try different value fields
        var valueValue = param.value("value");
        if (valueValue != null) {
            if (valueValue.kind() == AnnotationValue.Kind.ARRAY) {
                // Quarkus style: value is an array
                var arrayValues = valueValue.asStringArray();
                if (arrayValues != null && arrayValues.length > 0) {
                    result.put(key, arrayValues[0]);
                }
            } else {
                // MicroProfile style: value is a string
                result.put(key, valueValue.asString());
            }
        }
    }

    private void extractBasicAuth(AnnotationTarget target, Map<String, String> result) {
        var annotation = target.annotation("io.quarkus.rest.client.reactive.ClientBasicAuth");
        if (annotation != null) {
            var username = annotation.value("username").asString();
            var password = annotation.value("password").asString();
            if (!username.isBlank() && !password.isBlank()) {
                var config = ConfigProvider.getConfig();
                try {
                    if (username.startsWith("${")) {
                        username = config.getValue(username.substring(2, username.length() - 1), String.class);
                    }

                    if (password.startsWith("${")) {
                        password = config.getValue(password.substring(2, password.length() - 1), String.class);
                    }
                    result.put("Authorization", "Basic " + Base64.getUrlEncoder().encodeToString("%s:%s".formatted(username, password).getBytes(UTF_8)));
                } catch (Exception e) {
                    Log.error(e);
                }
            }
        }
    }

    private String extractMethodPath(MethodInfo method) {
        var pathAnn = method.annotation(DotName.createSimple("jakarta.ws.rs.Path"));
        return pathAnn != null ? pathAnn.value().asString() : "";
    }

    private List<String> extractPathParameters(MethodInfo method) {
        return method.annotations().stream()
                .filter(ann -> ann.name().toString().contains("RestPath"))
                .map(ann -> {
                    var paramValue = ann.value();
                    return paramValue != null ? paramValue.asString() : "";
                })
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    private Map<String, String> extractOidcClientServers(ClassInfo clientInterface, Map<String, String> headers) {
        var config = (SmallRyeConfig) ConfigProvider.getConfig();
        return clientInterface.annotations().stream()
                .filter(ann -> ann.name().toString().equals("io.quarkus.oidc.client.filter.OidcClientFilter"))
                .findFirst()
                .map(ann -> {
                    var key = ann.value() != null && !ann.value().toString().isBlank() ? "%s.".formatted(ann.value().asString()) : "";
                    var configKey = "quarkus.oidc-client.%sgrant-type".formatted(key);
                    var configValue = config.getOptionalValue(configKey, String.class);

                    Map<String, String> result;
                    if (configValue.isPresent()) {
                        result = Map.of(configKey, configValue.get());
                    } else {
                        result = Map.of("default", CLIENT_CREDENTIALS);
                    }
                    headers.put("Authorization", "Bearer DUMMY_BEARER_TOKEN");
                    Log.debugf("Found OIDC Client Server: %s", result);
                    return result;
                })
                .orElseGet(() -> Map.of());
    }

    private String overridePathIfNeeded(String originalPath, Map<String, String> extensions) {
        // Check for path override extension patterns
        var overriddenPath = originalPath;

        // Handle path parameter overrides (e.g., x-wiremock-path-family)
        for (var entry : extensions.entrySet()) {
            var key = entry.getKey();
            var value = entry.getValue();

            // Check for patterns like x-wiremock-path-{paramName}
            if (key.startsWith(PATH)) {
                var paramName = key.substring(PATH.length());

                // Replace {paramName} with the value from extension
                var paramPattern = "\\{" + paramName + "\\}";
                overriddenPath = overriddenPath.replaceAll(paramPattern, value);
            }
        }

        if (overriddenPath.matches(".*\\{.*\\}")) {
            overriddenPath = overriddenPath.replaceAll("\\{[\\w\\d\\.\\*-_]+\\}", ".*");
        }
        return overriddenPath;
    }

    private String combinePaths(String basePath, String methodPath) {
        return switch (basePath) {
            case String s when s.isEmpty() -> methodPath;
            default -> switch (methodPath) {
                case String s when s.isEmpty() -> basePath;
                default -> {
                    if (basePath.endsWith("/") && methodPath.startsWith("/")) {
                        yield basePath + methodPath.substring(1);
                    } else if (!basePath.endsWith("/") && !methodPath.startsWith("/")) {
                        yield basePath + "/" + methodPath;
                    } else {
                        yield basePath + methodPath;
                    }
                }
            };
        };
    }

}