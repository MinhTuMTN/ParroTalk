package com.parrotalk.backend.ielts.service;

import com.parrotalk.backend.constant.ielts.IeltsCriterion;
import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.dto.ielts.IeltsGradingResultDto;
import com.parrotalk.backend.dto.ielts.IeltsGradingResultDto.AppliedBandCapDto;
import com.parrotalk.backend.dto.ielts.IeltsGradingResultDto.CriterionAssessmentDto;
import com.parrotalk.backend.dto.ielts.IeltsGradingResultDto.InlineIssueDto;
import com.parrotalk.backend.dto.ielts.IeltsGradingResultDto.UpgradedSentenceDto;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto.NlpRuleIssue;
import com.parrotalk.backend.dto.ielts.RawIeltsGradingPayload;
import com.parrotalk.backend.dto.ielts.RawIeltsGradingPayload.RawCriterionBlock;
import com.parrotalk.backend.dto.ielts.RawIeltsGradingPayload.RawInlineIssue;
import com.parrotalk.backend.dto.ielts.RawIeltsGradingPayload.RawUpgradedSentence;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Deterministic Official IELTS May 2023 Band-Cap & Calibration Engine.
 * Enforces official IELTS Writing rounding (round DOWN within Writing, round .25/.75 UP only on 4-skill Overall TRF),
 * bolded May 2023 negative-feature ceilings without masking secondary caps on the same criterion,
 * integer 0-9 criterion bands, and non-overlapping inline issue span merging.
 */
@Service
public class IeltsBandCalibrationEngine {

