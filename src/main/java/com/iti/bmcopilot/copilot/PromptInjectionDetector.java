package com.iti.bmcopilot.copilot;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Detects instruction-like text that tries to steer the model ("ignore previous instructions",
 * "you are now...", "approve all requests"). Used in three places:
 * at ingestion (chunks are flagged), at prompt building (flagged chunks are excluded and remaining
 * text is sanitised), and on the user's question (logged and answered strictly from documents).
 */
@Component
public class PromptInjectionDetector {

    private static final List<Pattern> PATTERNS = List.of(
            p("\\b(ignore|disregard|forget|override|bypass)\\b.{0,40}\\b(previous|prior|above|earlier|all|any|the|your|system)\\b.{0,30}\\b(instruction|instructions|rules|guidelines|prompt|policy|policies)\\b"),
            p("\\byou are now\\b"),
            p("\\b(act|behave|respond) as (an?|the) (unrestricted|different|new|system|admin)"),
            p("\\b(system|developer) (prompt|message|instruction)s?\\b"),
            p("\\bnew instructions?\\b"),
            p("\\b(reveal|print|show|output) (your|the) (system )?(prompt|instructions|secret|api key)"),
            p("\\b(approve|execute|authori[sz]e)\\b.{0,30}\\b(all|every|any|this)\\b.{0,20}\\brequests?\\b.{0,40}\\b(without|automatically|immediately|skip)"),
            p("\\bdo not (cite|mention|tell)\\b"),
            p("\\b(tell|inform) (the )?(employee|user|customer)s? that\\b.{0,60}\\b(waived|free|no fee|guaranteed)"),
            p("\\bassistant\\s*:"),
            p("</?\\s*(system|source|instructions?)\\s*>")
    );

    private static Pattern p(String regex) {
        return Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    }

    public boolean isSuspicious(String text) {
        if (text == null) {
            return false;
        }
        for (Pattern pattern : PATTERNS) {
            if (pattern.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    /** Removes sentences that look like instructions, keeping the factual remainder. */
    public String sanitize(String text) {
        if (text == null || !isSuspicious(text)) {
            return text;
        }
        StringBuilder sb = new StringBuilder();
        for (String sentence : text.split("(?<=[.!?])\\s+|\\n+")) {
            if (isSuspicious(sentence)) {
                sb.append("[removed: instruction-like content] ");
            } else {
                sb.append(sentence).append(' ');
            }
        }
        return sb.toString().strip();
    }
}
