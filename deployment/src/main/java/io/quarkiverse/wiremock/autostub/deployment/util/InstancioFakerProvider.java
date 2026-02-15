package io.quarkiverse.wiremock.autostub.deployment.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.logging.Log;
import net.datafaker.Faker;
import org.instancio.Instancio;
import org.instancio.settings.Settings;
import org.jboss.jandex.Type;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import static io.quarkiverse.wiremock.autostub.deployment.util.DefaultFakerValues.DEFAULT_FAKER_KEY_MAP;
import static java.lang.Math.max;
import static org.instancio.Select.field;
import static org.instancio.settings.Keys.COLLECTION_MAX_SIZE;
import static org.instancio.settings.Keys.COLLECTION_MIN_SIZE;
import static org.instancio.settings.Keys.SEED;

public class InstancioFakerProvider {
    public static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern FAKER_METHOD_PATTERN = Pattern.compile("^[a-z][a-zA-Z0-9]*(\\.[a-z][a-zA-Z0-9]*)*$");
    private static final Settings settings = Settings.create()
            .set(SEED, 54321L)
            .set(COLLECTION_MIN_SIZE, 1);

    private final Faker faker;
    private final Map<String, String> fieldMappings;
    private final int collectionSize;

    public InstancioFakerProvider(Locale locale, int collectionSize, Map<String, String> fieldMappings) {
        this.faker = new Faker(locale);
        this.collectionSize = collectionSize;
        this.fieldMappings = fieldMappings != null & !fieldMappings.isEmpty() ? fieldMappings : DEFAULT_FAKER_KEY_MAP;
    }

    public String generateResponse(Type returnType, String example, int collectionSize, Map<String, String> extensions) {
        if (example != null && !example.trim().isEmpty()) {
            return example;
        }

        if (TypeHandler.isUnsupported(returnType)) {
            Log.warnf("Wiremock AutoStub: Unsupported type %s detected. Customize it by adding your own @APIResponse(@Extension(key=EXAMPLE, value=\"example response\"))", returnType);
            return null;
        }

        if (TypeHandler.shouldGenerateNull(extensions)) {
            return null;
        }

        return generateForType(returnType, collectionSize, extensions);
    }

    private String generateForType(Type returnType, int collectionSize, Map<String, String> extensions) {
        if (TypeHandler.isVoid(returnType)) {
            return null;
        }

        // Handle RestResponse wrapper
        if (TypeHandler.isRestResponse(returnType)) {
            var innerType = TypeHandler.getRestResponseType(returnType);
            return generateForType(innerType, collectionSize, extensions);
        }

        // Handle Uni wrapper
        if (TypeHandler.isUni(returnType)) {
            var innerType = TypeHandler.getUniType(returnType);
            return generateForType(innerType, collectionSize, extensions);
        }

        // Handle primitives and boxed types
        if (TypeHandler.isPrimitive(returnType) || TypeHandler.isBoxed(returnType)) {
            return generatePrimitive(returnType);
        }

        // Handle String
        if (TypeHandler.isString(returnType)) {
            return faker.lorem().word();
        }

        // Handle collections
        if (TypeHandler.isCollection(returnType)) {
            var elementType = TypeHandler.getCollectionElementType(returnType);
            return generateCollection(returnType, elementType, collectionSize, extensions);
        }

        // Handle custom objects
        return generateObject(returnType.name().toString());
    }

    private String generatePrimitive(Type type) {
        var typeName = type.name().toString();

        var result = switch (typeName) {
            case "int", "java.lang.Integer" -> faker.number().numberBetween(1, 100);
            case "long", "java.lang.Long" -> faker.number().randomNumber();
            case "double", "java.lang.Double" -> faker.number().randomDouble(2, 1, 1000);
            case "float", "java.lang.Float" -> (float) faker.number().randomDouble(2, 1, 100);
            case "boolean", "java.lang.Boolean" -> faker.bool().bool();
            case "short", "java.lang.Short" -> (short) faker.number().numberBetween(1, 100);
            case "byte", "java.lang.Byte" -> (byte) faker.number().numberBetween(1, 10);
            case "char", "java.lang.Character" -> faker.letterify("?");
            default -> null;
        };

        return result != null ? String.valueOf(result) : null;
    }

    private String generateCollection(Type collectionType, Type elementType, int size, Map<String, String> extensions) {
        var collection = new ArrayList<>();
        var actualSize = max(size, 0);

        for (var i = 0; i < actualSize; i++) {
            collection.add(generateForType(elementType, 1, extensions));
        }

        // Return appropriate collection type
        var collectionName = collectionType.asParameterizedType().name().toString();
        var result = switch (collectionName) {
            case "java.util.Set" -> new LinkedHashSet<>(collection);
            default -> collection;
        };

        return toJson(result);
    }