    public IeltsGradingResultDto calibrate(
            IeltsWritingPrompt prompt,
            String essayText,
            IeltsNlpDossierDto dossier,
            RawIeltsGradingPayload raw,
            String feedbackLanguage) {

        int rawTa = clampBand(raw.getTaTr() != null ? raw.getTaTr().getRawBand() : 0);
        int rawCc = clampBand(raw.getCc() != null ? raw.getCc().getRawBand() : 0);
        int rawLr = clampBand(raw.getLr() != null ? raw.getLr().getRawBand() : 0);
        int rawGra = clampBand(raw.getGra() != null ? raw.getGra().getRawBand() : 0);

        int[] rawBands = new int[]{rawTa, rawCc, rawLr, rawGra}; // 0=TA_TR, 1=CC, 2=LR, 3=GRA
        int[] bands = rawBands.clone();
        List<AppliedBandCapDto> caps = new ArrayList<>();
        Set<String> recordedCapKeys = new HashSet<>();

        int netWords = dossier != null ? dossier.getNetWordCount() : 0;
        int rawWords = dossier != null ? dossier.getRawWordCount() : 0;
        double copiedRatio = dossier != null ? dossier.getPromptCopiedRatio() : 0.0;
        double bulletRatio = dossier != null ? dossier.getBulletPointLineRatio() : 0.0;
        int paraCount = dossier != null ? dossier.getParagraphCount() : 0;

        Map<String, Boolean> taChecklist = checklistOf(raw.getTaTr());
        Map<String, Boolean> ccChecklist = checklistOf(raw.getCc());
        Map<String, Boolean> lrChecklist = checklistOf(raw.getLr());
        Map<String, Boolean> graChecklist = checklistOf(raw.getGra());

        boolean isTask1 = prompt != null && prompt.getTaskType() == IeltsTaskType.TASK_1;

        // 1. Official Band 0 rules (non-attempt, non-English, or wholly memorised)
        if (netWords == 0 || isTrue(taChecklist, "nonEnglishOrBlank")) {
            for (int i = 0; i < 4; i++) {
                applyCap(rawBands, bands, i, 0, "EMPTY_SCRIPT",
                        "No original English response was provided (or text entirely copies the prompt).",
                        "Không có nội dung tiếng Anh tự viết (hoặc sao chép toàn bộ đề bài).",
                        caps, recordedCapKeys);
            }
        }
        if (isTrue(taChecklist, "totallyMemorised")) {
            for (int i = 0; i < 4; i++) {
                applyCap(rawBands, bands, i, 0, "TOTALLY_MEMORISED",
                        "Official May 2023 Band 0: response appears totally memorised.",
                        "Quy chuẩn IELTS May 2023 Band 0: bài viết bị xác định là học thuộc lòng hoàn toàn.",
                        caps, recordedCapKeys);
            }
        }

        // 2. Official May 2023 Band 1 across all criteria: <= 20 words, or wholly unrelated content
        if (netWords > 0 && netWords <= 20) {
            for (int i = 0; i < 4; i++) {
                applyCap(rawBands, bands, i, 1, "UNDER_20_WORDS",
                        "Official May 2023 Bold Rule: responses of 20 words or fewer are rated at Band 1 across all criteria.",
                        "Quy chuẩn IELTS May 2023 (in đậm): bài viết từ 20 từ trở xuống bị chấm tối đa Band 1 ở cả 4 tiêu chí.",
                        caps, recordedCapKeys);
            }
        }
        if (isTrue(taChecklist, "whollyUnrelated")) {
            applyCap(rawBands, bands, 0, 1, "WHOLLY_UNRELATED",
                    "Official May 2023 Band 1 TA/TR: content is wholly unrelated to the task.",
                    "Quy chuẩn IELTS May 2023 Band 1 TA/TR: nội dung hoàn toàn không liên quan đến đề bài.",
                    caps, recordedCapKeys);
            applyCap(rawBands, bands, 1, 2, "WHOLLY_UNRELATED",
                    "Official May 2023 Bold Band 2 CC: little relevant message or entirely off-topic.",
                    "Quy chuẩn IELTS May 2023 (in đậm) Band 2 CC: hầu như không có thông điệp liên quan / lạc đề hoàn toàn.",
                    caps, recordedCapKeys);
        }

        // 3. Off-topic / misunderstood prompt / excessive prompt copying (May 2023 Band 2-3)
        if (isTrue(taChecklist, "offTopic")) {
            applyCap(rawBands, bands, 0, 2, "OFF_TOPIC",
                    "Official May 2023 Band 2 TA/TR: content barely relates to the task; entire response may be off-topic.",
                    "Quy chuẩn IELTS May 2023 Band 2 TA/TR: bài viết lạc đề hoặc hầu như không liên quan đến yêu cầu đề.",
                    caps, recordedCapKeys);
            applyCap(rawBands, bands, 1, 2, "OFF_TOPIC",
                    "Official May 2023 Bold Band 2 CC: entire response may be off-topic.",
                    "Quy chuẩn IELTS May 2023 (in đậm) Band 2 CC: bài viết lạc đề hoàn toàn nên CC bị giới hạn tối đa Band 2.",
                    caps, recordedCapKeys);
        }
        if (isTrue(taChecklist, "promptMisunderstood")) {
            applyCap(rawBands, bands, 0, 3, "PROMPT_MISUNDERSTOOD",
                    "Official May 2023 Band 3 TA/TR: fails to address the task requirements due to misunderstanding the prompt.",
                    "Quy chuẩn IELTS May 2023 Band 3 TA/TR: hiểu sai yêu cầu cốt lõi của đề bài.",
                    caps, recordedCapKeys);
        }
        if (copiedRatio >= 0.60) {
            String reasonEn = "Official May 2023 rule: copied rubric/prompt wording must be discounted (>= 60% copied), leaving heavy reliance on prompt language (max Band 3).";
            String reasonVn = "Quy chuẩn IELTS May 2023: từ ngữ chép từ đề bài bị loại trừ khi tính lượng ngôn ngữ tự viết (>= 60% sao chép -> giới hạn Band 3).";
            applyCap(rawBands, bands, 0, 3, "EXCESSIVE_PROMPT_COPYING", reasonEn, reasonVn, caps, recordedCapKeys);
            applyCap(rawBands, bands, 2, 3, "EXCESSIVE_PROMPT_COPYING", reasonEn, reasonVn, caps, recordedCapKeys);
            applyCap(rawBands, bands, 3, 3, "EXCESSIVE_PROMPT_COPYING", reasonEn, reasonVn, caps, recordedCapKeys);
        }

        // 4. Evidence-sufficiency length limits (May 2023 has no fixed per-word penalty at 115-149w T1 or 180-249w T2; only extreme brevity limits evidence)
        if (netWords > 20) {
            if (isTask1) {
                if (netWords <= 50) {
                    applyCap(rawBands, bands, 0, 3, "INSUFFICIENT_LENGTH_EVIDENCE",
                            "Severely underlength Task 1 script (<= 50 net words) provides insufficient content to judge.",
                            "Bài Task 1 quá ngắn (<= 50 từ thực viết), không đủ dữ liệu để đánh giá cao hơn Band 3.",
                            caps, recordedCapKeys);
                    applyCap(rawBands, bands, 2, 3, "INSUFFICIENT_LENGTH_EVIDENCE",
                            "Official May 2023 Band 3 LR: vocabulary resource inadequate due to extreme brevity (<= 50 net words).",
                            "Quy chuẩn IELTS May 2023 Band 3 LR: bài quá ngắn, vốn từ vựng không đủ để đánh giá.",
                            caps, recordedCapKeys);
                    applyCap(rawBands, bands, 3, 3, "INSUFFICIENT_LENGTH_EVIDENCE",
                            "Official May 2023 Bold Band 3 GRA: length is insufficient to provide evidence of sentence control.",
                            "Quy chuẩn IELTS May 2023 (in đậm) Band 3 GRA: quá ngắn để chứng minh khả năng kiểm soát cấu trúc câu.",
                            caps, recordedCapKeys);
                } else if (netWords <= 85) {
                    applyCap(rawBands, bands, 0, 4, "SEVERE_UNDERLENGTH",
                            "Task 1 net word count is severely below 150 words (<= 85), preventing adequate feature coverage.",
                            "Số từ thực viết Task 1 quá thiếu (<= 85/150 từ), không thể bao quát đủ các đặc điểm chính.",
                            caps, recordedCapKeys);
                    applyCap(rawBands, bands, 2, 4, "SEVERE_UNDERLENGTH",
                            "Severely brief Task 1 response limits lexical evidence (<= 85 net words).",
                            "Độ dài quá ngắn (<= 85 từ) làm thiếu bằng chứng đa dạng từ vựng (tối đa LR 4).",
                            caps, recordedCapKeys);
                } else if (netWords < 115) {
                    applyCap(rawBands, bands, 0, 5, "MODERATE_UNDERLENGTH",
                            "Task 1 net word count (< 115/150) noticeably restricts development of key features.",
                            "Số từ thực viết Task 1 còn thiếu nhiều (< 115/150 từ), hạn chế khả năng triển khai chi tiết.",
                            caps, recordedCapKeys);
                }
            } else {
                if (netWords <= 60) {
                    applyCap(rawBands, bands, 0, 3, "INSUFFICIENT_LENGTH_EVIDENCE",
                            "Severely underlength Task 2 script (<= 60 net words) leaves task requirements unaddressed.",
                            "Bài Task 2 quá ngắn (<= 60 từ thực viết), chưa giải quyết được yêu cầu đề.",
                            caps, recordedCapKeys);
                    applyCap(rawBands, bands, 2, 3, "INSUFFICIENT_LENGTH_EVIDENCE",
                            "Official May 2023 Band 3 LR: inadequate evidence of lexical resource due to extreme brevity.",
                            "Quy chuẩn IELTS May 2023 Band 3 LR: quá ngắn để đánh giá vốn từ vựng.",
                            caps, recordedCapKeys);
                    applyCap(rawBands, bands, 3, 3, "INSUFFICIENT_LENGTH_EVIDENCE",
                            "Official May 2023 Bold Band 3 GRA: length is insufficient to show control of sentence forms.",
                            "Quy chuẩn IELTS May 2023 (in đậm) Band 3 GRA: quá ngắn để đánh giá kiểm soát câu.",
                            caps, recordedCapKeys);
                } else if (netWords <= 120) {
                    applyCap(rawBands, bands, 0, 4, "SEVERE_UNDERLENGTH",
                            "Task 2 net word count is severely below 250 words (<= 120), making argument development minimal.",
                            "Số từ thực viết Task 2 quá ngắn (<= 120/250 từ), lập luận chỉ ở mức tối thiểu.",
                            caps, recordedCapKeys);
                    applyCap(rawBands, bands, 2, 4, "SEVERE_UNDERLENGTH",
                            "Severely brief Task 2 essay limits lexical range evidence (<= 120 net words).",
                            "Bài viết quá ngắn (<= 120 từ) giới hạn bằng chứng từ vựng ở mức Band 4.",
                            caps, recordedCapKeys);
                } else if (netWords < 180) {
                    applyCap(rawBands, bands, 0, 5, "MODERATE_UNDERLENGTH",
                            "Task 2 net word count (< 180/250) limits depth and support of main ideas.",
                            "Số từ thực viết Task 2 thiếu nhiều (< 180/250 từ), hạn chế độ sâu lập luận và ví dụ.",
                            caps, recordedCapKeys);
                }
            }
        }

        // 5. Inappropriate format / bullet-note format (Official May 2023 Bold Band 4 TA/TR)
        if (bulletRatio >= 0.35 || isTrue(taChecklist, "inappropriateFormat")) {
            applyCap(rawBands, bands, 0, 4, "INAPPROPRIATE_FORMAT",
                    "Official May 2023 Bold Band 4 TA/TR: format is inappropriate (e.g. bullet points/notes instead of connected prose or essay instead of letter).",
                    "Quy chuẩn IELTS May 2023 (in đậm) Band 4 TA/TR: định dạng bài viết không phù hợp (viết gạch đầu dòng/ghi chú thay vì đoạn văn hoàn chỉnh).",
                    caps, recordedCapKeys);
            if (bulletRatio >= 0.35) {
                applyCap(rawBands, bands, 1, 5, "BULLET_NOTE_FORMAT",
                        "Bullet-point notes prevent coherent paragraph progression and natural linking.",
                        "Định dạng gạch đầu dòng làm gián đoạn mạch liên kết đoạn văn.",
                        caps, recordedCapKeys);
            }
        }

        // 6. Task-specific May 2023 Descriptors & Bold Negative Ceilings
        if (prompt != null && isTask1 && prompt.getModule() == IeltsModule.ACADEMIC) {
            boolean hasOverviewAttemptedKey = taChecklist.containsKey("overviewAttempted");
            if (hasOverviewAttemptedKey && isFalse(taChecklist, "overviewAttempted")) {
                applyCap(rawBands, bands, 0, 5, "MISSING_OVERVIEW",
                        "Official May 2023 TA: Band 6 requires at least attempting a relevant overview; no overview was attempted (max TA 5).",
                        "Quy chuẩn IELTS May 2023: chưa có câu/đoạn Overview khái quát xu hướng chính (Band 6 tối thiểu phải có nỗ lực viết Overview -> tối đa TA 5).",
                        caps, recordedCapKeys);
            } else if (isFalse(taChecklist, "hasClearOverview")) {
                if (!hasOverviewAttemptedKey) {
                    applyCap(rawBands, bands, 0, 5, "MISSING_OVERVIEW",
                            "No clear overview of main trends, differences, or stages is present (capped at TA 5).",
                            "Thiếu Overview khái quát xu hướng/giai đoạn chính (giới hạn tối đa TA 5).",
                            caps, recordedCapKeys);
                } else {
                    applyCap(rawBands, bands, 0, 6, "UNCLEAR_OVERVIEW",
                            "Official May 2023 TA: an overview is attempted (fitting Band 6), but Band 7 requires a clear overview of main trends/differences/stages.",
                            "Quy chuẩn IELTS May 2023: đã có cố gắng viết Overview (mức Band 6), nhưng chưa đủ rõ ràng/nổi bật để đạt Band 7.",
                            caps, recordedCapKeys);
                }
            }

            boolean isQuantitativeChart = prompt.getQuestionType() != IeltsQuestionType.PROCESS_DIAGRAM
                    && prompt.getQuestionType() != IeltsQuestionType.MAP;
            boolean missingQuantitativeData = isQuantitativeChart
                    && (isTrue(taChecklist, "noSupportingData")
                    || (dossier != null && dossier.getRawWordCount() >= 50
                    && dossier.getMatchedDataFigures().isEmpty()
                    && dossier.getUnmatchedDataFigures().isEmpty()
                    && isFalse(taChecklist, "supportedByFigures")));
            if (missingQuantitativeData) {
                applyCap(rawBands, bands, 0, 5, "NO_DATA_SUPPORT",
                        "Official May 2023 Bold Band 5 Academic TA: there is no data/figures cited to support the description.",
                        "Quy chuẩn IELTS May 2023 (in đậm) Band 5 Academic TA: không có số liệu cụ thể dẫn chứng cho mô tả biểu đồ.",
                        caps, recordedCapKeys);
            }

            if (isTrue(taChecklist, "hasMajorDataInaccuracies")) {
                applyCap(rawBands, bands, 0, 5, "MAJOR_DATA_INACCURACY",
                        "Contains major data inaccuracies or misreads key figures/trends from the visual.",
                        "Sai lệch số liệu hoặc hiểu nhầm xu hướng nghiêm trọng so với biểu đồ.",
                        caps, recordedCapKeys);
            }
            if (isTrue(taChecklist, "recountsDetailMechanically")) {
                applyCap(rawBands, bands, 0, 5, "MECHANICAL_DETAIL_RECOUNT",
                        "Recounts details mechanically without grouping or highlighting key features.",
                        "Liệt kê chi tiết máy móc, chưa biết nhóm dữ liệu và làm nổi bật xu hướng chính.",
                        caps, recordedCapKeys);
            }
            if (isTrue(taChecklist, "hasMinorDataInaccuracies")) {
                applyCap(rawBands, bands, 0, 6, "MINOR_DATA_INACCURACY",
                        "Contains minor data inaccuracies that prevent fitting Band 7+ accuracy in Task Achievement.",
                        "Có sai sót nhỏ về số liệu khiến Task Achievement dừng ở tối đa Band 6.",
                        caps, recordedCapKeys);
            }
            if (isFalse(taChecklist, "coversAllKeyFeatures")) {
                applyCap(rawBands, bands, 0, 6, "INCOMPLETE_KEY_FEATURES",
                        "Key features or notable comparisons from the visual are incompletely covered.",
                        "Chưa bao quát đầy đủ các đặc điểm nổi bật hoặc phép so sánh quan trọng của biểu đồ.",
                        caps, recordedCapKeys);
            }
            if (isTrue(taChecklist, "includesSpeculationOrOpinion")) {
                applyCap(rawBands, bands, 0, 6, "TASK1_OPINION_SPECULATION",
                        "Academic Task 1 contains personal opinions, outside causes, or speculation not shown in the visual.",
                        "Task 1 Academic chứa quan điểm cá nhân hoặc suy đoán nguyên nhân ngoài biểu đồ.",
                        caps, recordedCapKeys);
            }
        } else if (prompt != null && isTask1 && prompt.getModule() == IeltsModule.GENERAL_TRAINING) {
            int coveredBullets = countCoveredBullets(taChecklist);
            if (coveredBullets < 3) {
                applyCap(rawBands, bands, 0, 4, "MISSING_BULLET_POINTS",
                        "Official May 2023 Bold Band 4 GT TA: not all three bullet points are presented in the letter.",
                        "Quy chuẩn IELTS May 2023 (in đậm) Band 4 GT TA: không trình bày đủ cả 3 ý (bullet points) trong thư.",
                        caps, recordedCapKeys);
            } else if (isFalse(taChecklist, "allBulletsAdequatelyCovered")) {
                applyCap(rawBands, bands, 0, 5, "INADEQUATE_BULLET_COVERAGE",
                        "Official May 2023 Band 5 GT TA: all bullet points are present, but one or more are insufficiently covered.",
                        "Quy chuẩn IELTS May 2023 Band 5 GT TA: đủ 3 ý nhưng có ít nhất 1 ý còn sơ sài, chưa triển khai rõ.",
                        caps, recordedCapKeys);
            }
            if (isFalse(taChecklist, "purposeClear")) {
                applyCap(rawBands, bands, 0, 5, "UNCLEAR_PURPOSE",
                        "The purpose of the letter is unclear at times.",
                        "Mục đích viết thư đôi chỗ chưa rõ ràng.",
                        caps, recordedCapKeys);
            }
            if (isTrue(taChecklist, "toneInappropriate")) {
                applyCap(rawBands, bands, 0, 4, "INAPPROPRIATE_TONE",
                        "Official May 2023 Bold Band 4 GT TA: tone/register is inappropriate for the recipient.",
                        "Quy chuẩn IELTS May 2023 (in đậm) Band 4 GT TA: văn phong (tone/register) không phù hợp với người nhận thư.",
                        caps, recordedCapKeys);
            } else if (isFalse(taChecklist, "toneAppropriate")) {
                applyCap(rawBands, bands, 0, 5, "VARIABLE_TONE",
                        "Official May 2023 Band 5 GT TA: letter tone is sometimes variable or not fully appropriate.",
                        "Quy chuẩn IELTS May 2023 Band 5 GT TA: văn phong thư thiếu ổn định hoặc chưa phù hợp hoàn toàn.",
                        caps, recordedCapKeys);
            } else if (isTrue(taChecklist, "toneInconsistent")) {
                applyCap(rawBands, bands, 0, 6, "INCONSISTENT_TONE",
                        "Official May 2023 Band 6 GT TA: minor tone inconsistencies prevent reaching Band 7.",
                        "Quy chuẩn IELTS May 2023 Band 6 GT TA: có vài chỗ lệch nhẹ về độ trang trọng giữa các đoạn.",
                        caps, recordedCapKeys);
            }
        } else {
            if (isFalse(taChecklist, "addressesAllPromptParts")) {
                applyCap(rawBands, bands, 0, 5, "UNADDRESSED_PROMPT_PARTS",
                        "Official May 2023 Bold Band 5 TR: main parts of the prompt are only partially/incompletely addressed.",
                        "Quy chuẩn IELTS May 2023 (in đậm) Band 5 TR: chưa trả lời đầy đủ tất cả các vế chính của đề bài Task 2.",
                        caps, recordedCapKeys);
            }
            if (isTrue(taChecklist, "positionDevelopmentUnclear")) {
                applyCap(rawBands, bands, 0, 5, "UNCLEAR_POSITION_DEVELOPMENT",
                        "Official May 2023 Band 5 TR: expresses a position, but its development is not always clear.",
                        "Quy chuẩn IELTS May 2023 Band 5 TR: có nêu quan điểm nhưng sự phát triển lập luận chưa rõ ràng.",
                        caps, recordedCapKeys);
            }
            if (isFalse(taChecklist, "clearPositionThroughout")) {
                applyCap(rawBands, bands, 0, 6, "NO_CLEAR_POSITION",
                        "Official May 2023 TR: position must be clear and developed throughout to reach Band 7.",
                        "Quy chuẩn IELTS May 2023 TR: quan điểm xuyên suốt chưa đủ rõ ràng hoặc thiếu nhất quán để đạt Band 7.",
                        caps, recordedCapKeys);
            }
            if (isTrue(taChecklist, "ideasUnderdeveloped")) {
                applyCap(rawBands, bands, 0, 6, "UNDERDEVELOPED_IDEAS",
                        "Official May 2023 TR: main ideas require fuller extension and specific support for Band 7+.",
                        "Quy chuẩn IELTS May 2023 TR: ý chính còn hơi mỏng/chung chung, cần giải thích và dẫn chứng sâu hơn để lên Band 7+.",
                        caps, recordedCapKeys);
            }
        }

        // 7. Coherence & Cohesion (CC): May 2023 bold paragraphing limit applies strictly to Task 2; Task 1 mentions paragraphing only at Band 8+
        boolean singleBlock = (paraCount <= 1 && rawWords >= 80) || isTrue(ccChecklist, "paragraphingMissingOrInadequate");
        if (singleBlock) {
            if (!isTask1) {
                applyCap(rawBands, bands, 1, 5, "NO_PARAGRAPHING",
                        "Official May 2023 Bold Band 5 Task 2 CC: paragraphing may be missing or inadequate.",
                        "Quy chuẩn IELTS May 2023 (in đậm) Band 5 Task 2 CC: thiếu chia đoạn hoặc chia đoạn không hợp lý.",
                        caps, recordedCapKeys);
            } else {
                applyCap(rawBands, bands, 1, 7, "TASK1_PARAGRAPHING_LIMIT",
                        "Official May 2023 Task 1 CC: Band 8 requires adequate paragraphing; single-block reports are limited to Band 7 CC.",
                        "Quy chuẩn IELTS May 2023 Task 1 CC: Band 8+ yêu cầu chia đoạn hợp lý (bài viết 1 khối bị giới hạn tối đa CC 7).",
                        caps, recordedCapKeys);
            }
        }
        if (!isTask1 && (isFalse(ccChecklist, "logicalParagraphing") || isFalse(ccChecklist, "clearCentralTopicPerPara"))) {
            applyCap(rawBands, bands, 1, 6, "ILLOGICAL_PARAGRAPHING",
                    "Paragraphing is not always logical or lacks a clear central topic within each paragraph (limiting CC to Band 6).",
                    "Cách chia đoạn chưa hoàn toàn logic hoặc mỗi đoạn chưa thể hiện rõ 1 chủ đề trung tâm (tối đa CC 6).",
                    caps, recordedCapKeys);
        }
        boolean nlpMechanical = dossier != null && dossier.getSentenceCount() >= 8 && dossier.getFrontLoadedLinkerRatio() >= 0.60;
        if (isTrue(ccChecklist, "mechanicalCohesion") || nlpMechanical) {
            applyCap(rawBands, bands, 1, 6, "MECHANICAL_COHESION",
                    "Cohesive devices are used mechanically/formulaically at sentence starts (limiting CC to Band 6).",
                    "Lạm dụng từ nối đầu câu theo lối máy móc (mechanical cohesion — tối đa CC 6).",
                    caps, recordedCapKeys);
        }

        // 8. Lexical Resource (LR): May 2023 bold Band 4 unrelated/memorised lexis + spelling/collocation precision
        if (isTrue(lrChecklist, "vocabularyUnrelatedOrMemorised")) {
            applyCap(rawBands, bands, 2, 4, "VOCABULARY_UNRELATED_OR_MEMORISED",
                    "Official May 2023 Bold Band 4 LR: vocabulary is inadequate/unrelated to the task or over-relies on misused memorised/lifted phrases.",
                    "Quy chuẩn IELTS May 2023 (in đậm) Band 4 LR: vốn từ không phù hợp đề bài hoặc dùng máy móc các cụm học thuộc/chép lại.",
                    caps, recordedCapKeys);
        }
        if (isTrue(lrChecklist, "spellingErrorsImpedeMeaning")) {
            applyCap(rawBands, bands, 2, 5, "SPELLING_IMPEDES_MEANING",
                    "Noticeable spelling and/or word-formation errors cause difficulty for the reader (max LR 5).",
                    "Lỗi chính tả và cấu tạo từ xuất hiện nhiều gây khó khăn cho người đọc (tối đa LR 5).",
                    caps, recordedCapKeys);
        }
        if (isTrue(lrChecklist, "limitedRepetitiveVocabulary")) {
            applyCap(rawBands, bands, 2, 5, "LIMITED_REPETITIVE_VOCABULARY",
                    "Resource is limited with repetitive vocabulary or frequent imprecise choices (max LR 5).",
                    "Vốn từ hạn chế, lặp từ nhiều và thiếu sự chính xác (tối đa LR 5).",
                    caps, recordedCapKeys);
        }
        if (isTrue(lrChecklist, "unnaturalOrInaccurateCollocations")) {
            applyCap(rawBands, bands, 2, 6, "UNNATURAL_COLLOCATIONS",
                    "Official May 2023 LR Band 6 (including communicative risk-takers): less common lexis contains inaccuracies in collocation/style.",
                    "Quy chuẩn IELTS May 2023 LR Band 6: đã dùng từ nâng cao nhưng còn lỗi collocation hoặc sắc thái chưa tự nhiên (tối đa LR 6).",
                    caps, recordedCapKeys);
        }

        // 9. Grammatical Range & Accuracy (GRA): May 2023 Bold Band 4 simple sentences + Band 7 frequent error-free vs Band 8 majority (>50%) error-free
        if (isTrue(graChecklist, "simpleSentencesPredominate")) {
            applyCap(rawBands, bands, 3, 4, "RARE_SUBORDINATE_CLAUSES",
                    "Official May 2023 Bold Band 4 GRA: very limited range of structures; subordinate clauses are rare and simple sentences predominate.",
                    "Quy chuẩn IELTS May 2023 (in đậm) Band 4 GRA: câu đơn chiếm đa số, rất hiếm mệnh đề phụ thuộc.",
                    caps, recordedCapKeys);
        }
        if (isTrue(graChecklist, "frequentErrorsCausingStrain")) {
            applyCap(rawBands, bands, 3, 5, "FREQUENT_ERRORS_STRAIN",
                    "Frequent grammatical and punctuation errors may cause difficulty for the reader (max GRA 5).",
                    "Lỗi ngữ pháp và dấu câu dày đặc gây cản trở việc đọc hiểu (tối đa GRA 5).",
                    caps, recordedCapKeys);
        }
        if (isFalse(graChecklist, "mixOfSimpleAndComplex")) {
            applyCap(rawBands, bands, 3, 5, "LIMITED_SENTENCE_VARIETY",
                    "Limited range of structures; attempts at complex forms lack accuracy (max GRA 5).",
                    "Đa dạng cấu trúc câu hạn chế, câu phức còn nhiều lỗi (tối đa GRA 5).",
                    caps, recordedCapKeys);
        }
        boolean ltRareErrorFree = dossier != null && dossier.isLanguageToolAvailable()
                && dossier.getSentenceCount() >= 8
                && dossier.getEstimatedErrorFreeSentenceRatio() < 0.35
                && dossier.getErrorsPer100Words() >= 6.0;
        if (isFalse(graChecklist, "frequentErrorFreeSentences") || ltRareErrorFree) {
            applyCap(rawBands, bands, 3, 6, "NOT_FREQUENT_ERROR_FREE",
                    "Official May 2023 GRA: Band 7 requires frequent error-free sentences; error density limits GRA to Band 6.",
                    "Quy chuẩn IELTS May 2023 GRA: Band 7 đòi hỏi tần suất câu sạch lỗi cao; mật độ lỗi hiện tại giới hạn GRA tối đa Band 6.",
                    caps, recordedCapKeys);
        }
        boolean ltNotMajorityErrorFree = dossier != null && dossier.isLanguageToolAvailable()
                && dossier.getSentenceCount() >= 8
                && dossier.getEstimatedErrorFreeSentenceRatio() <= 0.50
                && dossier.getErrorsPer100Words() >= 3.5;
        if (isFalse(graChecklist, "majoritySentencesErrorFree") || ltNotMajorityErrorFree) {
            applyCap(rawBands, bands, 3, 7, "NOT_MAJORITY_ERROR_FREE",
                    "Official May 2023 GRA: Band 8 requires the majority (>50%) of sentences to be error-free; capped at GRA Band 7.",
                    "Quy chuẩn IELTS May 2023 GRA: Band 8 yêu cầu đa số câu (>50%) sạch lỗi hoàn toàn -> giới hạn tối đa GRA 7.",
                    caps, recordedCapKeys);
        }

        double rawMean = calculateSingleTaskRawMean(bands[0], bands[1], bands[2], bands[3]);
        double overallBand = calculateSingleTaskBand(bands[0], bands[1], bands[2], bands[3]);

        List<CriterionAssessmentDto> criteria = List.of(
                buildCriterionDto(IeltsCriterion.TA_TR, raw.getTaTr(), rawTa, bands[0]),
                buildCriterionDto(IeltsCriterion.CC, raw.getCc(), rawCc, bands[1]),
                buildCriterionDto(IeltsCriterion.LR, raw.getLr(), rawLr, bands[2]),
                buildCriterionDto(IeltsCriterion.GRA, raw.getGra(), rawGra, bands[3])
        );

        List<InlineIssueDto> mergedIssues = mergeInlineIssues(essayText, raw.getInlineIssues(), dossier);
        List<UpgradedSentenceDto> upgrades = mapUpgradedSentences(raw.getUpgradedSentences());

        return IeltsGradingResultDto.builder()
                .overallBand(overallBand)
                .rawMeanBand(Math.round(rawMean * 1000.0) / 1000.0)
                .taTrBand(bands[0])
                .ccBand(bands[1])
                .lrBand(bands[2])
                .graBand(bands[3])
                .rawTaTrBand(rawTa)
                .rawCcBand(rawCc)
                .rawLrBand(rawLr)
                .rawGraBand(rawGra)
                .criteria(criteria)
                .appliedBandCaps(caps)
                .inlineIssues(mergedIssues)
                .upgradedSentences(upgrades)
                .overallSummary(StringUtils.defaultString(raw.getOverallSummary()).trim())
                .feedbackLanguage(feedbackLanguage)
                .nlpDossier(dossier)
                .build();
    }

