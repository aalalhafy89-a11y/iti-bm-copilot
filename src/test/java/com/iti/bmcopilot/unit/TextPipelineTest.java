package com.iti.bmcopilot.unit;

import com.iti.bmcopilot.knowledge.pipeline.ExtractedDocument;
import com.iti.bmcopilot.knowledge.pipeline.MarkdownDocumentExtractor;
import com.iti.bmcopilot.knowledge.pipeline.TextChunk;
import com.iti.bmcopilot.knowledge.pipeline.TextChunker;
import com.iti.bmcopilot.knowledge.pipeline.TextCleaner;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TextPipelineTest {

    @Test
    void markdownIsSplitIntoSectionsWithTitleAndVersion() {
        String md = "# Card Guide\n\nVersion: 3.2\n\n## Fees\n\nThe fee is EGP 100.\n\n### Waivers\n\nPayroll customers pay nothing.\n";
        ExtractedDocument doc = new MarkdownDocumentExtractor().extract(md.getBytes(StandardCharsets.UTF_8), "g.md");
        assertThat(doc.title()).isEqualTo("Card Guide");
        assertThat(doc.version()).isEqualTo("3.2");
        assertThat(doc.segments()).extracting(ExtractedDocument.Segment::section).contains("Fees", "Fees > Waivers");
    }

    @Test
    void cleanerRemovesFurnitureAndJoinsWrappedLines() {
        String raw = "SYNTHETIC TRAINING DOCUMENT - fictional\nThe replacement fee is\nEGP 100 for classic cards.\nPage 3 of 7\n• First item\n• Second item";
        String clean = new TextCleaner().clean(raw);
        assertThat(clean).doesNotContain("SYNTHETIC").doesNotContain("Page 3");
        assertThat(clean).contains("The replacement fee is EGP 100 for classic cards.");
        assertThat(clean).contains("- First item\n- Second item");
    }

    @Test
    void chunksRespectSizeOverlapAndNeverCrossPages() {
        StringBuilder page1 = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            page1.append("Sentence number ").append(i).append(" talks about debit cards and fees. ");
        }
        ExtractedDocument doc = new ExtractedDocument("T", "1", 2, List.of(
                new ExtractedDocument.Segment(1, null, page1.toString()),
                new ExtractedDocument.Segment(2, null, "A short second page about mobile wallets and their limits.")));
        List<TextChunk> chunks = new TextChunker(100, 20).chunk(doc);
        assertThat(chunks.size()).isGreaterThan(3);
        assertThat(chunks).allMatch(c -> c.text().split("\\s+").length <= 110);
        assertThat(chunks.get(chunks.size() - 1).pageNumber()).isEqualTo(2);
        assertThat(chunks.get(chunks.size() - 1).text()).doesNotContain("Sentence number");
        // overlap: the start of chunk 2 repeats the end of chunk 1
        String lastSentenceOfFirst = chunks.get(0).text().substring(chunks.get(0).text().lastIndexOf("Sentence number"));
        assertThat(chunks.get(1).text()).contains(lastSentenceOfFirst.strip());
    }
}
