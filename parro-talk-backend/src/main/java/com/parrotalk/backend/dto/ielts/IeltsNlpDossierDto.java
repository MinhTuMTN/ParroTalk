package com.parrotalk.backend.dto.ielts;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class IeltsNlpDossierDto {

    private boolean languageToolAvailable;

    // Word & Prompt-copying metrics
    private int rawWordCount;
    private int netWordCount;
    private int promptCopiedWords;
    private double promptCopiedRatio;
    private int paragraphCount;
    private int sentenceCount;
    private List<Integer> wordsPerParagraph;
    private double avgSentenceLength;
    private double sentenceLengthStdDev;
    private double bulletPointLineRatio;
    private boolean meetsMinWordCount;

    // Grammar, Spelling, Punctuation findings
    private int grammarIssueCount;
    private int spellingIssueCount;
    private int punctuationIssueCount;
    private int wordChoiceIssueCount;
    private int styleIssueCount;
    private int totalBlockingIssues;
    private double errorsPer100Words;
    private double spellingErrorsPer100Words;
    private int sentencesWithErrors;
    private double estimatedErrorFreeSentenceRatio;
    private String spellingVariantProfile;

    // Syntactic complexity
    private int simpleSentenceCount;
    private int compoundSentenceCount;
    private int complexSentenceCount;
    private double complexSentenceRatio;
    private int subordinateClauseCount;
    private int relativeClauseCount;
    private int passiveVoiceCount;
    private int modalVerbCount;

    // Lexical Resource metrics
    private int uniqueLemmaCount;
    private double typeTokenRatio;
    private double mtldScore;
    @Builder.Default
    private Map<String, Integer> cefrCounts = new LinkedHashMap<>();
    private double advancedVocabPct;
    private int awlWordCount;
    private double awlCoveragePct;
    @Builder.Default
    private List<String> awlWordsUsed = new ArrayList<>();
    @Builder.Default
    private List<WordFrequencyItem> overusedContentWords = new ArrayList<>();
    private int informalContractionCount;
    @Builder.Default
    private List<String> informalSlangHits = new ArrayList<>();

    // Coherence & Cohesion metrics
    @Builder.Default
    private Map<String, Integer> cohesiveDeviceCounts = new LinkedHashMap<>();
    private int frontLoadedLinkerCount;
    private double frontLoadedLinkerRatio;
    private boolean mechanicalCohesionFlag;
    private double adjacentSentenceLexicalOverlap;
    private int singleSentenceParagraphCount;

    // Task-specific signals
    @Builder.Default
    private List<String> matchedDataFigures = new ArrayList<>();
    @Builder.Default
    private List<String> unmatchedDataFigures = new ArrayList<>();
    private boolean hasOverviewSignalPhrase;
    private boolean hasPersonalOpinionViolation;
    private boolean hasGreeting;
    private boolean hasSignOff;
    private Boolean salutationSignOffConsistent;
    @Builder.Default
    private List<String> registerMismatchSignals = new ArrayList<>();
    private double promptKeywordCoverageRatio;
    private boolean hasIntroductionAndConclusion;

    @Builder.Default
    private List<NlpRuleIssue> languageToolIssues = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WordFrequencyItem {
        private String lemma;
        private int count;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class NlpRuleIssue {
        private String ruleId;
        private String type;
        private String severity;
        private int offset;
        private int length;
        private String original;
        private String suggestion;
        private String explanation;
    }

    public String toCompactPromptSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("OBJECTIVE NLP DOSSIER (LanguageTool=").append(languageToolAvailable ? "ON" : "FALLBACK").append("):\n");
        sb.append(String.format("- Length: rawWords=%d, netWords=%d, promptCopiedWords=%d (%.1f%%), paragraphs=%d, sentences=%d, avgSentLen=%.1f, bulletRatio=%.2f\n",
                rawWordCount, netWordCount, promptCopiedWords, promptCopiedRatio * 100.0,
                paragraphCount, sentenceCount, avgSentenceLength, bulletPointLineRatio));
        sb.append(String.format("- Accuracy: grammarIssues=%d, spellingIssues=%d, punctuationIssues=%d, errorsPer100Words=%.2f, spellingPer100Words=%.2f, estErrorFreeSentences=%.1f%%, variant=%s\n",
                grammarIssueCount, spellingIssueCount, punctuationIssueCount,
                errorsPer100Words, spellingErrorsPer100Words, estimatedErrorFreeSentenceRatio * 100.0,
                spellingVariantProfile));
        sb.append(String.format("- Syntax: simple=%d, compound=%d, complex=%d (%.1f%%), subClauses=%d, relClauses=%d, passives=%d, modals=%d\n",
                simpleSentenceCount, compoundSentenceCount, complexSentenceCount, complexSentenceRatio * 100.0,
                subordinateClauseCount, relativeClauseCount, passiveVoiceCount, modalVerbCount));
        sb.append(String.format("- Lexical: uniqueLemmas=%d, TTR=%.2f, MTLD=%.1f, C1+C2=%.1f%%, AWL=%d (%.1f%%), CEFR=%s, contractions=%d\n",
                uniqueLemmaCount, typeTokenRatio, mtldScore, advancedVocabPct, awlWordCount, awlCoveragePct,
                cefrCounts, informalContractionCount));
        if (overusedContentWords != null && !overusedContentWords.isEmpty()) {
            sb.append("  Overused words: ");
            for (int i = 0; i < Math.min(5, overusedContentWords.size()); i++) {
                WordFrequencyItem item = overusedContentWords.get(i);
                if (i > 0) sb.append(", ");
                sb.append(item.getLemma()).append("x").append(item.getCount());
            }
            sb.append("\n");
        }
        sb.append(String.format("- Cohesion: frontLoadedLinkers=%d/%d (%.1f%%), mechanicalFlag=%s, adjLexOverlap=%.2f, singleSentParas=%d\n",
                frontLoadedLinkerCount, sentenceCount, frontLoadedLinkerRatio * 100.0,
                mechanicalCohesionFlag, adjacentSentenceLexicalOverlap, singleSentenceParagraphCount));
        sb.append(String.format("- Task Signals: overviewSignal=%s, personalOpinionViolation=%s, matchedFigures=%d, unmatchedFigures=%d, greeting=%s, signOff=%s, salutationConsistent=%s, promptKwCoverage=%.1f%%\n",
                hasOverviewSignalPhrase, hasPersonalOpinionViolation,
                matchedDataFigures == null ? 0 : matchedDataFigures.size(),
                unmatchedDataFigures == null ? 0 : unmatchedDataFigures.size(),
                hasGreeting, hasSignOff, salutationSignOffConsistent,
                promptKeywordCoverageRatio * 100.0));
        if (unmatchedDataFigures != null && !unmatchedDataFigures.isEmpty()) {
            sb.append("  Unmatched numeric figures in essay vs chart spec: ").append(String.join(", ", unmatchedDataFigures.subList(0, Math.min(8, unmatchedDataFigures.size())))).append("\n");
        }
        if (registerMismatchSignals != null && !registerMismatchSignals.isEmpty()) {
            sb.append("  Register mismatches: ").append(String.join("; ", registerMismatchSignals)).append("\n");
        }
        if (languageToolIssues != null && !languageToolIssues.isEmpty()) {
            sb.append("- Top LanguageTool Hits:\n");
            int limit = Math.min(10, languageToolIssues.size());
            for (int i = 0; i < limit; i++) {
                NlpRuleIssue issue = languageToolIssues.get(i);
                sb.append("  * [").append(issue.getType()).append("] \"")
                        .append(issue.getOriginal()).append("\" -> ")
                        .append(issue.getSuggestion() != null ? issue.getSuggestion() : "fix")
                        .append(" (").append(issue.getExplanation()).append(")\n");
            }
        }
        return sb.toString();
    }
}