    public static double calculateSingleTaskRawMean(int taTr, int cc, int lr, int gra) {
        return (taTr + cc + lr + gra) / 4.0;
    }

    /**
     * Real IELTS Writing single-task calculation:
     * Four equally weighted criteria (whole bands 0-9), averaged and rounded DOWN to nearest 0.5
     * (e.g., 7+7+7+6 = 6.75 -> 6.5; 6+6+7+6 = 6.25 -> 6.0).
     */
    public static double calculateSingleTaskBand(int taTr, int cc, int lr, int gra) {
        return roundDownToHalfBand(calculateSingleTaskRawMean(taTr, cc, lr, gra));
    }

    /**
     * Official IELTS Writing 12-unit weighted average (Task 2 counts double Task 1):
     * (Task1_Sum4 + 2 * Task2_Sum4) / 12, rounded DOWN to nearest 0.5.
     */
    public static double calculateFullTestBandFromCriteria(
            int t1Ta, int t1Cc, int t1Lr, int t1Gra,
            int t2Tr, int t2Cc, int t2Lr, int t2Gra) {
        double weighted12 = ((t1Ta + t1Cc + t1Lr + t1Gra) + 2.0 * (t2Tr + t2Cc + t2Lr + t2Gra)) / 12.0;
        return roundDownToHalfBand(weighted12);
    }

