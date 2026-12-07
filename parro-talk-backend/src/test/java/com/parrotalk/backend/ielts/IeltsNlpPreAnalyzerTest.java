package com.parrotalk.backend.ielts;

import com.parrotalk.backend.config.IeltsWritingProperties;
import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto;
import com.parrotalk.backend.dto.ielts.IeltsVisualDataSpecDto;
import com.parrotalk.backend.dto.ielts.IeltsVisualDataSpecDto.KeyNumberItem;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import com.parrotalk.backend.ielts.nlp.IeltsLexiconRegistry;
import com.parrotalk.backend.ielts.nlp.IeltsNlpPreAnalyzer;
import com.parrotalk.backend.ielts.nlp.LanguageToolPool;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IeltsNlpPreAnalyzerTest {

    private static LanguageToolPool languageToolPool;
    private static IeltsLexiconRegistry lexiconRegistry;
    private static IeltsNlpPreAnalyzer analyzer;

    @BeforeAll
    static void init() {
        IeltsWritingProperties props = new IeltsWritingProperties();
        props.getNlp().setPoolSize(1);
        props.getNlp().setExecutorThreads(1);
        props.getNlp().setTimeoutSeconds(20);
        languageToolPool = new LanguageToolPool(props);
        lexiconRegistry = new IeltsLexiconRegistry();
        analyzer = new IeltsNlpPreAnalyzer(languageToolPool, lexiconRegistry);
    }

    @Test
    void differentiatesCleanBand8ScriptFromErrorHeavyMechanicalCopiedBand5Script() {
        IeltsWritingPrompt prompt = IeltsWritingPrompt.builder()
                .module(IeltsModule.ACADEMIC)
                .taskType(IeltsTaskType.TASK_2)
                .questionType(IeltsQuestionType.OPINION)
                .title("Remote Work Productivity")
                .topic("Work")
                .promptText("Some people argue that working remotely significantly boosts employee productivity while reducing operational expenses for corporations.")
                .minWords(250)
                .recommendedMinutes(40)
                .build();

        String cleanEssay = """
                Advancements in digital infrastructure have enabled many organisations to embrace flexible telecommuting arrangements. Although remote collaboration presents occasional communication hurdles, I firmly believe that distributed work enhances overall productivity while lowering overhead expenditure.

                To begin with, employees who work from home save substantial commuting time, which can subsequently be reinvested into focused tasks. Moreover, because modern cloud platforms streamline asynchronous documentation, teams frequently achieve higher output without constant supervision. Research conducted across multinational technology firms indicates that autonomous schedules foster deeper concentration and strengthen workplace morale.

                Furthermore, reducing physical office footprints allows enterprises to reallocate capital towards innovation and staff development. While critics contend that spontaneous mentorship diminishes outside traditional offices, structured weekly workshops can bridge interpersonal gaps effectively. Consequently, hybrid frameworks combine efficiency with meaningful professional engagement.

                In conclusion, when supported by transparent accountability standards, remote employment delivers measurable economic and performance advantages for both staff and employers.
                """;

        String noisyBand5Essay = """
                Some people argue that working remotely significantly boosts employee productivity while reducing operational expenses for corporations. Firstly, many employee goes to office every day and they feels very tired. Secondly, peoples thinks home is good for work because internet are fast. Moreover, companies saves lots of money when staffs stays at home.

                Furthermore, workers does not needs to drive car. However, communication are sometimes hard. Therefore, managers gets worried about task. In addition, technology is important for every peoples in the world. Additionally, kids and noise makes home difficult sometimes.

                Consequently, I thinks remote work are good, though there is some problems that needs careful solution by manager. Lastly, every company have different rule.
                """;

        IeltsNlpDossierDto cleanDossier = analyzer.analyze(prompt, cleanEssay, null);
        IeltsNlpDossierDto noisyDossier = analyzer.analyze(prompt, noisyBand5Essay, null);

        assertTrue(cleanDossier.isLanguageToolAvailable());
        assertTrue(noisyDossier.isLanguageToolAvailable());

        assertTrue(noisyDossier.getPromptCopiedWords() >= 15, "Should detect verbatim copied sentence from prompt");
        assertTrue(noisyDossier.getErrorsPer100Words() > cleanDossier.getErrorsPer100Words(),
                "Noisy essay should have higher error density than clean Band 8 essay");
        assertTrue(noisyDossier.getEstimatedErrorFreeSentenceRatio() < cleanDossier.getEstimatedErrorFreeSentenceRatio());
        assertTrue(noisyDossier.isMechanicalCohesionFlag(), "Should flag front-loaded linkers across >= 8 sentences");
        assertFalse(cleanDossier.isMechanicalCohesionFlag());
        assertTrue(cleanDossier.getAwlWordCount() > 0, "Should recognise Coxhead AWL academic words");
    }

    @Test
    void toleratesUsAndUkSpellingVariantsWithoutFalseSpellingErrors() {
        IeltsWritingPrompt prompt = IeltsWritingPrompt.builder()
                .module(IeltsModule.ACADEMIC)
                .taskType(IeltsTaskType.TASK_2)
                .questionType(IeltsQuestionType.OPINION)
                .title("Urban Policy")
                .topic("Society")
                .promptText("Cities should prioritize public transportation.")
                .minWords(250)
                .build();

        String usEssay = """
                Municipal governments must prioritize sustainable transit across every metropolitan center. Modern citizens appreciate colorful public spaces and recognize that organized planning protects community behavior over time.
                """;

        IeltsNlpDossierDto dossier = analyzer.analyze(prompt, usEssay, null);
        assertEquals(0, dossier.getSpellingIssueCount(),
                "US spelling ('prioritize', 'center', 'colorful', 'recognize', 'organized', 'behavior') should be tolerated cleanly");
        assertEquals("US", dossier.getSpellingVariantProfile());
    }

    @Test
    void matchesTask1VisualFiguresAndDetectsGtSalutationMismatch() {
        IeltsWritingPrompt task1Prompt = IeltsWritingPrompt.builder()
                .module(IeltsModule.ACADEMIC)
                .taskType(IeltsTaskType.TASK_1)
                .questionType(IeltsQuestionType.LINE_GRAPH)
                .title("Energy Output")
                .topic("Energy")
                .promptText("The line graph compares solar and wind generation between 2010 and 2020.")
                .minWords(150)
                .build();

        IeltsVisualDataSpecDto visualSpec = IeltsVisualDataSpecDto.builder()
                .timePeriod("2010 to 2020")
                .keyNumbers(List.of(
                        KeyNumberItem.builder().label("Solar").value("42%").period("2020").build(),
                        KeyNumberItem.builder().label("Wind").value("35%").period("2020").build()
                ))
                .build();

        String task1Essay = """
                The graph illustrates renewable electricity shares from 2010 to 2020. Overall, both sources expanded steadily over the decade.

                Specifically, solar power climbed to 42% by 2020, whereas wind output stood at 35%. However, an outlier figure of 88% does not appear in the data. In my opinion, governments spent wisely.
                """;

        IeltsNlpDossierDto t1Dossier = analyzer.analyze(task1Prompt, task1Essay, visualSpec);
        assertTrue(t1Dossier.isHasOverviewSignalPhrase());
        assertTrue(t1Dossier.isHasPersonalOpinionViolation());
        assertTrue(t1Dossier.getMatchedDataFigures().contains("42%"));
        assertTrue(t1Dossier.getMatchedDataFigures().contains("35%"));
        assertTrue(t1Dossier.getUnmatchedDataFigures().contains("88%"));

        IeltsWritingPrompt gtPrompt = IeltsWritingPrompt.builder()
                .module(IeltsModule.GENERAL_TRAINING)
                .taskType(IeltsTaskType.TASK_1)
                .questionType(IeltsQuestionType.FORMAL_LETTER)
                .title("Service Complaint")
                .topic("Consumer")
                .promptText("Write a letter of complaint to a hotel manager.")
                .expectedTone("FORMAL")
                .minWords(150)
                .build();

        String mismatchLetter = """
                Dear Sir or Madam,

                I am writing to complain because the heating didn't work during my stay.

                Yours sincerely,
                Alex Nguyen
                """;

        IeltsNlpDossierDto gtDossier = analyzer.analyze(gtPrompt, mismatchLetter, null);
        assertTrue(gtDossier.isHasGreeting());
        assertTrue(gtDossier.isHasSignOff());
        assertEquals(Boolean.FALSE, gtDossier.getSalutationSignOffConsistent());
        assertFalse(gtDossier.getRegisterMismatchSignals().isEmpty());
    }

    @Test
    void executesThreadSafelyAcrossConcurrentRequestsOnSingleInstancePool() {
        IeltsWritingPrompt prompt = IeltsWritingPrompt.builder()
                .module(IeltsModule.ACADEMIC)
                .taskType(IeltsTaskType.TASK_2)
                .questionType(IeltsQuestionType.DISCUSSION)
                .title("Concurrency Check")
                .topic("Technology")
                .promptText("Discuss both views on artificial intelligence in healthcare.")
                .minWords(250)
                .build();

        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<CompletableFuture<IeltsNlpDossierDto>> futures = IntStream.range(0, 4)
                    .mapToObj(i -> CompletableFuture.supplyAsync(
                            () -> analyzer.analyze(
                                    prompt,
                                    "Artificial intelligence helps clinicians analyse medical scans faster in hospital " + i
                                            + ". Nevertheless, human empathy remains irreplaceable during sensitive consultations.",
                                    null),
                            pool))
                    .toList();

            List<IeltsNlpDossierDto> results = futures.stream()
                    .map(CompletableFuture::join)
                    .toList();

            assertEquals(4, results.size());
            for (IeltsNlpDossierDto res : results) {
                assertTrue(res.isLanguageToolAvailable());
                assertTrue(res.getRawWordCount() >= 15);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void protectsPromptProperNounsAvoidsFalseOpinionFlagsAndAlignsSurfaceLemmas() {
        IeltsWritingPrompt mapPrompt = IeltsWritingPrompt.builder()
                .module(IeltsModule.ACADEMIC)
                .taskType(IeltsTaskType.TASK_1)
                .questionType(IeltsQuestionType.MAP)
                .title("Village of Stokeford")
                .topic("Town Planning")
                .promptText("The maps show changes in the village of Stokeford between 1930 and 2010.")
                .minWords(150)
                .build();

        IeltsVisualDataSpecDto spec = IeltsVisualDataSpecDto.builder()
                .title("Stokeford Redevelopment")
                .categories(List.of("Stokeford", "River Stoke"))
                .keyNumbers(List.of(KeyNumberItem.builder().label("Farmland").value("1930").build()))
                .build();

        // "purchased items personally" must NOT trigger personal-opinion violation;
        // "Stokeford" from prompt/visual must NOT trigger a spelling error;
        // digits/contractions ("1930", "didn't") must NOT shift lexical token alignment before AWL words ("significant").
        String task1SafeText = """
                The maps illustrate the redevelopment of Stokeford from 1930 to 2010. Overall, agricultural land gave way to residential housing.

                In 1930, villagers didn't drive cars frequently and purchased items personally from small shops near River Stoke. By 2010, significant urban expansion had transformed farmland into larger residences.
                """;

        IeltsNlpDossierDto safeDossier = analyzer.analyze(mapPrompt, task1SafeText, spec);
        assertTrue(safeDossier.isLanguageToolAvailable());
        assertFalse(safeDossier.isHasPersonalOpinionViolation(),
                "Adverbial 'purchased items personally' must not trigger personal opinion violation");
        assertTrue(safeDossier.getLanguageToolIssues().stream()
                .noneMatch(i -> "SPELLING".equalsIgnoreCase(i.getType())
                        && "Stokeford".equalsIgnoreCase(i.getOriginal())),
                "Proper noun from prompt/visual spec should be exempt from spelling penalty");
        assertTrue(safeDossier.getAwlWordCount() > 0 && safeDossier.getAwlWordsUsed().contains("significant"),
                "AWL matching should stay aligned after digits/contractions");

        // Actual first-person opinion phrase MUST still trigger
        String opinionText = task1SafeText + "\nI personally think Stokeford became too crowded.";
        IeltsNlpDossierDto opinionDossier = analyzer.analyze(mapPrompt, opinionText, spec);
        assertTrue(opinionDossier.isHasPersonalOpinionViolation());
    }
}
