package com.parrotalk.backend.ielts.nlp;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto.NlpRuleIssue;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto.WordFrequencyItem;
import com.parrotalk.backend.dto.ielts.IeltsVisualDataSpecDto;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.languagetool.AnalyzedSentence;
import org.languagetool.AnalyzedToken;
import org.languagetool.AnalyzedTokenReadings;
import org.languagetool.rules.CategoryId;
import org.languagetool.rules.ITSIssueType;
import org.languagetool.rules.Rule;
import org.languagetool.rules.RuleMatch;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Quantitative NLP pre-analyzer combining embedded LanguageTool (grammar, spelling, POS, lemmatization)
 * with IELTS-specific lexical, syntactic, cohesion, prompt-copying, and task-signal heuristics.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class IeltsNlpPreAnalyzer {

    private static final Pattern WORD_PATTERN = Pattern.compile("[A-Za-z]+(?:['’][A-Za-z]+)?(?:-[A-Za-z]+)*");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("\\b\\d+(?:[.,]\\d+)?%?");
    private static final Pattern BULLET_LINE_PATTERN = Pattern.compile("^\\s*(?:[-*•]|\\d+[.)])\\s+.+");
    private static final Pattern CONTRACTION_PATTERN = Pattern.compile(
            "(?i)\\b(?:i'm|i've|i'll|i'd|you're|you've|you'll|you'd|he's|she's|it's|we're|we've|we'll|they're|they've|they'll|can't|won't|don't|doesn't|didn't|isn't|aren't|wasn't|weren't|haven't|hasn't|hadn't|wouldn't|couldn't|shouldn't|mustn't|there's|that's|what's|let's)\\b");

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "a", "an", "and", "or", "but", "if", "because", "as", "until", "while", "of", "at", "by",
            "for", "with", "about", "against", "between", "into", "through", "during", "before", "after",
            "above", "below", "to", "from", "up", "down", "in", "out", "on", "off", "over", "under", "again",
            "further", "then", "once", "here", "there", "when", "where", "why", "how", "all", "any", "both",
            "each", "few", "more", "most", "other", "some", "such", "no", "nor", "not", "only", "own", "same",
            "so", "than", "too", "very", "can", "will", "just", "should", "now", "be", "am", "is", "are",
            "was", "were", "been", "being", "have", "has", "had", "having", "do", "does", "did", "doing",
            "would", "could", "might", "must", "shall", "may", "this", "that", "these", "those", "i", "you",
            "he", "she", "it", "we", "they", "me", "him", "her", "us", "them", "my", "your", "his", "its",
            "our", "their", "what", "which", "who", "whom", "whose"
    );

    private static final Set<String> SUBORDINATORS = Set.of(
            "although", "though", "even", "whereas", "while", "because", "since", "unless", "until",
            "if", "whether", "after", "before", "whenever", "wherever", "provided", "once", "despite"
    );

    private static final Map<String, List<String>> COHESIVE_DEVICES = buildCohesiveDevices();
    private static final List<String> FRONT_LOADED_LINKERS = List.of(
            "firstly", "first of all", "secondly", "thirdly", "finally", "lastly",
            "moreover", "furthermore", "in addition", "additionally", "besides",
            "however", "nevertheless", "nonetheless", "on the other hand", "in contrast", "conversely",
            "therefore", "consequently", "thus", "hence", "as a result",
            "for example", "for instance", "to illustrate",
            "in conclusion", "to conclude", "to sum up", "all in all", "in summary"
    );

    private static final List<String> OVERVIEW_SIGNALS = List.of(
            "overall", "in general", "generally speaking", "as can be seen",
            "it is clear that", "it is evident that", "it is noticeable that",
            "the most notable", "looking at the", "to summarize", "in summary", "broadly speaking"
    );

    private static final List<String> OPINION_VIOLATIONS = List.of(
            "in my opinion", "i think", "i believe", "personally, i", "i personally",
            "from my perspective", "in my view", "i agree", "i disagree", "to my mind"
    );

    private static final List<String> INFORMAL_SLANG = List.of(
            "gonna", "wanna", "gotta", "kinda", "sorta", "lots of", "a lot of", "kids",
            "stuff", "things", "awesome", "cool", "super", "ok", "okay", "btw", "lol", "omg"
    );

    private final LanguageToolPool languageToolPool;
    private final IeltsLexiconRegistry lexiconRegistry;

    public IeltsNlpDossierDto analyze(IeltsWritingPrompt prompt, String essayText, IeltsVisualDataSpecDto visualSpec) {
        String safeEssay = essayText == null ? "" : essayText.trim();
        if (safeEssay.isEmpty()) {
            return emptyDossier(prompt != null && prompt.getTaskType() == IeltsTaskType.TASK_1 ? 150 : 250);
        }

        List<String> rawTokens = extractWordTokens(safeEssay);
        int rawWordCount = rawTokens.size();

        int copiedWordCount = countPromptCopiedWords(rawTokens, prompt != null ? prompt.getPromptText() : "");
        int netWordCount = Math.max(0, rawWordCount - copiedWordCount);
        double promptCopiedRatio = rawWordCount > 0 ? round3((double) copiedWordCount / rawWordCount) : 0.0;

        ParagraphStats paraStats = computeParagraphStats(safeEssay);
        double bulletLineRatio = computeBulletLineRatio(safeEssay);

        int minWords = prompt != null && prompt.getMinWords() != null
                ? prompt.getMinWords()
                : (prompt != null && prompt.getTaskType() == IeltsTaskType.TASK_1 ? 150 : 250);

        // Execute embedded LanguageTool check + POS/Lemma analysis on bounded worker
        LanguageToolOutput ltOutput = runLanguageToolSafely(safeEssay);
        Set<String> promptVocab = extractPromptVocabulary(prompt, visualSpec);

        List<TokenPair> tokenPairs = new ArrayList<>();
        List<SentenceSyntax> sentenceSyntaxes = new ArrayList<>();
        int sentenceCount;
        double avgSentLen;
        double sentLenStdDev;

        if (ltOutput.available && !ltOutput.analyzedSentences.isEmpty()) {
            sentenceCount = ltOutput.analyzedSentences.size();
            List<Integer> sentLengths = new ArrayList<>(sentenceCount);
            for (AnalyzedSentence s : ltOutput.analyzedSentences) {
                SentenceSyntax syntax = analyzeSentenceSyntax(s, tokenPairs);
                sentenceSyntaxes.add(syntax);
                sentLengths.add(syntax.wordCount);
            }
            avgSentLen = sentLengths.stream().mapToInt(Integer::intValue).average().orElse(0.0);
            sentLenStdDev = computeStdDev(sentLengths, avgSentLen);
        } else {
            List<String> fallbackSentences = splitFallbackSentences(safeEssay);
            sentenceCount = fallbackSentences.size();
            List<Integer> sentLengths = new ArrayList<>(sentenceCount);
            for (String s : fallbackSentences) {
                List<String> tokens = extractWordTokens(s);
                sentLengths.add(tokens.size());
                for (String t : tokens) {
                    String low = t.toLowerCase(Locale.ROOT);
                    tokenPairs.add(new TokenPair(low, low));
                }
                sentenceSyntaxes.add(estimateFallbackSyntax(s, tokens));
            }
            avgSentLen = sentLengths.stream().mapToInt(Integer::intValue).average().orElse(0.0);
            sentLenStdDev = computeStdDev(sentLengths, avgSentLen);
        }

        // Filter LanguageTool matches (suppress US <-> UK spelling differences and prompt/visual proper nouns) and map issues
        List<NlpRuleIssue> issues = new ArrayList<>();
        int grammarCount = 0;
        int spellingCount = 0;
        int punctuationCount = 0;
        int wordChoiceCount = 0;
        int styleCount = 0;
        Set<Integer> errorSentencePositions = new HashSet<>();

        for (RuleMatch match : ltOutput.matches) {
            int from = Math.max(0, Math.min(match.getFromPos(), safeEssay.length()));
            int to = Math.max(from, Math.min(match.getToPos(), safeEssay.length()));
            String original = safeEssay.substring(from, to);
            List<String> suggestions = match.getSuggestedReplacements() != null
                    ? match.getSuggestedReplacements()
                    : List.of();
            Rule rule = match.getRule();
            String ruleId = rule != null ? rule.getId() : "LT_RULE";

            boolean isSpellRule = (rule != null && rule.isDictionaryBasedSpellingRule())
                    || ruleId.contains("MORFOLOGIK")
                    || ruleId.contains("SPELLING");

            String cleanOrigLower = original.trim().toLowerCase(Locale.ROOT);
            if (isSpellRule && (lexiconRegistry.isUsUkEquivalentPair(original, suggestions)
                    || (!cleanOrigLower.isEmpty() && promptVocab.contains(cleanOrigLower)))) {
                continue;
            }

            String issueType = classifyRuleMatch(rule, ruleId, isSpellRule);
            switch (issueType) {
                case "SPELLING" -> spellingCount++;
                case "PUNCTUATION" -> punctuationCount++;
                case "WORD_CHOICE" -> wordChoiceCount++;
                case "STYLE" -> styleCount++;
                default -> grammarCount++;
            }

            if (!"STYLE".equals(issueType)) {
                errorSentencePositions.add(resolveSentenceIndex(safeEssay, from, ltOutput.sentenceOffsets));
            }

            issues.add(NlpRuleIssue.builder()
                    .ruleId(ruleId)
                    .type(issueType)
                    .severity("STYLE".equals(issueType) ? "MINOR" : "MAJOR")
                    .offset(from)
                    .length(Math.max(1, to - from))
                    .original(original)
                    .suggestion(suggestions.isEmpty() ? null : suggestions.get(0))
                    .explanation(cleanLanguageToolMessage(match.getMessage()))
                    .build());
        }

        int totalBlocking = grammarCount + spellingCount + punctuationCount + wordChoiceCount;
        double errorsPer100 = rawWordCount > 0 ? round2((totalBlocking * 100.0) / rawWordCount) : 0.0;
        double spellingPer100 = rawWordCount > 0 ? round2((spellingCount * 100.0) / rawWordCount) : 0.0;
        int sentencesWithErrors = Math.min(sentenceCount, errorSentencePositions.size());
        double estErrorFreeRatio = sentenceCount > 0
                ? round3(Math.max(0.0, (double) (sentenceCount - sentencesWithErrors) / sentenceCount))
                : 0.0;

        String variantProfile = detectSpellingVariantProfile(rawTokens);

        // Syntactic totals
        int simpleCount = 0;
        int compoundCount = 0;
        int complexCount = 0;
        int subClauseTotal = 0;
        int relClauseTotal = 0;
        int passiveTotal = 0;
        int modalTotal = 0;
        for (SentenceSyntax syn : sentenceSyntaxes) {
            switch (syn.sentenceType) {
                case "COMPLEX" -> complexCount++;
                case "COMPOUND" -> compoundCount++;
                default -> simpleCount++;
            }
            subClauseTotal += syn.subordinateClauses;
            relClauseTotal += syn.relativeClauses;
            passiveTotal += syn.passiveVoices;
            modalTotal += syn.modals;
        }
        double complexRatio = sentenceCount > 0 ? round3((double) complexCount / sentenceCount) : 0.0;

        // Lexical stats
        LexicalStats lexicalStats = computeLexicalStats(tokenPairs, rawTokens, safeEssay);

        // Cohesion stats
        CohesionStats cohesionStats = computeCohesionStats(safeEssay, sentenceSyntaxes, sentenceCount, paraStats.singleSentenceParagraphs);

        // Task-specific checks
        TaskSignalStats taskSignals = computeTaskSignals(prompt, safeEssay, visualSpec, paraStats.paragraphCount);

        return IeltsNlpDossierDto.builder()
                .languageToolAvailable(ltOutput.available)
                .rawWordCount(rawWordCount)
                .netWordCount(netWordCount)
                .promptCopiedWords(copiedWordCount)
                .promptCopiedRatio(promptCopiedRatio)
                .paragraphCount(paraStats.paragraphCount)
                .sentenceCount(sentenceCount)
                .wordsPerParagraph(paraStats.wordsPerParagraph)
                .avgSentenceLength(round2(avgSentLen))
                .sentenceLengthStdDev(round2(sentLenStdDev))
                .bulletPointLineRatio(round3(bulletLineRatio))
                .meetsMinWordCount(netWordCount >= minWords)
                .grammarIssueCount(grammarCount)
                .spellingIssueCount(spellingCount)
                .punctuationIssueCount(punctuationCount)
                .wordChoiceIssueCount(wordChoiceCount)
                .styleIssueCount(styleCount)
                .totalBlockingIssues(totalBlocking)
                .errorsPer100Words(errorsPer100)
                .spellingErrorsPer100Words(spellingPer100)
                .sentencesWithErrors(sentencesWithErrors)
                .estimatedErrorFreeSentenceRatio(estErrorFreeRatio)
                .spellingVariantProfile(variantProfile)
                .simpleSentenceCount(simpleCount)
                .compoundSentenceCount(compoundCount)
                .complexSentenceCount(complexCount)
                .complexSentenceRatio(complexRatio)
                .subordinateClauseCount(subClauseTotal)
                .relativeClauseCount(relClauseTotal)
                .passiveVoiceCount(passiveTotal)
                .modalVerbCount(modalTotal)
                .uniqueLemmaCount(lexicalStats.uniqueLemmaCount)
                .typeTokenRatio(lexicalStats.ttr)
                .mtldScore(lexicalStats.mtld)
                .cefrCounts(lexicalStats.cefrCounts)
                .advancedVocabPct(lexicalStats.advancedVocabPct)
                .awlWordCount(lexicalStats.awlWordCount)
                .awlCoveragePct(lexicalStats.awlCoveragePct)
                .awlWordsUsed(lexicalStats.awlWordsUsed)
                .overusedContentWords(lexicalStats.overusedWords)
                .informalContractionCount(lexicalStats.contractionCount)
                .informalSlangHits(lexicalStats.slangHits)
                .cohesiveDeviceCounts(cohesionStats.deviceCounts)
                .frontLoadedLinkerCount(cohesionStats.frontLoadedCount)
                .frontLoadedLinkerRatio(cohesionStats.frontLoadedRatio)
                .mechanicalCohesionFlag(cohesionStats.mechanicalFlag)
                .adjacentSentenceLexicalOverlap(cohesionStats.adjacentOverlap)
                .singleSentenceParagraphCount(paraStats.singleSentenceParagraphs)
                .matchedDataFigures(taskSignals.matchedFigures)
                .unmatchedDataFigures(taskSignals.unmatchedFigures)
                .hasOverviewSignalPhrase(taskSignals.hasOverviewSignal)
                .hasPersonalOpinionViolation(taskSignals.hasOpinionViolation)
                .hasGreeting(taskSignals.hasGreeting)
                .hasSignOff(taskSignals.hasSignOff)
                .salutationSignOffConsistent(taskSignals.salutationSignOffConsistent)
                .registerMismatchSignals(taskSignals.registerMismatchSignals)
                .promptKeywordCoverageRatio(taskSignals.promptKeywordCoverage)
                .hasIntroductionAndConclusion(taskSignals.hasIntroAndConclusion)
                .languageToolIssues(issues)
                .build();
    }

    private LanguageToolOutput runLanguageToolSafely(String essayText) {
        try {
            return languageToolPool.execute(tool -> {
                List<RuleMatch> matches = tool.check(essayText);
                List<AnalyzedSentence> analyzed = tool.analyzeText(essayText);
                List<int[]> offsets = computeSentenceCharOffsets(essayText, analyzed);
                return new LanguageToolOutput(true, matches, analyzed, offsets);
            });
        } catch (Exception e) {
            log.warn("LanguageTool pre-analysis fallback triggered: {}", e.getMessage());
            return new LanguageToolOutput(false, List.of(), List.of(), List.of());
        }
    }

    private List<int[]> computeSentenceCharOffsets(String essayText, List<AnalyzedSentence> sentences) {
        List<int[]> spans = new ArrayList<>(sentences.size());
        int cursor = 0;
        for (AnalyzedSentence s : sentences) {
            String text = s.getText();
            if (text == null || text.isEmpty()) {
                spans.add(new int[]{cursor, cursor});
                continue;
            }
            String trimmed = text.trim();
            int found = !trimmed.isEmpty() ? essayText.indexOf(trimmed, cursor) : -1;
            if (found >= 0) {
                spans.add(new int[]{found, found + trimmed.length()});
                cursor = found + trimmed.length();
            } else {
                int end = Math.min(essayText.length(), cursor + text.length());
                spans.add(new int[]{cursor, end});
                cursor = end;
            }
        }
        return spans;
    }

    private int resolveSentenceIndex(String essayText, int offset, List<int[]> spans) {
        for (int i = 0; i < spans.size(); i++) {
            int[] span = spans.get(i);
            if (offset >= span[0] && offset <= span[1]) {
                return i;
            }
        }
        int approx = 0;
        for (int i = 0; i < Math.min(offset, essayText.length()); i++) {
            char c = essayText.charAt(i);
            if (c == '.' || c == '!' || c == '?') {
                approx++;
            }
        }
        return approx;
    }

    private SentenceSyntax analyzeSentenceSyntax(AnalyzedSentence sentence, List<TokenPair> tokenPairsOut) {
        AnalyzedTokenReadings[] readings = sentence.getTokensWithoutWhitespace();
        int wordCount = 0;
        int finiteVerbs = 0;
        int subClauses = 0;
        int relClauses = 0;
        int passives = 0;
        int modals = 0;
        int coordConjunctions = 0;
        boolean hasSemicolon = false;
        Set<String> contentLemmas = new LinkedHashSet<>();
        List<String> posSequence = new ArrayList<>();
        List<String> lemmaSequence = new ArrayList<>();
        String firstWordLower = "";

        for (AnalyzedTokenReadings atr : readings) {
            String token = atr.getToken();
            if (token == null || token.isBlank()) {
                continue;
            }
            if (";".equals(token)) {
                hasSemicolon = true;
            }
            if (atr.isNonWord()) {
                continue;
            }
            String lowerToken = token.toLowerCase(Locale.ROOT).replace('’', '\'');
            if (!lowerToken.matches(".*[a-zA-Z0-9].*")) {
                continue;
            }
            if (firstWordLower.isEmpty()) {
                firstWordLower = lowerToken;
            }
            wordCount++;

            String chosenPos = null;
            String chosenLemma = lowerToken;
            for (AnalyzedToken reading : atr.getReadings()) {
                String pos = reading.getPOSTag();
                String lemma = reading.getLemma();
                if (pos != null && !pos.isBlank() && chosenPos == null) {
                    chosenPos = pos;
                }
                if (lemma != null && !lemma.isBlank()) {
                    chosenLemma = lemma.toLowerCase(Locale.ROOT);
                    break;
                }
            }
            if (chosenPos == null) {
                chosenPos = "";
            }

            tokenPairsOut.add(new TokenPair(lowerToken, chosenLemma));
            posSequence.add(chosenPos);
            lemmaSequence.add(chosenLemma);

            if (!STOP_WORDS.contains(chosenLemma) && chosenLemma.length() > 2 && chosenLemma.matches("[a-z\\-]+")) {
                contentLemmas.add(chosenLemma);
            }

            if (chosenPos.equals("VB") || chosenPos.equals("VBP") || chosenPos.equals("VBZ") || chosenPos.equals("VBD")) {
                finiteVerbs++;
            }
            if ("MD".equals(chosenPos)) {
                modals++;
                finiteVerbs++;
            }
            if ("CC".equals(chosenPos) && Set.of("and", "but", "or", "so", "yet", "nor").contains(lowerToken)) {
                coordConjunctions++;
            }
            if (Set.of("WDT", "WP", "WP$", "WRB").contains(chosenPos) && !firstWordLower.equals(lowerToken)) {
                relClauses++;
            }
            if ("IN".equals(chosenPos) && SUBORDINATORS.contains(lowerToken)) {
                subClauses++;
            }
        }

        // Detect passive voice: "be" lemma followed within 2 tokens by VBN
        for (int i = 0; i < lemmaSequence.size(); i++) {
            if ("be".equals(lemmaSequence.get(i))) {
                for (int j = i + 1; j <= Math.min(i + 2, posSequence.size() - 1); j++) {
                    if ("VBN".equals(posSequence.get(j))) {
                        passives++;
                        break;
                    }
                }
            }
        }

        String sentType;
        if (subClauses > 0 || relClauses > 0) {
            sentType = "COMPLEX";
        } else if ((coordConjunctions > 0 && finiteVerbs >= 2) || (hasSemicolon && finiteVerbs >= 2)) {
            sentType = "COMPOUND";
        } else {
            sentType = "SIMPLE";
        }

        return new SentenceSyntax(
                sentence.getText() != null ? sentence.getText().trim() : "",
                wordCount,
                sentType,
                subClauses,
                relClauses,
                passives,
                modals,
                contentLemmas
        );
    }

    private SentenceSyntax estimateFallbackSyntax(String sentenceText, List<String> tokens) {
        String lower = sentenceText.toLowerCase(Locale.ROOT);
        int sub = 0;
        int rel = 0;
        int modals = 0;
        Set<String> contentLemmas = new LinkedHashSet<>();
        for (int i = 0; i < tokens.size(); i++) {
            String w = tokens.get(i).toLowerCase(Locale.ROOT);
            if (SUBORDINATORS.contains(w)) sub++;
            if (i > 0 && Set.of("which", "who", "whom", "whose", "where", "whereas").contains(w)) rel++;
            if (Set.of("can", "could", "will", "would", "may", "might", "must", "should").contains(w)) modals++;
            if (!STOP_WORDS.contains(w) && w.length() > 2) contentLemmas.add(w);
        }
        String type = (sub > 0 || rel > 0) ? "COMPLEX"
                : ((lower.contains(" and ") || lower.contains(" but ") || lower.contains(" so ")) && tokens.size() >= 14 ? "COMPOUND" : "SIMPLE");
        return new SentenceSyntax(sentenceText.trim(), tokens.size(), type, sub, rel, 0, modals, contentLemmas);
    }

    private LexicalStats computeLexicalStats(List<TokenPair> tokenPairs, List<String> rawTokens, String essayText) {
        List<TokenPair> cleanPairs = new ArrayList<>();
        for (TokenPair pair : tokenPairs) {
            if (pair.lemma() != null && pair.lemma().matches("[a-z][a-z\\-']*")) {
                cleanPairs.add(pair);
            }
        }
        if (cleanPairs.isEmpty()) {
            for (String t : rawTokens) {
                String low = t.toLowerCase(Locale.ROOT).replace('’', '\'');
                cleanPairs.add(new TokenPair(low, low));
            }
        }
        List<String> cleanLemmas = cleanPairs.stream().map(TokenPair::lemma).toList();

        Set<String> uniqueLemmas = new HashSet<>(cleanLemmas);
        double ttr = cleanLemmas.isEmpty() ? 0.0 : round3((double) uniqueLemmas.size() / cleanLemmas.size());
        double mtld = round2(computeBidirectionalMtld(cleanLemmas));

        Map<String, Integer> cefrCounts = new LinkedHashMap<>();
        for (String lvl : List.of("A1", "A2", "B1", "B2", "C1", "C2")) {
            cefrCounts.put(lvl, 0);
        }
        int totalCefrMatched = 0;
        int advancedCount = 0;
        Set<String> awlUsed = new LinkedHashSet<>();
        Map<String, Integer> contentFreq = new HashMap<>();

        for (TokenPair pair : cleanPairs) {
            String lemma = pair.lemma();
            String surface = pair.surface();

            String level = lexiconRegistry.getCefrLevel(lemma);
            if (level == null && !surface.equals(lemma)) {
                level = lexiconRegistry.getCefrLevel(surface);
            }
            if (level != null && cefrCounts.containsKey(level)) {
                cefrCounts.merge(level, 1, Integer::sum);
                totalCefrMatched++;
                if ("C1".equals(level) || "C2".equals(level)) {
                    advancedCount++;
                }
            }
            if (lexiconRegistry.isAwlWord(lemma) || lexiconRegistry.isAwlWord(surface)) {
                awlUsed.add(lemma);
            }
            if (!STOP_WORDS.contains(lemma) && lemma.length() >= 4 && lemma.matches("[a-z\\-]+")) {
                contentFreq.merge(lemma, 1, Integer::sum);
            }
        }

        double advancedVocabPct = totalCefrMatched > 0 ? round2((advancedCount * 100.0) / totalCefrMatched) : 0.0;
        double awlCoveragePct = !cleanLemmas.isEmpty() ? round2((awlUsed.size() * 100.0) / Math.max(1, uniqueLemmas.size())) : 0.0;

        List<WordFrequencyItem> overused = contentFreq.entrySet().stream()
                .filter(e -> e.getValue() >= 4)
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(8)
                .map(e -> new WordFrequencyItem(e.getKey(), e.getValue()))
                .toList();

        int contractions = 0;
        Matcher cMatcher = CONTRACTION_PATTERN.matcher(essayText);
        while (cMatcher.find()) {
            contractions++;
        }

        String lowerEssay = " " + essayText.toLowerCase(Locale.ROOT) + " ";
        List<String> slangHits = new ArrayList<>();
        for (String slang : INFORMAL_SLANG) {
            if (Pattern.compile("\\b" + Pattern.quote(slang) + "\\b").matcher(lowerEssay).find()) {
                slangHits.add(slang);
            }
        }

        List<String> awlList = new ArrayList<>(awlUsed);
        if (awlList.size() > 15) {
            awlList = awlList.subList(0, 15);
        }

        return new LexicalStats(
                uniqueLemmas.size(),
                ttr,
                mtld,
                cefrCounts,
                advancedVocabPct,
                awlUsed.size(),
                awlCoveragePct,
                awlList,
                overused,
                contractions,
                slangHits
        );
    }

    private double computeBidirectionalMtld(List<String> tokens) {
        if (tokens.size() < 10) {
            return tokens.isEmpty() ? 0.0 : tokens.size();
        }
        double forward = computeMtldPass(tokens);
        List<String> reversed = new ArrayList<>(tokens);
        Collections.reverse(reversed);
        double backward = computeMtldPass(reversed);
        return (forward + backward) / 2.0;
    }

    private double computeMtldPass(List<String> tokens) {
        final double threshold = 0.72;
        double factorCount = 0.0;
        Set<String> types = new HashSet<>();
        int tokenCount = 0;

        for (String token : tokens) {
            types.add(token);
            tokenCount++;
            double ttr = (double) types.size() / tokenCount;
            if (ttr <= threshold) {
                factorCount += 1.0;
                types.clear();
                tokenCount = 0;
            }
        }
        if (tokenCount > 0) {
            double partialTtr = (double) types.size() / tokenCount;
            factorCount += Math.min(1.0, (1.0 - partialTtr) / (1.0 - threshold));
        }
        return factorCount == 0.0 ? tokens.size() : tokens.size() / factorCount;
    }

    private CohesionStats computeCohesionStats(
            String essayText,
            List<SentenceSyntax> sentences,
            int sentenceCount,
            int singleSentenceParas) {
        String lower = essayText.toLowerCase(Locale.ROOT);
        Map<String, Integer> deviceCounts = new LinkedHashMap<>();
        COHESIVE_DEVICES.forEach((category, phrases) -> {
            int count = 0;
            for (String phrase : phrases) {
                Matcher m = Pattern.compile("\\b" + Pattern.quote(phrase) + "\\b").matcher(lower);
                while (m.find()) {
                    count++;
                }
            }
            deviceCounts.put(category, count);
        });

        int frontLoaded = 0;
        for (SentenceSyntax syn : sentences) {
            String sLower = syn.rawText.toLowerCase(Locale.ROOT).trim();
            for (String linker : FRONT_LOADED_LINKERS) {
                if (sLower.startsWith(linker + ",") || sLower.startsWith(linker + " ")) {
                    frontLoaded++;
                    break;
                }
            }
        }
        double frontRatio = sentenceCount > 0 ? round3((double) frontLoaded / sentenceCount) : 0.0;
        boolean mechanicalFlag = frontRatio >= 0.50 && frontLoaded >= 5 && sentenceCount >= 8;

        double overlapSum = 0.0;
        int pairs = 0;
        for (int i = 1; i < sentences.size(); i++) {
            Set<String> prev = sentences.get(i - 1).contentLemmas;
            Set<String> curr = sentences.get(i).contentLemmas;
            if (!prev.isEmpty() && !curr.isEmpty()) {
                int shared = 0;
                for (String w : curr) {
                    if (prev.contains(w)) shared++;
                }
                int union = prev.size() + curr.size() - shared;
                if (union > 0) {
                    overlapSum += (double) shared / union;
                    pairs++;
                }
            }
        }
        double avgOverlap = pairs > 0 ? round3(overlapSum / pairs) : 0.0;

        return new CohesionStats(deviceCounts, frontLoaded, frontRatio, mechanicalFlag, avgOverlap);
    }

    private TaskSignalStats computeTaskSignals(
            IeltsWritingPrompt prompt,
            String essayText,
            IeltsVisualDataSpecDto visualSpec,
            int paragraphCount) {
        String lowerEssay = essayText.toLowerCase(Locale.ROOT);
        boolean hasOverview = false;
        for (String sig : OVERVIEW_SIGNALS) {
            if (lowerEssay.contains(sig)) {
                hasOverview = true;
                break;
            }
        }

        boolean opinionViolation = false;
        if (prompt != null && prompt.getModule() == IeltsModule.ACADEMIC && prompt.getTaskType() == IeltsTaskType.TASK_1) {
            for (String op : OPINION_VIOLATIONS) {
                if (Pattern.compile("\\b" + Pattern.quote(op) + "\\b").matcher(lowerEssay).find()) {
                    opinionViolation = true;
                    break;
                }
            }
        }

        List<String> matchedFigures = new ArrayList<>();
        List<String> unmatchedFigures = new ArrayList<>();
        if (prompt != null && prompt.getTaskType() == IeltsTaskType.TASK_1 && prompt.getModule() == IeltsModule.ACADEMIC) {
            Set<String> refNumbers = extractReferenceNumbers(prompt.getPromptText(), visualSpec);
            Set<String> essayNumbers = extractNumericTokens(essayText);
            for (String num : essayNumbers) {
                String canonical = num.replace(",", "").replace("%", "");
                if (refNumbers.contains(num) || refNumbers.contains(canonical)) {
                    matchedFigures.add(num);
                } else if (!refNumbers.isEmpty()) {
                    unmatchedFigures.add(num);
                }
            }
        }

        boolean hasGreeting = false;
        boolean hasSignOff = false;
        Boolean salutationConsistent = null;
        List<String> registerMismatches = new ArrayList<>();

        if (prompt != null && prompt.getTaskType() == IeltsTaskType.TASK_1 && prompt.getModule() == IeltsModule.GENERAL_TRAINING) {
            String trimmedStart = lowerEssay.stripLeading();
            hasGreeting = trimmedStart.startsWith("dear ") || trimmedStart.startsWith("hi ") || trimmedStart.startsWith("hello ");
            hasSignOff = Pattern.compile("(?m)(yours faithfully|yours sincerely|kind regards|best regards|warm regards|best wishes|sincerely|cheers|love,|take care|see you soon)")
                    .matcher(lowerEssay).find();

            boolean formalGreeting = trimmedStart.startsWith("dear sir") || trimmedStart.startsWith("dear madam")
                    || trimmedStart.startsWith("to whom it may concern");
            boolean namedFormalGreeting = Pattern.compile("^dear\\s+(?:mr|mrs|ms|miss|dr|professor)\\.?\\s+[a-z]+").matcher(trimmedStart).find();
            boolean faithfullySignOff = lowerEssay.contains("yours faithfully");
            boolean sincerelySignOff = lowerEssay.contains("yours sincerely");
            boolean casualSignOff = lowerEssay.contains("cheers") || lowerEssay.contains("see you soon") || lowerEssay.contains("love,");

            if (formalGreeting && (sincerelySignOff || casualSignOff)) {
                salutationConsistent = false;
                registerMismatches.add("Used 'Dear Sir/Madam' with 'Yours sincerely' or casual sign-off instead of 'Yours faithfully'.");
            } else if (namedFormalGreeting && (faithfullySignOff || casualSignOff)) {
                salutationConsistent = false;
                registerMismatches.add("Used named formal greeting ('Dear Mr./Ms. ...') with 'Yours faithfully' or casual sign-off instead of 'Yours sincerely'.");
            } else if (hasGreeting && hasSignOff) {
                salutationConsistent = true;
            }

            if (prompt.getQuestionType() == IeltsQuestionType.FORMAL_LETTER && CONTRACTION_PATTERN.matcher(essayText).find()) {
                registerMismatches.add("Contains informal contractions in a Formal Letter.");
            }
            if (prompt.getQuestionType() == IeltsQuestionType.INFORMAL_LETTER && (faithfullySignOff || sincerelySignOff)) {
                registerMismatches.add("Uses overly formal sign-off ('Yours faithfully/sincerely') in an Informal Letter.");
            }
        } else if (prompt != null && prompt.getModule() == IeltsModule.ACADEMIC) {
            if (CONTRACTION_PATTERN.matcher(essayText).find()) {
                registerMismatches.add("Contains informal contractions in Academic Writing.");
            }
        }

        double promptKwCoverage = computePromptKeywordCoverage(prompt != null ? prompt.getPromptText() : "", essayText);
        boolean hasIntroConclusion = paragraphCount >= 3;

        return new TaskSignalStats(
                matchedFigures,
                unmatchedFigures,
                hasOverview,
                opinionViolation,
                hasGreeting,
                hasSignOff,
                salutationConsistent,
                registerMismatches,
                promptKwCoverage,
                hasIntroConclusion
        );
    }

    private Set<String> extractReferenceNumbers(String promptText, IeltsVisualDataSpecDto visualSpec) {
        Set<String> refs = new LinkedHashSet<>();
        if (StringUtils.isNotBlank(promptText)) {
            for (String n : extractNumericTokens(promptText)) {
                refs.add(n);
                refs.add(n.replace(",", "").replace("%", ""));
            }
        }
        if (visualSpec != null) {
            if (visualSpec.getKeyNumbers() != null) {
                for (IeltsVisualDataSpecDto.KeyNumberItem item : visualSpec.getKeyNumbers()) {
                    if (item != null && StringUtils.isNotBlank(item.getValue())) {
                        for (String n : extractNumericTokens(item.getValue())) {
                            refs.add(n);
                            refs.add(n.replace(",", "").replace("%", ""));
                        }
                    }
                    if (item != null && StringUtils.isNotBlank(item.getPeriod())) {
                        refs.addAll(extractNumericTokens(item.getPeriod()));
                    }
                }
            }
            if (StringUtils.isNotBlank(visualSpec.getTimePeriod())) {
                refs.addAll(extractNumericTokens(visualSpec.getTimePeriod()));
            }
            if (visualSpec.getCategories() != null) {
                for (String c : visualSpec.getCategories()) {
                    refs.addAll(extractNumericTokens(c));
                }
            }
        }
        return refs;
    }

    private Set<String> extractNumericTokens(String text) {
        Set<String> nums = new LinkedHashSet<>();
        if (StringUtils.isBlank(text)) {
            return nums;
        }
        Matcher m = NUMBER_PATTERN.matcher(text);
        while (m.find()) {
            nums.add(m.group());
        }
        return nums;
    }

    private double computePromptKeywordCoverage(String promptText, String essayText) {
        if (StringUtils.isBlank(promptText)) {
            return 0.0;
        }
        Set<String> promptKeywords = new LinkedHashSet<>();
        for (String tok : extractWordTokens(promptText)) {
            String low = tok.toLowerCase(Locale.ROOT);
            if (!STOP_WORDS.contains(low) && low.length() >= 4) {
                promptKeywords.add(low);
            }
        }
        if (promptKeywords.isEmpty()) {
            return 1.0;
        }
        String lowerEssay = essayText.toLowerCase(Locale.ROOT);
        int hit = 0;
        for (String kw : promptKeywords) {
            String prefix = kw.length() > 5 ? kw.substring(0, kw.length() - 2) : kw;
            if (lowerEssay.contains(prefix)) {
                hit++;
            }
        }
        return round3((double) hit / promptKeywords.size());
    }

    private int countPromptCopiedWords(List<String> essayTokens, String promptText) {
        if (essayTokens.size() < 5 || StringUtils.isBlank(promptText)) {
            return 0;
        }
        List<String> promptTokens = extractWordTokens(promptText).stream()
                .map(s -> s.toLowerCase(Locale.ROOT))
                .toList();
        if (promptTokens.size() < 5) {
            return 0;
        }
        Set<String> prompt5Grams = new HashSet<>();
        for (int i = 0; i <= promptTokens.size() - 5; i++) {
            prompt5Grams.add(String.join(" ", promptTokens.subList(i, i + 5)));
        }
        List<String> essayLower = essayTokens.stream()
                .map(s -> s.toLowerCase(Locale.ROOT))
                .toList();
        boolean[] copiedFlags = new boolean[essayLower.size()];
        for (int i = 0; i <= essayLower.size() - 5; i++) {
            String gram = String.join(" ", essayLower.subList(i, i + 5));
            if (prompt5Grams.contains(gram)) {
                for (int k = i; k < i + 5; k++) {
                    copiedFlags[k] = true;
                }
            }
        }
        int count = 0;
        for (boolean f : copiedFlags) {
            if (f) count++;
        }
        return count;
    }

    private ParagraphStats computeParagraphStats(String essay) {
        String[] rawParas = essay.split("\\r?\\n\\s*\\r?\\n|\\r?\\n");
        List<Integer> counts = new ArrayList<>();
        int singleSentParas = 0;
        for (String p : rawParas) {
            String trimmed = p.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int wc = extractWordTokens(trimmed).size();
            counts.add(wc);
            if (splitFallbackSentences(trimmed).size() == 1 && wc >= 8) {
                singleSentParas++;
            }
        }
        if (counts.isEmpty()) {
            counts.add(extractWordTokens(essay).size());
        }
        return new ParagraphStats(counts.size(), counts, singleSentParas);
    }

    private double computeBulletLineRatio(String essay) {
        String[] lines = essay.split("\\r?\\n");
        int nonEmpty = 0;
        int bullets = 0;
        for (String line : lines) {
            if (line.isBlank()) continue;
            nonEmpty++;
            if (BULLET_LINE_PATTERN.matcher(line).matches()) {
                bullets++;
            }
        }
        return nonEmpty > 0 ? (double) bullets / nonEmpty : 0.0;
    }

    private String detectSpellingVariantProfile(List<String> tokens) {
        int us = 0;
        int uk = 0;
        for (String t : tokens) {
            String v = lexiconRegistry.classifySpellingVariant(t);
            if ("US".equals(v)) us++;
            else if ("UK".equals(v)) uk++;
        }
        if (us == 0 && uk == 0) return "NEUTRAL";
        if (us > 0 && uk == 0) return "US";
        if (uk > 0 && us == 0) return "UK";
        return (us >= 2 && uk >= 2) ? "MIXED_HEAVY" : "MIXED_MINOR";
    }

    private String classifyRuleMatch(Rule rule, String ruleId, boolean isSpellRule) {
        if (isSpellRule) {
            return "SPELLING";
        }
        if (rule != null) {
            ITSIssueType its = rule.getLocQualityIssueType();
            if (its == ITSIssueType.Misspelling) return "SPELLING";
            if (its == ITSIssueType.Style) return "STYLE";
            if (its == ITSIssueType.Typographical) return "PUNCTUATION";
            if (rule.getCategory() != null) {
                CategoryId catId = rule.getCategory().getId();
                String catStr = catId != null ? catId.toString().toUpperCase(Locale.ROOT) : "";
                if (catStr.contains("PUNCTUATION") || catStr.contains("CASING")) return "PUNCTUATION";
                if (catStr.contains("STYLE") || catStr.contains("REDUNDANCY")) return "STYLE";
                if (catStr.contains("CONFUSED") || catStr.contains("COLLOCATION")) return "WORD_CHOICE";
            }
        }
        if (ruleId.contains("PUNCT") || ruleId.contains("COMMA") || ruleId.contains("UPPERCASE")) {
            return "PUNCTUATION";
        }
        if (ruleId.contains("CONFUSION") || ruleId.contains("WORD_REPEAT")) {
            return "WORD_CHOICE";
        }
        return "GRAMMAR";
    }

    private String cleanLanguageToolMessage(String msg) {
        if (msg == null) return "";
        return msg.replace("<suggestion>", "'").replace("</suggestion>", "'").trim();
    }

    private List<String> extractWordTokens(String text) {
        List<String> tokens = new ArrayList<>();
        if (StringUtils.isBlank(text)) {
            return tokens;
        }
        Matcher m = WORD_PATTERN.matcher(text);
        while (m.find()) {
            tokens.add(m.group());
        }
        return tokens;
    }

    private List<String> splitFallbackSentences(String text) {
        if (StringUtils.isBlank(text)) {
            return List.of();
        }
        String[] parts = text.split("(?<=[.!?])\\s+");
        List<String> result = new ArrayList<>();
        for (String p : parts) {
            if (!p.isBlank()) result.add(p.trim());
        }
        return result.isEmpty() ? List.of(text.trim()) : result;
    }

    private double computeStdDev(List<Integer> values, double mean) {
        if (values.size() <= 1) return 0.0;
        double sumSq = 0.0;
        for (int v : values) {
            double diff = v - mean;
            sumSq += diff * diff;
        }
        return Math.sqrt(sumSq / values.size());
    }

    private IeltsNlpDossierDto emptyDossier(int minWords) {
        return IeltsNlpDossierDto.builder()
                .languageToolAvailable(true)
                .rawWordCount(0)
                .netWordCount(0)
                .meetsMinWordCount(minWords <= 0)
                .spellingVariantProfile("NEUTRAL")
                .wordsPerParagraph(List.of())
                .build();
    }

    private static double round2(double val) {
        return Math.round(val * 100.0) / 100.0;
    }

    private static double round3(double val) {
        return Math.round(val * 1000.0) / 1000.0;
    }

    private static Map<String, List<String>> buildCohesiveDevices() {
        Map<String, List<String>> m = new LinkedHashMap<>();
        m.put("ADDITIVE", List.of("moreover", "furthermore", "in addition", "additionally", "besides", "as well as", "similarly"));
        m.put("ADVERSATIVE", List.of("however", "nevertheless", "nonetheless", "on the other hand", "whereas", "although", "even though", "despite", "in contrast", "conversely"));
        m.put("CAUSAL", List.of("therefore", "consequently", "thus", "hence", "as a result", "because", "due to", "owing to", "since"));
        m.put("SEQUENTIAL", List.of("firstly", "secondly", "thirdly", "finally", "subsequently", "meanwhile", "next", "initially"));
        m.put("EXEMPLIFICATION", List.of("for example", "for instance", "such as", "to illustrate", "namely"));
        m.put("CONCLUDING", List.of("in conclusion", "to conclude", "to sum up", "overall", "in summary", "all in all"));
        return Collections.unmodifiableMap(m);
    }

    private record LanguageToolOutput(
            boolean available,
            List<RuleMatch> matches,
            List<AnalyzedSentence> analyzedSentences,
            List<int[]> sentenceOffsets) {}

    private record ParagraphStats(int paragraphCount, List<Integer> wordsPerParagraph, int singleSentenceParagraphs) {}

    private record SentenceSyntax(
            String rawText,
            int wordCount,
            String sentenceType,
            int subordinateClauses,
            int relativeClauses,
            int passiveVoices,
            int modals,
            Set<String> contentLemmas) {}

    private record LexicalStats(
            int uniqueLemmaCount,
            double ttr,
            double mtld,
            Map<String, Integer> cefrCounts,
            double advancedVocabPct,
            int awlWordCount,
            double awlCoveragePct,
            List<String> awlWordsUsed,
            List<WordFrequencyItem> overusedWords,
            int contractionCount,
            List<String> slangHits) {}

    private record CohesionStats(
            Map<String, Integer> deviceCounts,
            int frontLoadedCount,
            double frontLoadedRatio,
            boolean mechanicalFlag,
            double adjacentOverlap) {}

    private record TaskSignalStats(
            List<String> matchedFigures,
            List<String> unmatchedFigures,
            boolean hasOverviewSignal,
            boolean hasOpinionViolation,
            boolean hasGreeting,
            boolean hasSignOff,
            Boolean salutationSignOffConsistent,
            List<String> registerMismatchSignals,
            double promptKeywordCoverage,
            boolean hasIntroAndConclusion) {}

    private Set<String> extractPromptVocabulary(
            IeltsWritingPrompt prompt,
            IeltsVisualDataSpecDto visualSpec) {
        Set<String> vocab = new HashSet<>();
        if (prompt != null) {
            for (String w : extractWordTokens(prompt.getTitle())) {
                if (w.length() >= 2) vocab.add(w.toLowerCase(Locale.ROOT));
            }
            for (String w : extractWordTokens(prompt.getPromptText())) {
                if (w.length() >= 2) vocab.add(w.toLowerCase(Locale.ROOT));
            }
            for (String w : extractWordTokens(prompt.getBulletPointsJson())) {
                if (w.length() >= 2) vocab.add(w.toLowerCase(Locale.ROOT));
            }
        }
        if (visualSpec != null) {
            for (String w : extractWordTokens(visualSpec.getTitle())) {
                if (w.length() >= 2) vocab.add(w.toLowerCase(Locale.ROOT));
            }
            if (visualSpec.getCategories() != null) {
                for (String cat : visualSpec.getCategories()) {
                    for (String w : extractWordTokens(cat)) {
                        if (w.length() >= 2) vocab.add(w.toLowerCase(Locale.ROOT));
                    }
                }
            }
            if (visualSpec.getKeyNumbers() != null) {
                for (IeltsVisualDataSpecDto.KeyNumberItem item : visualSpec.getKeyNumbers()) {
                    if (item != null && StringUtils.isNotBlank(item.getLabel())) {
                        for (String w : extractWordTokens(item.getLabel())) {
                            if (w.length() >= 2) vocab.add(w.toLowerCase(Locale.ROOT));
                        }
                    }
                }
            }
        }
        return vocab;
    }

    private record TokenPair(String surface, String lemma) {}
}