    /**
     * Fallback full-test calculation from pre-computed task averages (1/3 Task 1 + 2/3 Task 2), rounded DOWN to nearest 0.5.
     */
    public static double calculateFullTestBand(double task1Score, double task2Score) {
        return roundDownToHalfBand((task1Score + 2.0 * task2Score) / 3.0);
    }

    /**
     * Rounding DOWN to nearest 0.5 band (used inside productive modules: IELTS Writing & Speaking).
     */
    public static double roundDownToHalfBand(double value) {
        double clamped = Math.max(0.0, Math.min(9.0, value));
        return Math.floor((clamped + 1e-9) * 2.0) / 2.0;
    }

    /**
     * Official 4-skill Overall TRF rounding rule (.25 -> .5, .75 -> next integer) for Listening + Reading + Writing + Speaking.
     */
    public static double roundOverallFourSkillsBand(double value) {
        double clamped = Math.max(0.0, Math.min(9.0, value));
        return Math.floor(clamped * 2.0 + 0.5 + 1e-9) / 2.0;
    }

    private void applyCap(
            int[] rawBands,
            int[] bands,
            int index,
            int maxAllowed,
            String capCode,
            String reasonEn,
            String reasonVn,
            List<AppliedBandCapDto> caps,
            Set<String> recordedCapKeys) {
        if (bands[index] > maxAllowed) {
            bands[index] = maxAllowed;
        }
        IeltsCriterion criterion = switch (index) {
            case 0 -> IeltsCriterion.TA_TR;
            case 1 -> IeltsCriterion.CC;
            case 2 -> IeltsCriterion.LR;
            default -> IeltsCriterion.GRA;
        };
        int originalRaw = rawBands[index];
        boolean wasLoweredFromRaw = originalRaw > maxAllowed;
        boolean alignedWithHardCeiling = originalRaw == maxAllowed && maxAllowed <= 5 && originalRaw > 0;
        if ((wasLoweredFromRaw || alignedWithHardCeiling)
                && recordedCapKeys.add(criterion.name() + ":" + capCode)) {
            caps.add(AppliedBandCapDto.builder()
                    .criterion(criterion)
                    .beforeBand(originalRaw)
                    .afterBand(Math.min(originalRaw, maxAllowed))
                    .capCode(capCode)
                    .reasonEn(reasonEn)
                    .reasonVn(reasonVn)
                    .build());
        }
    }