    private Object generateForType(Type returnType, int collectionSize) {
        // Handle Uni wrapper
        if (TypeHandler.isUni(returnType)) {
            var innerType = TypeHandler.getUniType(returnType);
            return generateForType(innerType, collectionSize);
        }

        // Handle primitives and boxed types
        if (TypeHandler.isPrimitive(returnType) || TypeHandler.isBoxed(returnType)) {
            return generatePrimitive(returnType);
        }

        // Handle String
        if (TypeHandler.isString(returnType)) {
            return faker.lorem().word();
        }

        // Handle collections
        if (TypeHandler.isCollection(returnType)) {
            var elementType = TypeHandler.getCollectionElementType(returnType);
            return generateCollection(returnType, elementType, collectionSize);
        }

        // Handle custom objects
        return generateObject(returnType.name().toString());
    }

    private Object generateCollection(Type collectionType, Type elementType, int size) {
        var collection = new ArrayList<>();
        var actualSize = max(size, 1);

        for (var i = 0; i < actualSize; i++) {
            collection.add(generateForType(elementType, 1));
        }

        // Return appropriate collection type
        var collectionName = collectionType.asParameterizedType().name().toString();
        return switch (collectionName) {
            case "java.util.Set" -> new LinkedHashSet<>(collection);
            default -> collection;
        };
    }

    public String generateObject(String className) {
        try {
            var clazz = Class.forName(className);
            return generateModel(clazz);
        } catch (ClassNotFoundException e) {
            Log.warnf("Class not found: %s, using generic object", className);
            return generateGenericObject();
        }
    }

    private String generateModel(Class<?> clazz) {
        var modelBuilder = Instancio.of(clazz).withSettings(settings.set(COLLECTION_MAX_SIZE, max(1, this.collectionSize)));

        for (var field : clazz.getDeclaredFields()) {
            var name = field.getName();
            var type = field.getType();
            var fakerKey = this.fieldMappings.get(name);

            if (fakerKey != null) {
                Log.debugf("Found matching faker key %s", fakerKey);
                var fakerValue = mapFakerValue(fakerKey);

                if (fakerValue.getClass().isAssignableFrom(type) || type.isAssignableFrom(fakerValue.getClass())) {
                    Log.debugf("Adding faker value %s:%s", fakerKey, fakerValue);
                    modelBuilder = modelBuilder.supply(field(clazz, name), () -> fakerValue);
                }
            }
        }

        return toJson(modelBuilder.create());
    }

    private Object mapFakerValue(String fakerKey) {
        return switch (fakerKey.toLowerCase()) {
            case "firstname", "name", "first_name" -> faker.name().firstName();
            case "lastname", "last_name", "familyname" -> faker.name().lastName();
            case "family" -> faker.apple().type();
            case "email" -> faker.internet().emailAddress();
            case "country" -> faker.country().name();
            case "birthdate", "birth_date" -> faker.timeAndDate().birthday();
            case "city" -> faker.address().city();
            case "street" -> faker.address().streetAddress();
            case "zipcode", "zip_code" -> faker.address().zipCode();
            case "phone" -> faker.phoneNumber().phoneNumber();
            case "company" -> faker.company().name();
            case "yesNo", "yesOrNo" -> faker.bool().bool();
            case "number" -> faker.number().randomNumber();
            case "price" -> Double.parseDouble(faker.commerce().price());
            case "product" -> faker.commerce().productName();
            case "startDate", "beginDate", "createdAt" -> faker.timeAndDate().past();
            case "endDate", "endsIn", "endedAt" -> faker.timeAndDate().future();
            default -> {
                if (FAKER_METHOD_PATTERN.matcher(fakerKey).matches()) {
                    yield invokeFakerMethod(fakerKey);
                } else {
                    Log.debugf("Unknown faker key: %s, using lorem word", fakerKey);
                    yield faker.lorem().word();
                }
            }
        };
    }

    private Object invokeFakerMethod(String methodPath) {
        try {
            var parts = methodPath.split("\\.");
            var current = faker;

            for (var i = 0; i < parts.length - 1; i++) {
                var part = parts[i];
                var method = findMethod(current.getClass(), part);
                current = (Faker) method.invoke(current);
            }

            var finalMethodName = parts[parts.length - 1];
            var finalMethod = findMethod(current.getClass(), finalMethodName);

            var result = finalMethod.invoke(current);
            return result != null ? result.toString() : "";

        } catch (Exception e) {
            Log.errorf("Failed to invoke faker method %s: %s", methodPath, e.getMessage());
            return faker.lorem().word();
        }
    }

    private Method findMethod(Class<?> clazz, String methodName) throws NoSuchMethodException {
        return Arrays.stream(clazz.getMethods())
                .filter(m -> m.getName().equals(methodName) && m.getParameterCount() == 0)
                .findFirst()
                .orElseThrow(() -> new NoSuchMethodException(methodName));
    }

    private java.lang.reflect.Field findField(Class<?> clazz, String fieldName) {
        try {
            return clazz.getDeclaredField(fieldName);
        } catch (NoSuchFieldException e) {
            // Try parent class
            var superClass = clazz.getSuperclass();
            if (superClass != null) {
                return findField(superClass, fieldName);
            }
            return null;
        }
    }

    private String generateGenericObject() {
        return toJson(Map.of(
                "id", faker.number().randomNumber(),
                "name", faker.lorem().word(),
                "description", faker.lorem().sentence(),
                "createdAt", new Date(),
                "active", faker.bool().bool()
        ));
    }

    static String toJson(Object object) {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(object);
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }
}