package io.quarkiverse.wiremock.autostub.deployment.util;

import org.jboss.jandex.Type;

import java.util.Map;
import java.util.Set;

import static io.quarkiverse.wiremock.autostub.WiremockAutoStubConstants.EXAMPLE;

public class TypeHandler {
    private static final Set<String> PRIMITIVE_TYPES = Set.of(
            "int", "long", "double", "float", "boolean", "short", "byte", "char"
    );

    private static final Set<String> BOXED_TYPES = Set.of(
            "java.lang.Integer", "java.lang.Long", "java.lang.Double",
            "java.lang.Float", "java.lang.Boolean", "java.lang.Short",
            "java.lang.Byte", "java.lang.Character", "java.lang.String"
    );

    private static final Set<String> COLLECTION_TYPES = Set.of(
            "java.util.List", "java.util.Set", "java.util.Collection"
    );

    private static final Set<String> UNSUPPORTED_TYPES = Set.of(
            "java.util.Map",
            "java.io.File",
            "java.lang.Byte",
            "jakarta.ws.rs.core.Response",
            "com.fasterxml.jackson.databind.node.ObjectNode",
            "com.fasterxml.jackson.databind.node.ArrayNode",
            "io.vertx.core.json.JsonObject",
            "io.vertx.core.json.JsonArray"
    );

    private static final Set<String> REST_RESPONSE_TYPE = Set.of(
            "jakarta.ws.rs.core.Response",
            "javax.ws.rs.core.Response",
            "io.quarkus.rest.client.reactive.jaxrs.RestResponse",
            "org.jboss.resteasy.reactive.RestResponse"
    );

    public static boolean isPrimitive(Type type) {
        return PRIMITIVE_TYPES.contains(type.name().toString());
    }

    public static boolean isBoxed(Type type) {
        return BOXED_TYPES.contains(type.name().toString());
    }

    public static boolean isString(Type type) {
        return "java.lang.String".equals(type.name().toString());
    }

    public static boolean isCollection(Type type) {
        if (type.kind() != Type.Kind.PARAMETERIZED_TYPE) {
            return false;
        }
        return COLLECTION_TYPES.contains(type.asParameterizedType().name().toString());
    }

    public static boolean isUnsupported(Type type) {
        var realType = "";

        if (type.kind() == Type.Kind.PARAMETERIZED_TYPE) {
            realType = switch (type.asParameterizedType().name().toString()) {
                case "io.smallrye.mutiny.Uni" -> getUniType(type).name().toString();
                case "org.jboss.resteasy.reactive.RestResponse" -> getRestResponseType(type).name().toString();
                default -> isCollection(type) ? getCollectionElementType(type).name().toString() : "";
            };
        } else {
            realType = type.name().toString();
        }

        return UNSUPPORTED_TYPES.contains(realType);
    }

    public static boolean isVoid(Type type) {
        return type.kind() == Type.Kind.VOID || type.name().toString().equals("java.lang.Void");
    }

    public static boolean isRestResponse(Type type) {
        if (type.kind() != Type.Kind.PARAMETERIZED_TYPE) {
            return false;
        }
        return REST_RESPONSE_TYPE.contains(type.asParameterizedType().name().toString());
    }

    public static boolean isUni(Type type) {
        if (type.kind() != Type.Kind.PARAMETERIZED_TYPE) {
            return false;
        }
        return "io.smallrye.mutiny.Uni".equals(type.asParameterizedType().name().toString());
    }

    public static Type getCollectionElementType(Type collectionType) {
        if (!isCollection(collectionType)) {
            return null;
        }

        var args = collectionType.asParameterizedType().arguments();
        return args.isEmpty() ? null : args.get(0);
    }

    public static Type getUniType(Type uniType) {
        if (!isUni(uniType)) {
            return null;
        }

        var args = uniType.asParameterizedType().arguments();
        return args.isEmpty() ? null : args.get(0);
    }

    public static Type getRestResponseType(Type restResponseType) {
        if (!isRestResponse(restResponseType)) {
            return null;
        }

        var args = restResponseType.asParameterizedType().arguments();
        return args.isEmpty() ? null : args.get(0);
    }

    public static boolean shouldGenerateNull(Map<String, String> extensions) {
        var responseStatus = extensions.getOrDefault("x-wiremock-response-status", "200");
        var status = Integer.parseInt(responseStatus);
        if (status >= 400) {
            // For error statuses, often no body
            return !extensions.getOrDefault(EXAMPLE, "").isBlank();
        }

        return false;
    }
}