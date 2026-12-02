package com.iti.bmcopilot.servicerequest;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Business validation of request fields. Drafts may be incomplete (format rules only);
 * submission and supervisor edits require every required field ({@code complete = true}).
 */
@Component
public class RequestValidator {

    public List<String> validate(RequestCategory category, String title, Map<String, String> details, boolean complete) {
        List<String> errors = new ArrayList<>();
        if (title == null || title.isBlank()) {
            errors.add("title: must not be blank");
        } else if (title.length() > 200) {
            errors.add("title: must be at most 200 characters");
        }
        Map<String, String> values = details == null ? Map.of() : details;
        for (String key : values.keySet()) {
            if (category.field(key).isEmpty()) {
                errors.add(key + ": unknown field for category " + category);
            }
        }
        for (FieldSpec spec : category.fields()) {
            String value = values.get(spec.name());
            if (complete && spec.required() && (value == null || value.isBlank())) {
                errors.add(spec.name() + ": " + spec.label() + " is required");
                continue;
            }
            String error = spec.validate(value);
            if (error != null) {
                errors.add(spec.name() + ": " + error);
            }
        }
        return errors;
    }

    public List<String> missingRequired(RequestCategory category, Map<String, String> details) {
        return category.fields().stream()
                .filter(FieldSpec::required)
                .filter(f -> details.get(f.name()) == null || details.get(f.name()).isBlank())
                .map(FieldSpec::name)
                .toList();
    }
}