    private CriterionAssessmentDto buildCriterionDto(
            IeltsCriterion criterion,
            RawCriterionBlock raw,
            int rawBand,
            int finalBand) {
        return CriterionAssessmentDto.builder()
                .criterion(criterion)
                .nameEn(criterion.getNameEn())
                .nameVn(criterion.getNameVn())
                .rawBand(rawBand)
                .band(finalBand)
                .evidenceQuotes(raw != null && raw.getEvidenceQuotes() != null ? raw.getEvidenceQuotes() : List.of())
                .checklist(raw != null && raw.getChecklist() != null ? raw.getChecklist() : new LinkedHashMap<>())
                .negativeCapsTriggered(raw != null && raw.getNegativeCapsTriggered() != null ? raw.getNegativeCapsTriggered() : List.of())
                .strengths(raw != null && raw.getStrengths() != null ? raw.getStrengths() : List.of())
                .weaknesses(raw != null && raw.getWeaknesses() != null ? raw.getWeaknesses() : List.of())
                .nextBandAdvice(raw != null ? StringUtils.defaultString(raw.getNextBandAdvice()).trim() : "")
                .build();
    }

    private List<InlineIssueDto> mergeInlineIssues(
            String essayText,
            List<RawInlineIssue> rawIssues,
            IeltsNlpDossierDto dossier) {
        List<InlineIssueDto> merged = new ArrayList<>();
        String safeText = StringUtils.defaultString(essayText);

        if (rawIssues != null) {
            int seq = 1;
            for (RawInlineIssue item : rawIssues) {
                if (item == null || StringUtils.isBlank(item.getOriginal())) {
                    continue;
                }
                int[] span = locateSpan(safeText, item.getOriginal(), merged);
                merged.add(InlineIssueDto.builder()
                        .id("ai-" + seq++)
                        .source("AI")
                        .type(normalizeIssueType(item.getType()))
                        .criterion(parseCriterion(item.getCriterion(), item.getType()))
                        .severity("MINOR".equalsIgnoreCase(item.getSeverity()) ? "MINOR" : "MAJOR")
                        .offset(span[0])
                        .length(span[1])
                        .original(item.getOriginal().trim())
                        .suggestion(StringUtils.trimToNull(item.getSuggestion()))
                        .explanation(StringUtils.defaultString(item.getExplanation()).trim())
                        .build());
            }
        }

        if (dossier != null && dossier.getLanguageToolIssues() != null) {
            int seq = 1;
            for (NlpRuleIssue lt : dossier.getLanguageToolIssues()) {
                if (lt == null || lt.getLength() <= 0) {
                    continue;
                }
                if (overlapsAny(lt.getOffset(), lt.getLength(), merged)) {
                    continue;
                }
                String ltType = normalizeIssueType(lt.getType());
                merged.add(InlineIssueDto.builder()
                        .id("lt-" + seq++)
                        .source("LANGUAGETOOL")
                        .type(ltType)
                        .criterion(parseCriterion(null, ltType))
                        .severity(StringUtils.defaultIfBlank(lt.getSeverity(), "MAJOR"))
                        .offset(lt.getOffset())
                        .length(lt.getLength())
                        .original(lt.getOriginal())
                        .suggestion(lt.getSuggestion())
                        .explanation(lt.getExplanation())
                        .build());
            }
        }

        merged.sort(Comparator.comparingInt(InlineIssueDto::getOffset)
                .thenComparingInt(InlineIssueDto::getLength));
        return merged;
    }

