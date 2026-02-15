package io.quarkiverse.wiremock.autostub.deployment.util;

import java.util.Map;

public class DefaultFakerValues {
    public static final Map<String, String> DEFAULT_FAKER_KEY_MAP =
            Map.ofEntries(
                    // Names
                    Map.entry("firstname", "firstname"),
                    Map.entry("first_name", "firstname"),
                    Map.entry("first-name", "firstname"),
                    Map.entry("name", "firstname"),

                    Map.entry("lastname", "lastname"),
                    Map.entry("last_name", "lastname"),
                    Map.entry("last-name", "lastname"),
                    Map.entry("familyname", "lastname"),
                    Map.entry("family", "family"),
                    Map.entry("surname", "lastname"),

                    // Contact
                    Map.entry("email", "email"),
                    Map.entry("phone", "phone"),
                    Map.entry("phonenumber", "phone"),
                    Map.entry("phone_number", "phone"),

                    // Address
                    Map.entry("street", "street"),
                    Map.entry("streetaddress", "street"),
                    Map.entry("street_address", "street"),
                    Map.entry("city", "city"),
                    Map.entry("zipcode", "zipcode"),
                    Map.entry("zip", "zipcode"),
                    Map.entry("zip_code", "zipcode"),
                    Map.entry("postalcode", "zipcode"),

                    Map.entry("country", "country"),

                    // Dates
                    Map.entry("birthdate", "birthdate"),
                    Map.entry("birth_date", "birthdate"),
                    Map.entry("dob", "birthdate"),

                    Map.entry("startdate", "startDate"),
                    Map.entry("start_date", "startDate"),
                    Map.entry("begindate", "beginDate"),
                    Map.entry("createdat", "createdAt"),
                    Map.entry("created_at", "createdAt"),

                    Map.entry("enddate", "endDate"),
                    Map.entry("end_date", "endDate"),
                    Map.entry("endedat", "endedAt"),
                    Map.entry("endsin", "endsIn"),

                    // Business / Commerce
                    Map.entry("company", "company"),
                    Map.entry("price", "price"),
                    Map.entry("product", "product"),

                    // Identifiers / misc
                    Map.entry("uuid", "uuid"),
                    Map.entry("id", "uuid"),

                    Map.entry("number", "number"),
                    Map.entry("amount", "number"),

                    Map.entry("boolean", "boolean"),
                    Map.entry("bool", "boolean")
            );

}
