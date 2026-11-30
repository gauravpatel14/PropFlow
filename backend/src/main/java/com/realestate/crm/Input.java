package com.realestate.crm;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Set;

record Input(Map<String,Object> values) {
    String text(String key, int max, boolean required) {
        Object value = values.get(key);
        if (value == null || value instanceof String string && string.isBlank()) {
            if (required) throw ApiError.bad(key+" is required.");
            return null;
        }
        if (!(value instanceof String string) || string.strip().length() > max) throw ApiError.bad(key+" is invalid.");
        return string.strip();
    }

    String name(String key) {
        String name = text(key,100,true);
        if (name.length()<2) throw ApiError.bad(key+" must have at least two characters.");
        return name;
    }

    String choice(String key, Set<String> choices) {
        String value = text(key,100,true);
        if (!choices.contains(value)) throw ApiError.bad(key+" is invalid.");
        return value;
    }

    String password(boolean required) {
        Object value = values.get("password");
        if (value == null || "".equals(value)) {
            if (required) throw ApiError.bad("Password is required.");
            return null;
        }
        if (!(value instanceof String password)) throw ApiError.bad("Password is invalid.");
        return password;
    }

    static String email(String address) {
        if (address == null || !address.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") || address.length()>254) throw ApiError.bad("Email is invalid.");
        return address.toLowerCase(java.util.Locale.ROOT);
    }

    String email(boolean required) {
        String value = text("email",254,required);
        return value == null ? null : email(value);
    }

    String phone() {
        String phone = text("phone",32,false);
        if (phone != null && !phone.matches("(?:[0-9]{10}|\\+[1-9][0-9]{7,14})")) throw ApiError.bad("Enter a 10-digit Indian number or an international number with country code.");
        return phone;
    }

    BigDecimal amount(String key, boolean required, boolean positive, int integerDigits) {
        Object value = values.get(key);
        if (value == null && !required) return null;
        if (value instanceof Number number) {
            BigDecimal decimal = new BigDecimal(number.toString());
            if (decimal.signum() >= (positive ? 1 : 0) && decimal.stripTrailingZeros().scale() <= 2
                && decimal.precision()-decimal.scale() <= integerDigits) return decimal;
        }
        throw ApiError.bad(key+" is outside its permitted range or precision.");
    }

    Long id(String key, boolean required) {
        Number value = number(key,required,1,Long.MAX_VALUE);
        return value == null ? null : value.longValue();
    }

    Integer integer(String key, boolean required) {
        Number value = number(key,required,0,Integer.MAX_VALUE);
        return value == null ? null : value.intValue();
    }

    private Number number(String key, boolean required, long min, long max) {
        Object value = values.get(key);
        if (value == null && !required) return null;
        if (value instanceof Integer || value instanceof Long) {
            Number number = (Number)value;
            if (number.longValue() >= min && number.longValue() <= max) return number;
        }
        throw ApiError.bad(key+" is invalid.");
    }

    boolean flag(String key) {
        if (values.get(key) instanceof Boolean flag) return flag;
        throw ApiError.bad(key+" must be true or false.");
    }

    Timestamp date(String key) {
        try {
            return Timestamp.from(Instant.parse(text(key,40,true)));
        } catch (DateTimeParseException | IllegalArgumentException error) {
            throw ApiError.bad(key+" must be a valid date and time.");
        }
    }
}
