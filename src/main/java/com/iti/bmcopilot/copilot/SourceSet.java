package com.iti.bmcopilot.copilot;

import com.iti.bmcopilot.retrieval.RetrievedPassage;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Passages numbered S1..Sn as they are shown to the model. Suspicious passages are excluded. */
public record SourceSet(Map<String, RetrievedPassage> byId, int excludedSuspicious) {

    public static SourceSet of(List<RetrievedPassage> passages) {
        Map<String, RetrievedPassage> map = new LinkedHashMap<>();
        int excluded = 0;
        for (RetrievedPassage p : passages) {
            if (p.suspicious()) {
                excluded++;
                continue;
            }
            map.put("S" + (map.size() + 1), p);
        }
        return new SourceSet(map, excluded);
    }

    public boolean isEmpty() {
        return byId.isEmpty();
    }
}
