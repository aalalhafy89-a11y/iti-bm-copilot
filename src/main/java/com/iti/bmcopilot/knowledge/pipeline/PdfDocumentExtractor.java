package com.iti.bmcopilot.knowledge.pipeline;

import com.iti.bmcopilot.knowledge.DocumentFormat;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Extracts text page by page with PDFBox, so that citations can point to exact pages. */
@Component
public class PdfDocumentExtractor implements DocumentExtractor {

    @Override
    public DocumentFormat format() {
        return DocumentFormat.PDF;
    }

    @Override
    public ExtractedDocument extract(byte[] content, String filename) {
        try (PDDocument pdf = Loader.loadPDF(content)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            int pages = pdf.getNumberOfPages();
            List<ExtractedDocument.Segment> segments = new ArrayList<>();
            StringBuilder all = new StringBuilder();
            for (int p = 1; p <= pages; p++) {
                stripper.setStartPage(p);
                stripper.setEndPage(p);
                String text = stripper.getText(pdf);
                all.append(text).append('\n');
                if (!text.isBlank()) {
                    String heading = firstHeading(text);
                    String body = heading == null ? text : text.replaceFirst("^\\s*" + java.util.regex.Pattern.quote(heading), "");
                    segments.add(new ExtractedDocument.Segment(p, heading, body));
                }
            }
            String title = pdf.getDocumentInformation() != null && pdf.getDocumentInformation().getTitle() != null
                    && !pdf.getDocumentInformation().getTitle().isBlank()
                    ? pdf.getDocumentInformation().getTitle().strip()
                    : firstLine(all.toString(), filename);
            String version = MetadataParser.version(all.toString()).orElse("1.0");
            return new ExtractedDocument(title, version, pages, segments);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot read PDF " + filename + ": " + e.getMessage(), e);
        }
    }

    private static String firstLine(String text, String fallback) {
        for (String line : text.split("\\R")) {
            if (!line.isBlank()) {
                return line.strip();
            }
        }
        return fallback;
    }

    /** Uses the first short, non-sentence line of the page as an approximate section heading. */
    private static String firstHeading(String text) {
        for (String line : text.split("\\R")) {
            String l = line.strip();
            if (l.isEmpty()) {
                continue;
            }
            if (l.length() <= 80 && !l.endsWith(".") && !l.matches("(?i)page \\d+.*")) {
                return l;
            }
            return null;
        }
        return null;
    }
}