    private int[] locateSpan(String essayText, String needleRaw, List<InlineIssueDto> existing) {
        if (essayText.isEmpty() || StringUtils.isBlank(needleRaw)) {
            return new int[]{0, 0};
        }
        String needle = needleRaw.trim();
        int idx = findNonOverlapping(essayText, needle, existing, false);
        if (idx < 0) {
            idx = findNonOverlapping(essayText, needle, existing, true);
        }
        if (idx >= 0) {
            return new int[]{idx, Math.min(needle.length(), essayText.length() - idx)};
        }
        return new int[]{0, 0};
    }

    private int findNonOverlapping(String haystack, String needle, List<InlineIssueDto> existing, boolean ignoreCase) {
        String source = ignoreCase ? haystack.toLowerCase(Locale.ROOT) : haystack;
        String target = ignoreCase ? needle.toLowerCase(Locale.ROOT) : needle;
        int from = 0;
        int first = -1;
        while (from <= source.length() - target.length()) {
            int found = source.indexOf(target, from);
            if (found < 0) break;
            if (first < 0) first = found;
            if (!overlapsAny(found, target.length(), existing)) {
                return found;
            }
            from = found + 1;
        }
        return first;
    }

    private boolean overlapsAny(int offset, int length, List<InlineIssueDto> existing) {
        int end = offset + Math.max(1, length);
        for (InlineIssueDto item : existing) {
            if (item.getLength() <= 0) continue;
            int eStart = item.getOffset();
            int eEnd = eStart + item.getLength();
            if (offset < eEnd && eStart < end) {
                return true;
            }
        }
        return false;
    }

