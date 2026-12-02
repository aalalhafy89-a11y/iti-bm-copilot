package com.iti.bmcopilot.knowledge.pipeline;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads optional "Version: x.y" metadata lines that the corpus documents carry. */
final class MetadataParser {
    private static final Pattern VERSION = Pattern.compile("(?im)^\\s*\\**\\s*(?:document\\s+)?version\\s*\\**\\s*[:\\-]\\s*\\**\\s*([0-9][0-9A-Za-z.\\-]{0,30})");

    private MetadataParser() {
    }

    static Optional<String> version(String text) {
        Matcher m = VERSION.matcher(text);
        return m.find() ? Optional.of(m.group(1)) : Optional.empty();
    }
}
