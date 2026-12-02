package com.iti.bmcopilot.knowledge.pipeline;

import com.iti.bmcopilot.knowledge.DocumentFormat;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Splits Markdown into sections by heading, so that citations can point to a section path. */
@Component
public class MarkdownDocumentExtractor implements DocumentExtractor {

    @Override
    public DocumentFormat format() {
        return DocumentFormat.MARKDOWN;
    }

    @Override
    public ExtractedDocument extract(byte[] content, String filename) {
        String text = new String(content, StandardCharsets.UTF_8);
        List<ExtractedDocument.Segment> segments = new ArrayList<>();
        String title = null;
        String[] path = new String[7];
        StringBuilder current = new StringBuilder();
        String currentSection = null;
        boolean inCode = false;

        for (String line : text.split("\\R", -1)) {
            if (line.strip().startsWith("```")) {
                inCode = !inCode;
            }
            int level = inCode ? 0 : headingLevel(line);
            if (level > 0) {
                flush(segments, currentSection, current);
                String heading = line.substring(level).strip();
                if (level == 1 && title == null) {
                    title = heading;
                }
                path[level] = heading;
                for (int i = level + 1; i < path.length; i++) {
                    path[i] = null;
                }
                currentSection = sectionPath(path);
            } else {
                current.append(line).append('\n');
            }
        }
        flush(segments, currentSection, current);
        String version = MetadataParser.version(text).orElse("1.0");
        return new ExtractedDocument(title != null ? title : filename, version, Math.max(1, segments.size()), segments);
    }

    private static void flush(List<ExtractedDocument.Segment> segments, String section, StringBuilder body) {
        if (!body.toString().isBlank()) {
            segments.add(new ExtractedDocument.Segment(null, section, body.toString()));
        }
        body.setLength(0);
    }

    private static int headingLevel(String line) {
        int i = 0;
        while (i < line.length() && i < 7 && line.charAt(i) == '#') {
            i++;
        }
        return i >= 1 && i <= 6 && line.length() > i && line.charAt(i) == ' ' ? i : 0;
    }

    /** Builds "H2 > H3" style paths; the document title (H1) is omitted as it is cited separately. */
    private static String sectionPath(String[] path) {
        StringBuilder sb = new StringBuilder();
        for (int i = 2; i < path.length; i++) {
            if (path[i] != null) {
                if (!sb.isEmpty()) {
                    sb.append(" > ");
                }
                sb.append(path[i]);
            }
        }
        return sb.isEmpty() ? (path[1] != null ? path[1] : null) : sb.toString();
    }
}