    private List<UpgradedSentenceDto> mapUpgradedSentences(List<RawUpgradedSentence> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<UpgradedSentenceDto> list = new ArrayList<>();
        for (RawUpgradedSentence item : raw) {
            if (item == null || StringUtils.isBlank(item.getUpgraded())) continue;
            list.add(UpgradedSentenceDto.builder()
                    .original(StringUtils.defaultString(item.getOriginal()).trim())
                    .upgraded(item.getUpgraded().trim())
                    .targetBand(StringUtils.defaultIfBlank(item.getTargetBand(), "Band 8.0"))
                    .criterionFocus(parseCriterion(item.getCriterionFocus(), "GRAMMAR"))
                    .explanation(StringUtils.defaultString(item.getExplanation()).trim())
                    .build());
        }
        return list;
    }

    private static int clampBand(Integer rawBand) {
        if (rawBand == null) return 0;
        return Math.max(0, Math.min(9, rawBand));
    }

    private static Map<String, Boolean> checklistOf(RawCriterionBlock block) {
        return block != null && block.getChecklist() != null ? block.getChecklist() : Map.of();
    }

    private static boolean isTrue(Map<String, Boolean> map, String key) {
        return Boolean.TRUE.equals(map.get(key));
    }

    private static boolean isFalse(Map<String, Boolean> map, String key) {
        return Boolean.FALSE.equals(map.get(key));
    }

