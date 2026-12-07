package com.parrotalk.backend.ielts;

import com.parrotalk.backend.constant.ielts.IeltsCriterion;
import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.dto.ielts.IeltsGradingResultDto;
import com.parrotalk.backend.dto.ielts.IeltsGradingResultDto.AppliedBandCapDto;
import com.parrotalk.backend.dto.ielts.IeltsGradingResultDto.InlineIssueDto;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto.NlpRuleIssue;
import com.parrotalk.backend.dto.ielts.RawIeltsGradingPayload;
import com.parrotalk.backend.dto.ielts.RawIeltsGradingPayload.RawCriterionBlock;
import com.parrotalk.backend.dto.ielts.RawIeltsGradingPayload.RawInlineIssue;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import com.parrotalk.backend.ielts.service.IeltsBandCalibrationEngine;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IeltsBandCalibrationEngineTest {

    private final IeltsBandCalibrationEngine engine = new IeltsBandCalibrationEngine();

    @Test
    void roundingAndFullTestWeightingFollowOfficialIeltsRules() {
        // Inside Writing & Speaking: averages round DOWN to nearest 0.5
        assertEquals(6.0, IeltsBandCalibrationEngine.roundDownToHalfBand(6.25));
        assertEquals(6.5, IeltsBandCalibrationEngine.roundDownToHalfBand(6.75));
        assertEquals(6.0, IeltsBandCalibrationEngine.roundDownToHalfBand(6.125));
        assertEquals(9.0, IeltsBandCalibrationEngine.roundDownToHalfBand(9.6));
        assertEquals(0.0, IeltsBandCalibrationEngine.roundDownToHalfBand(-1.0));

        // 4-skill Overall TRF only: .25/.75 round UP to nearest 0.5
        assertEquals(6.5, IeltsBandCalibrationEngine.roundOverallFourSkillsBand(6.25));
        assertEquals(7.0, IeltsBandCalibrationEngine.roundOverallFourSkillsBand(6.75));
        assertEquals(6.0, IeltsBandCalibrationEngine.roundOverallFourSkillsBand(6.125));

        assertEquals(6.0, IeltsBandCalibrationEngine.calculateSingleTaskBand(6, 6, 7, 6));
        assertEquals(6.5, IeltsBandCalibrationEngine.calculateSingleTaskBand(7, 7, 7, 6));
        assertEquals(6.5, IeltsBandCalibrationEngine.calculateSingleTaskBand(7, 6, 7, 7));

        // Official 1/3 Task 1 + 2/3 Task 2 weighting (rounded DOWN to nearest 0.5)
        assertEquals(7.0, IeltsBandCalibrationEngine.calculateFullTestBand(6.0, 8.0));
        assertEquals(6.5, IeltsBandCalibrationEngine.calculateFullTestBand(6.0, 7.0));
        assertEquals(6.0, IeltsBandCalibrationEngine.calculateFullTestBand(7.0, 6.0));

        // 12-criterion-unit weighted average preserves exact arithmetic before rounding down once:
        // Task 1: 6+6+7+6 = 25; Task 2: 7+7+7+6 = 27 -> (25 + 2*27)/12 = 79/12 = 6.583 -> 6.5
        assertEquals(6.5, IeltsBandCalibrationEngine.calculateFullTestBandFromCriteria(
                6, 6, 7, 6,
                7, 7, 7, 6));
    }

    @Test
    void enforcesOfficialMay2023UniversalAndTask2CeilingsWithoutArbitraryNearMinPenalty() {
        IeltsWritingPrompt task2Prompt = buildPrompt(IeltsModule.ACADEMIC, IeltsTaskType.TASK_2, IeltsQuestionType.OPINION, 250);
        RawIeltsGradingPayload highRaw = allEightRaw(task2CapsClean(), cleanCc(), cleanLr(), cleanGra());

        // 1. Empty / 100% copied script -> netWords == 0 -> all criteria capped at 0
        IeltsGradingResultDto emptyRes = engine.calibrate(task2Prompt, "", baseHealthyDossier(0, 40), highRaw, "en");
        assertEquals(0.0, emptyRes.getOverallBand());
        assertTrue(capCodes(emptyRes).contains("EMPTY_SCRIPT"));

        // 2. Totally memorised -> Band 0
        Map<String, Boolean> memorisedChecklist = task2CapsClean();
        memorisedChecklist.put("totallyMemorised", true);
        IeltsGradingResultDto memRes = engine.calibrate(task2Prompt, "Memorised essay...", baseHealthyDossier(260, 260),
                allEightRaw(memorisedChecklist, cleanCc(), cleanLr(), cleanGra()), "en");
        assertEquals(0.0, memRes.getOverallBand());
        assertTrue(capCodes(memRes).contains("TOTALLY_MEMORISED"));

        // 3. <= 20 net words -> Bold Band 1 across all 4 criteria
        IeltsGradingResultDto under20Res = engine.calibrate(task2Prompt, "Short answer only.", baseHealthyDossier(18, 18), highRaw, "en");
        assertEquals(1.0, under20Res.getOverallBand());
        assertEquals(1, under20Res.getTaTrBand());
        assertEquals(1, under20Res.getCcBand());
        assertEquals(1, under20Res.getLrBand());
        assertEquals(1, under20Res.getGraBand());
        assertTrue(capCodes(under20Res).contains("UNDER_20_WORDS"));

        // 4. Wholly unrelated -> TR 1, CC 2; Off-topic -> TR 2, CC 2
        Map<String, Boolean> unrelatedChecklist = task2CapsClean();
        unrelatedChecklist.put("whollyUnrelated", true);
        IeltsGradingResultDto unrelatedRes = engine.calibrate(task2Prompt, "About cooking...", baseHealthyDossier(260, 260),
                allEightRaw(unrelatedChecklist, cleanCc(), cleanLr(), cleanGra()), "en");
        assertEquals(1, unrelatedRes.getTaTrBand());
        assertEquals(2, unrelatedRes.getCcBand());
        assertTrue(capCodes(unrelatedRes).contains("WHOLLY_UNRELATED"));

        Map<String, Boolean> offTopicChecklist = task2CapsClean();
        offTopicChecklist.put("offTopic", true);
        IeltsGradingResultDto offTopicRes = engine.calibrate(task2Prompt, "Off-topic...", baseHealthyDossier(260, 260),
                allEightRaw(offTopicChecklist, cleanCc(), cleanLr(), cleanGra()), "en");
        assertEquals(2, offTopicRes.getTaTrBand());
        assertEquals(2, offTopicRes.getCcBand());
        assertTrue(capCodes(offTopicRes).contains("OFF_TOPIC"));

        // 5. Excessive prompt copying (>=60%) caps TA/TR, LR, GRA at 3
        IeltsNlpDossierDto copyDossier = baseHealthyDossier(260, 400);
        copyDossier.setPromptCopiedRatio(0.65);
        IeltsGradingResultDto copyRes = engine.calibrate(task2Prompt, "copied...", copyDossier, highRaw, "vi");
        assertEquals(3, copyRes.getTaTrBand());
        assertEquals(3, copyRes.getLrBand());
        assertEquals(3, copyRes.getGraBand());
        assertTrue(capCodes(copyRes).contains("EXCESSIVE_PROMPT_COPYING"));

        // 6. Extreme brevity (<=60 net words T2 / <=50 net words T1) -> INSUFFICIENT_LENGTH_EVIDENCE (TA/TR, LR, GRA 3)
        IeltsGradingResultDto briefRes = engine.calibrate(task2Prompt, "Too brief...", baseHealthyDossier(50, 50), highRaw, "en");
        assertEquals(3, briefRes.getTaTrBand());
        assertEquals(3, briefRes.getLrBand());
        assertEquals(3, briefRes.getGraBand());
        assertTrue(capCodes(briefRes).contains("INSUFFICIENT_LENGTH_EVIDENCE"));

        // 7. May 2023 removes fixed penalties near minimum: 238w Task 2 or 142w Task 1 gets NO arbitrary length cap
        IeltsGradingResultDto nearMinT2 = engine.calibrate(task2Prompt, "Well-developed 238w essay...", baseHealthyDossier(238, 238), highRaw, "en");
        assertEquals(8.0, nearMinT2.getOverallBand());
        assertTrue(nearMinT2.getAppliedBandCaps().isEmpty());

        IeltsWritingPrompt t1Acad = buildPrompt(IeltsModule.ACADEMIC, IeltsTaskType.TASK_1, IeltsQuestionType.LINE_GRAPH, 150);
        Map<String, Boolean> t1Clean = new LinkedHashMap<>();
        t1Clean.put("overviewAttempted", true);
        t1Clean.put("hasClearOverview", true);
        t1Clean.put("coversAllKeyFeatures", true);
        t1Clean.put("supportedByFigures", true);
        IeltsNlpDossierDto t1Dossier142 = baseHealthyDossier(142, 142);
        t1Dossier142.setMatchedDataFigures(List.of("42%"));
        IeltsGradingResultDto nearMinT1 = engine.calibrate(t1Acad, "Clean 142w report...", t1Dossier142,
                allEightRaw(t1Clean, cleanCc(), cleanLr(), cleanGra()), "en");
        assertEquals(8.0, nearMinT1.getOverallBand());
        assertTrue(nearMinT1.getAppliedBandCaps().isEmpty());

        // 8. Inappropriate format + bullet notes -> TA_TR 4 (INAPPROPRIATE_FORMAT), CC 5 (BULLET_NOTE_FORMAT)
        IeltsNlpDossierDto bulletUnderlengthDossier = baseHealthyDossier(100, 100);
        bulletUnderlengthDossier.setBulletPointLineRatio(0.50);
        IeltsGradingResultDto bulletRes = engine.calibrate(task2Prompt, "- bullet point", bulletUnderlengthDossier, highRaw, "vi");
        assertEquals(4, bulletRes.getTaTrBand());
        assertEquals(5, bulletRes.getCcBand());
        assertTrue(capCodes(bulletRes).containsAll(List.of("SEVERE_UNDERLENGTH", "INAPPROPRIATE_FORMAT", "BULLET_NOTE_FORMAT")));

        // 9. Single paragraph Task 2 -> NO_PARAGRAPHING CC 5; Single paragraph Task 1 -> TASK1_PARAGRAPHING_LIMIT CC 7
        IeltsNlpDossierDto noParaDossier = baseHealthyDossier(260, 260);
        noParaDossier.setParagraphCount(1);
        IeltsGradingResultDto noParaT2 = engine.calibrate(task2Prompt, "Single block essay...", noParaDossier, highRaw, "en");
        assertEquals(5, noParaT2.getCcBand());
        assertTrue(capCodes(noParaT2).contains("NO_PARAGRAPHING"));

        IeltsNlpDossierDto noParaT1Dossier = baseHealthyDossier(170, 170);
        noParaT1Dossier.setParagraphCount(1);
        noParaT1Dossier.setMatchedDataFigures(List.of("50%"));
        IeltsGradingResultDto noParaT1 = engine.calibrate(t1Acad, "Single block report...", noParaT1Dossier,
                allEightRaw(t1Clean, cleanCc(), cleanLr(), cleanGra()), "en");
        assertEquals(7, noParaT1.getCcBand());
        assertTrue(capCodes(noParaT1).contains("TASK1_PARAGRAPHING_LIMIT"));

        // 10. Bold LR Band 4 + Bold GRA Band 4 + GRA Band 6/7 distinctions
        Map<String, Boolean> lrBad = cleanLr();
        lrBad.put("vocabularyUnrelatedOrMemorised", true);
        Map<String, Boolean> graRareSub = cleanGra();
        graRareSub.put("simpleSentencesPredominate", true);
        graRareSub.put("frequentErrorFreeSentences", false);
        IeltsGradingResultDto lrGraRes = engine.calibrate(task2Prompt, "Essay...", baseHealthyDossier(260, 260),
                allEightRaw(task2CapsClean(), cleanCc(), lrBad, graRareSub), "en");
        assertEquals(4, lrGraRes.getLrBand());
        assertEquals(4, lrGraRes.getGraBand());
        assertTrue(capCodes(lrGraRes).containsAll(List.of(
                "VOCABULARY_UNRELATED_OR_MEMORISED",
                "RARE_SUBORDINATE_CLAUSES",
                "NOT_FREQUENT_ERROR_FREE"
        )));
    }

    @Test
    void enforcesAcademicTask1CapsMissingOverviewUnclearOverviewAndDataSupportWithoutMasking() {
        IeltsWritingPrompt linePrompt = buildPrompt(IeltsModule.ACADEMIC, IeltsTaskType.TASK_1, IeltsQuestionType.LINE_GRAPH, 150);

        // overviewAttempted == false -> MISSING_OVERVIEW max 5 + multiple caps preserved on same criterion
        Map<String, Boolean> noOverviewChecklist = new LinkedHashMap<>();
        noOverviewChecklist.put("overviewAttempted", false);
        noOverviewChecklist.put("hasClearOverview", false);
        noOverviewChecklist.put("coversAllKeyFeatures", true);
        noOverviewChecklist.put("inappropriateFormat", true);

        Map<String, Boolean> ccChecklist = cleanCc();
        ccChecklist.put("mechanicalCohesion", true);

        Map<String, Boolean> lrChecklist = cleanLr();
        lrChecklist.put("spellingErrorsImpedeMeaning", true);

        Map<String, Boolean> graChecklist = cleanGra();
        graChecklist.put("majoritySentencesErrorFree", false);

        IeltsNlpDossierDto noDataDossier = baseHealthyDossier(175, 175);
        Map<String, Boolean> missingDataChecklist = new LinkedHashMap<>(noOverviewChecklist);
        missingDataChecklist.put("supportedByFigures", false);

        IeltsGradingResultDto res = engine.calibrate(
                linePrompt,
                "Essay sample...",
                noDataDossier,
                allEightRaw(missingDataChecklist, ccChecklist, lrChecklist, graChecklist),
                "vi");
        assertEquals(4, res.getTaTrBand());
        assertEquals(6, res.getCcBand());
        assertEquals(5, res.getLrBand());
        assertEquals(7, res.getGraBand());
        // Raw criteria = 4, 6, 5, 7 -> sum = 22 -> mean 5.5 -> overall 5.5
        assertEquals(5.5, res.getOverallBand());
        assertEquals(5.5, res.getRawMeanBand());
        assertTrue(capCodes(res).containsAll(List.of(
                "INAPPROPRIATE_FORMAT",
                "MISSING_OVERVIEW",
                "NO_DATA_SUPPORT",
                "MECHANICAL_COHESION",
                "SPELLING_IMPEDES_MEANING",
                "NOT_MAJORITY_ERROR_FREE"
        )));

        // overviewAttempted == true && hasClearOverview == false -> UNCLEAR_OVERVIEW max 6
        Map<String, Boolean> unclearOverview = new LinkedHashMap<>();
        unclearOverview.put("overviewAttempted", true);
        unclearOverview.put("hasClearOverview", false);
        unclearOverview.put("coversAllKeyFeatures", true);
        unclearOverview.put("supportedByFigures", true);
        IeltsNlpDossierDto figureDossier = baseHealthyDossier(175, 175);
        figureDossier.setMatchedDataFigures(List.of("42%"));

        IeltsGradingResultDto unclearRes = engine.calibrate(
                linePrompt, "Essay sample...", figureDossier,
                allEightRaw(unclearOverview, cleanCc(), cleanLr(), cleanGra()), "en");
        assertEquals(6, unclearRes.getTaTrBand());
        assertTrue(capCodes(unclearRes).contains("UNCLEAR_OVERVIEW"));

        // Map/Process Task 1 without numbers must NOT trigger NO_DATA_SUPPORT
        IeltsWritingPrompt mapPrompt = buildPrompt(IeltsModule.ACADEMIC, IeltsTaskType.TASK_1, IeltsQuestionType.MAP, 150);
        Map<String, Boolean> mapChecklist = new LinkedHashMap<>();
        mapChecklist.put("overviewAttempted", true);
        mapChecklist.put("hasClearOverview", true);
        mapChecklist.put("coversAllKeyFeatures", true);
        mapChecklist.put("supportedByFigures", false);

        IeltsGradingResultDto mapRes = engine.calibrate(
                mapPrompt, "Village map changes...", baseHealthyDossier(175, 175),
                allEightRaw(mapChecklist, cleanCc(), cleanLr(), cleanGra()), "en");
        assertEquals(8, mapRes.getTaTrBand());
        assertTrue(capCodes(mapRes).isEmpty());
    }

    @Test
    void enforcesGeneralTrainingLetterBulletToneAndTask2Caps() {
        IeltsWritingPrompt gtPrompt = buildPrompt(IeltsModule.GENERAL_TRAINING, IeltsTaskType.TASK_1, IeltsQuestionType.FORMAL_LETTER, 150);

        // 2/3 bullets covered -> MISSING_BULLET_POINTS bold cap TA at 4
        Map<String, Boolean> missingBulletChecklist = new LinkedHashMap<>();
        missingBulletChecklist.put("bullet1Covered", true);
        missingBulletChecklist.put("bullet2Covered", true);
        missingBulletChecklist.put("bullet3Covered", false);
        missingBulletChecklist.put("purposeClear", true);
        missingBulletChecklist.put("toneAppropriate", true);

        IeltsGradingResultDto gtBulletRes = engine.calibrate(
                gtPrompt,
                "Dear Sir,\n\nI am writing to ask.\n\nYours faithfully",
                baseHealthyDossier(165, 165),
                allEightRaw(missingBulletChecklist, cleanCc(), cleanLr(), cleanGra()),
                "en");
        assertEquals(4, gtBulletRes.getTaTrBand());
        assertTrue(capCodes(gtBulletRes).contains("MISSING_BULLET_POINTS"));

        // All 3 bullets covered, but inadequate coverage -> INADEQUATE_BULLET_COVERAGE max 5
        Map<String, Boolean> shallowBullets = new LinkedHashMap<>();
        shallowBullets.put("bullet1Covered", true);
        shallowBullets.put("bullet2Covered", true);
        shallowBullets.put("bullet3Covered", true);
        shallowBullets.put("allBulletsAdequatelyCovered", false);
        shallowBullets.put("purposeClear", true);
        shallowBullets.put("toneAppropriate", true);
        IeltsGradingResultDto gtShallowRes = engine.calibrate(
                gtPrompt,
                "Dear Sir,\n\nBrief answer...\n\nYours faithfully",
                baseHealthyDossier(165, 165),
                allEightRaw(shallowBullets, cleanCc(), cleanLr(), cleanGra()),
                "en");
        assertEquals(5, gtShallowRes.getTaTrBand());
        assertTrue(capCodes(gtShallowRes).contains("INADEQUATE_BULLET_COVERAGE"));

        // Inappropriate tone -> Bold Band 4 INAPPROPRIATE_TONE
        Map<String, Boolean> badToneChecklist = new LinkedHashMap<>();
        badToneChecklist.put("bullet1Covered", true);
        badToneChecklist.put("bullet2Covered", true);
        badToneChecklist.put("bullet3Covered", true);
        badToneChecklist.put("purposeClear", true);
        badToneChecklist.put("toneInappropriate", true);

        IeltsGradingResultDto gtToneRes = engine.calibrate(
                gtPrompt,
                "Hey buddy,\n\nFix this now.\n\nCheers",
                baseHealthyDossier(165, 165),
                allEightRaw(badToneChecklist, cleanCc(), cleanLr(), cleanGra()),
                "en");
        assertEquals(4, gtToneRes.getTaTrBand());
        assertTrue(capCodes(gtToneRes).contains("INAPPROPRIATE_TONE"));

        // Task 2 unaddressed parts + NLP mechanical cohesion + LT low error-free ratio + spelling impeding meaning
        IeltsWritingPrompt task2Prompt = buildPrompt(IeltsModule.ACADEMIC, IeltsTaskType.TASK_2, IeltsQuestionType.TWO_PART_QUESTION, 250);
        Map<String, Boolean> t2Checklist = new LinkedHashMap<>();
        t2Checklist.put("addressesAllPromptParts", false);
        t2Checklist.put("clearPositionThroughout", true);

        Map<String, Boolean> t2Lr = cleanLr();
        t2Lr.put("spellingErrorsImpedeMeaning", true);

        IeltsNlpDossierDto weakNlp = baseHealthyDossier(270, 270);
        weakNlp.setSentenceCount(10);
        weakNlp.setEstimatedErrorFreeSentenceRatio(0.30);
        weakNlp.setErrorsPer100Words(6.5);
        weakNlp.setFrontLoadedLinkerRatio(0.65);
        weakNlp.setMechanicalCohesionFlag(true);
        weakNlp.setSpellingErrorsPer100Words(4.5);

        IeltsGradingResultDto t2Res = engine.calibrate(
                task2Prompt,
                "Essay body...",
                weakNlp,
                allEightRaw(t2Checklist, cleanCc(), t2Lr, cleanGra()),
                "en");
        assertEquals(5, t2Res.getTaTrBand());
        assertEquals(6, t2Res.getCcBand());
        assertEquals(5, t2Res.getLrBand());
        assertEquals(6, t2Res.getGraBand());
        // (5+6+5+6)/4 = 5.5
        assertEquals(5.5, t2Res.getOverallBand());
        assertTrue(capCodes(t2Res).containsAll(List.of(
                "UNADDRESSED_PROMPT_PARTS",
                "MECHANICAL_COHESION",
                "SPELLING_IMPEDES_MEANING",
                "NOT_FREQUENT_ERROR_FREE",
                "NOT_MAJORITY_ERROR_FREE"
        )));

        // Raw NLP spelling count alone without spellingErrorsImpedeMeaning=true must not artificially cap LR at 5
        IeltsNlpDossierDto minorSpellingNlp = baseHealthyDossier(270, 270);
        minorSpellingNlp.setSpellingErrorsPer100Words(4.5);
        IeltsGradingResultDto minorSpellRes = engine.calibrate(
                task2Prompt,
                "Essay body...",
                minorSpellingNlp,
                allEightRaw(task2CapsClean(), cleanCc(), cleanLr(), cleanGra()),
                "en");
        assertEquals(8, minorSpellRes.getLrBand());
        assertTrue(minorSpellRes.getAppliedBandCaps().isEmpty());

        // Task 2 unclear position -> NO_CLEAR_POSITION caps TR at 6 -> rawMean = (6+8+8+8)/4 = 7.5
        Map<String, Boolean> noPosChecklist = new LinkedHashMap<>();
        noPosChecklist.put("addressesAllPromptParts", true);
        noPosChecklist.put("clearPositionThroughout", false);
        IeltsGradingResultDto posRes = engine.calibrate(
                task2Prompt,
                "Essay body...",
                baseHealthyDossier(270, 270),
                allEightRaw(noPosChecklist, cleanCc(), cleanLr(), cleanGra()),
                "en");
        assertEquals(6, posRes.getTaTrBand());
        assertTrue(capCodes(posRes).contains("NO_CLEAR_POSITION"));
    }

    @Test
    void mergesInlineIssuesWithoutOverlappingOffsets() {
        IeltsWritingPrompt prompt = buildPrompt(IeltsModule.ACADEMIC, IeltsTaskType.TASK_2, IeltsQuestionType.OPINION, 250);
        String essay = "Nowadays, many students goes abroad for higher education and they improves rapidly.";

        int goesOffset = essay.indexOf("goes");
        int improvesOffset = essay.indexOf("improves");

        RawInlineIssue aiIssue = RawInlineIssue.builder()
                .type("GRAMMAR")
                .criterion("GRA")
                .severity("MAJOR")
                .original("students goes")
                .suggestion("students go")
                .explanation("Plural subject takes base verb 'go'.")
                .build();

        IeltsNlpDossierDto dossier = baseHealthyDossier(260, 260);
        dossier.setLanguageToolIssues(List.of(
                // Overlaps "students goes" -> should be deduplicated out
                NlpRuleIssue.builder()
                        .ruleId("LT_OVERLAP")
                        .type("GRAMMAR")
                        .severity("MAJOR")
                        .offset(goesOffset)
                        .length(4)
                        .original("goes")
                        .suggestion("go")
                        .explanation("Subject-verb agreement")
                        .build(),
                // Non-overlapping -> should be preserved and sorted after AI issue
                NlpRuleIssue.builder()
                        .ruleId("LT_NON_OVERLAP")
                        .type("GRAMMAR")
                        .severity("MAJOR")
                        .offset(improvesOffset)
                        .length(8)
                        .original("improves")
                        .suggestion("improve")
                        .explanation("Plural pronoun 'they' takes 'improve'.")
                        .build()
        ));

        RawIeltsGradingPayload raw = allEightRaw(task2CapsClean(), cleanCc(), cleanLr(), cleanGra());
        raw.setInlineIssues(List.of(aiIssue));

        IeltsGradingResultDto res = engine.calibrate(prompt, essay, dossier, raw, "en");
        List<InlineIssueDto> issues = res.getInlineIssues();

        assertEquals(2, issues.size());
        assertEquals("AI", issues.get(0).getSource());
        assertEquals(essay.indexOf("students goes"), issues.get(0).getOffset());
        assertEquals("LANGUAGETOOL", issues.get(1).getSource());
        assertEquals(improvesOffset, issues.get(1).getOffset());
    }

    private static IeltsWritingPrompt buildPrompt(
            IeltsModule module, IeltsTaskType taskType, IeltsQuestionType qType, int minWords) {
        return IeltsWritingPrompt.builder()
                .module(module)
                .taskType(taskType)
                .questionType(qType)
                .title("Test Prompt")
                .topic("Education")
                .promptText("Write an essay about technology in education.")
                .minWords(minWords)
                .recommendedMinutes(taskType == IeltsTaskType.TASK_1 ? 20 : 40)
                .build();
    }

    private static IeltsNlpDossierDto baseHealthyDossier(int netWords, int rawWords) {
        return IeltsNlpDossierDto.builder()
                .languageToolAvailable(true)
                .rawWordCount(rawWords)
                .netWordCount(netWords)
                .promptCopiedRatio(0.05)
                .bulletPointLineRatio(0.0)
                .paragraphCount(4)
                .sentenceCount(12)
                .estimatedErrorFreeSentenceRatio(0.9)
                .errorsPer100Words(0.5)
                .spellingErrorsPer100Words(0.0)
                .mechanicalCohesionFlag(false)
                .hasPersonalOpinionViolation(false)
                .build();
    }

    private static RawIeltsGradingPayload allEightRaw(
            Map<String, Boolean> taCheck,
            Map<String, Boolean> ccCheck,
            Map<String, Boolean> lrCheck,
            Map<String, Boolean> graCheck) {
        return RawIeltsGradingPayload.builder()
                .taTr(block(8, taCheck))
                .cc(block(8, ccCheck))
                .lr(block(8, lrCheck))
                .gra(block(8, graCheck))
                .overallSummary("Summary")
                .build();
    }

    private static RawCriterionBlock block(int rawBand, Map<String, Boolean> checklist) {
        return RawCriterionBlock.builder()
                .rawBand(rawBand)
                .evidenceQuotes(List.of("sample quote"))
                .checklist(checklist)
                .strengths(List.of("strength"))
                .weaknesses(List.of("weakness"))
                .nextBandAdvice("advice")
                .build();
    }

    private static Map<String, Boolean> task2CapsClean() {
        Map<String, Boolean> map = new LinkedHashMap<>();
        map.put("addressesAllPromptParts", true);
        map.put("clearPositionThroughout", true);
        map.put("ideasUnderdeveloped", false);
        map.put("offTopic", false);
        return map;
    }

    private static Map<String, Boolean> cleanCc() {
        Map<String, Boolean> map = new LinkedHashMap<>();
        map.put("logicalParagraphing", true);
        map.put("clearCentralTopicPerPara", true);
        map.put("mechanicalCohesion", false);
        return map;
    }

    private static Map<String, Boolean> cleanLr() {
        Map<String, Boolean> map = new LinkedHashMap<>();
        map.put("spellingErrorsImpedeMeaning", false);
        map.put("unnaturalOrInaccurateCollocations", false);
        return map;
    }

    private static Map<String, Boolean> cleanGra() {
        Map<String, Boolean> map = new LinkedHashMap<>();
        map.put("frequentErrorsCausingStrain", false);
        map.put("majoritySentencesErrorFree", true);
        map.put("mixOfSimpleAndComplex", true);
        return map;
    }

    private static Set<String> capCodes(IeltsGradingResultDto dto) {
        return dto.getAppliedBandCaps().stream()
                .map(AppliedBandCapDto::getCapCode)
                .collect(Collectors.toSet());
    }
}
