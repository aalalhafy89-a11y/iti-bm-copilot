package com.iti.bmcopilot.servicerequest;

import com.iti.bmcopilot.common.JsonSupport;
import com.iti.bmcopilot.identity.AppUser;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

@Service
public class RequestHistoryService {
    private final RequestHistoryRepository repository;

    public RequestHistoryService(RequestHistoryRepository repository) {
        this.repository = repository;
    }

    public void record(ServiceRequest r, AppUser actor, String action, RequestStatus from, RequestStatus to,
                       Map<String, ?> changes, String comment) {
        repository.save(new RequestHistoryEntry(r.getId(), actor, action, from, to,
                changes == null || changes.isEmpty() ? null : JsonSupport.toJson(changes), comment));
    }

    /** Field-level diff: {field: {"from": old, "to": new}}. */
    public static Map<String, Map<String, String>> diff(String oldTitle, Map<String, String> oldDetails,
                                                        String newTitle, Map<String, String> newDetails) {
        Map<String, Map<String, String>> diff = new LinkedHashMap<>();
        if (!oldTitle.equals(newTitle)) {
            diff.put("title", change(oldTitle, newTitle));
        }
        Set<String> keys = new LinkedHashSet<>(oldDetails.keySet());
        keys.addAll(newDetails.keySet());
        for (String k : keys) {
            String a = oldDetails.get(k);
            String b = newDetails.get(k);
            if (a == null ? b != null : !a.equals(b)) {
                diff.put(k, change(a, b));
            }
        }
        return diff;
    }

    private static Map<String, String> change(String from, String to) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("from", from);
        m.put("to", to);
        return m;
    }
}