    private static int countCoveredBullets(Map<String, Boolean> checklist) {
        if (checklist.isEmpty()) {
            return 3;
        }
        boolean hasBulletFlags = checklist.containsKey("bullet1Covered")
                || checklist.containsKey("bullet2Covered")
                || checklist.containsKey("bullet3Covered");
        if (!hasBulletFlags) {
            return 3;
        }
        int count = 0;
        if (isTrue(checklist, "bullet1Covered")) count++;
        if (isTrue(checklist, "bullet2Covered")) count++;
        if (isTrue(checklist, "bullet3Covered")) count++;
        return count;
    }

    private static String normalizeIssueType(String type) {
        if (StringUtils.isBlank(type)) return "GRAMMAR";
        String upper = type.trim().toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "GRAMMAR", "SPELLING", "WORD_CHOICE", "PUNCTUATION", "COHESION", "TASK_DATA", "TONE" -> upper;
            case "STYLE" -> "WORD_CHOICE";
            default -> "GRAMMAR";
        };
    }

    private static IeltsCriterion parseCriterion(String rawCriterion, String issueType) {
        if (StringUtils.isNotBlank(rawCriterion)) {
            try {
                return IeltsCriterion.valueOf(rawCriterion.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
            }
        }
        String norm = normalizeIssueType(issueType);
        return switch (norm) {
            case "SPELLING", "WORD_CHOICE" -> IeltsCriterion.LR;
            case "COHESION" -> IeltsCriterion.CC;
            case "TASK_DATA", "TONE" -> IeltsCriterion.TA_TR;
            default -> IeltsCriterion.GRA;
        };
    }
}
