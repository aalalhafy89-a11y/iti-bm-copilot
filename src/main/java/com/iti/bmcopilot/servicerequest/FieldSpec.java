package com.iti.bmcopilot.servicerequest;

import java.util.List;
import java.util.regex.Pattern;

/** Definition and validation rule of one request input field. */
public record FieldSpec(String name, String label, boolean required, String regex, List<String> allowedValues,
                        String hint) {

    public static FieldSpec text(String name, String label, boolean required, String regex, String hint) {
        return new FieldSpec(name, label, required, regex, List.of(), hint);
    }

    public static FieldSpec choice(String name, String label, boolean required, List<String> values) {
        return new FieldSpec(name, label, required, null, values, "One of " + String.join(", ", values));
    }

    /** @return an error message, or null when the value is valid */
    public String validate(String value) {
        if (value == null || value.isBlank()) {
            return null; // presence is checked separately
        }
        if (value.length() > 500) {
            return label + " must be at most 500 characters";
        }
        if (!allowedValues.isEmpty() && !allowedValues.contains(value)) {
            return label + " must be one of " + String.join(", ", allowedValues);
        }
        if (regex != null && !Pattern.matches(regex, value)) {
            return label + " is invalid (" + hint + ")";
        }
        return null;
    }
}
