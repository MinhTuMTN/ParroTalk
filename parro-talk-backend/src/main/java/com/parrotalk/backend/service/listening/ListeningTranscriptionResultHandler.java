package com.parrotalk.backend.service.listening;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.CacheNames;
import com.parrotalk.backend.constant.listening.ListeningTranscriptStatus;
import com.parrotalk.backend.dto.listening.ListeningPartDto;
import com.parrotalk.backend.dto.listening.ListeningTranscriptSegmentDto;
import com.parrotalk.backend.entity.ListeningTest;
import com.parrotalk.backend.repository.ListeningTestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Handles async transcription results from {@code parro-talk-audio-service} for IELTS Listening tests.
 * Uses Jackson 3 {@link JsonNode} to match {@code AudioResultConsumer}.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ListeningTranscriptionResultHandler {

    private final ListeningTestRepository listeningTestRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheNames.LISTENING_MY_TESTS_CACHE, allEntries = true),
            @CacheEvict(value = CacheNames.LISTENING_PUBLIC_TESTS_CACHE, allEntries = true)
    })
    public void process(JsonNode node) {
        try {
            String testIdRaw = node.has("listeningTestId")
                    ? node.get("listeningTestId").asString()
                    : node.get("lessonId").asString();
            UUID testId = UUID.fromString(testIdRaw);
            ListeningTest test = listeningTestRepository.findById(testId).orElse(null);
            if (test == null) {
                log.warn("Received Listening transcription result for unknown test {}", testId);
                return;
            }

            String status = node.has("status") ? node.get("status").asString() : "";
            if ("PROGRESS".equalsIgnoreCase(status)) {
                test.setTranscriptStatus(ListeningTranscriptStatus.PROCESSING);
                listeningTestRepository.save(test);
                return;
            }
            if ("FAILED".equalsIgnoreCase(status)) {
                test.setTranscriptStatus(ListeningTranscriptStatus.FAILED);
                listeningTestRepository.save(test);
                return;
            }

            JsonNode resultNode = node.get("result");
            if (resultNode == null || !resultNode.has("segments")) {
                return;
            }

            Integer partNumber = node.has("partNumber") && !node.get("partNumber").isNull()
                    ? node.get("partNumber").asInt()
                    : null;

            List<ListeningPartDto> parts = objectMapper.readValue(
                    test.getPartsJson(), new TypeReference<>() {});
            if (parts.isEmpty()) {
                return;
            }

            if (partNumber != null) {
                List<ListeningTranscriptSegmentDto> segments = new ArrayList<>();
                int idx = 1;
                for (JsonNode seg : resultNode.get("segments")) {
                    String text = seg.has("text") ? seg.get("text").asString().trim() : "";
                    if (text.isEmpty()) continue;
                    double start = seg.has("start") ? seg.get("start").asDouble() : 0.0;
                    double end = seg.has("end") ? seg.get("end").asDouble() : start;
                    segments.add(ListeningTranscriptSegmentDto.builder()
                            .id("p" + partNumber + "-asr-" + idx)
                            .text(text)
                            .startTime(start)
                            .endTime(end)
                            .build());
                    idx++;
                }

                ListeningPartDto target = parts.stream()
                        .filter(p -> p.getPartNumber() == partNumber)
                        .findFirst()
                        .orElse(parts.get(0));
                target.setTranscriptSegments(segments);

                if (node.has("duration")) {
                    int dur = Math.max(0, node.get("duration").asInt());
                    target.setDurationSeconds(dur);
                    int totalDur = parts.stream()
                            .mapToInt(p -> p.getDurationSeconds() != null ? p.getDurationSeconds() : 0)
                            .sum();
                    if (totalDur > 0) {
                        test.setAudioDurationSeconds(totalDur);
                    }
                }

                List<ListeningPartDto> audioParts = parts.stream()
                        .filter(p -> p.getAudioUrl() != null && !p.getAudioUrl().isBlank())
                        .toList();
                List<ListeningPartDto> requiredParts = audioParts.isEmpty() ? parts : audioParts;
                boolean allReady = requiredParts.stream()
                        .allMatch(p -> p.getTranscriptSegments() != null && !p.getTranscriptSegments().isEmpty());

                test.setPartsJson(objectMapper.writeValueAsString(parts));
                test.setTranscriptStatus(allReady
                        ? ListeningTranscriptStatus.READY
                        : ListeningTranscriptStatus.PROCESSING);
                listeningTestRepository.save(test);
                log.info("Saved {} transcript segments for Listening test {} (part={}, status={})",
                        segments.size(), testId, partNumber, test.getTranscriptStatus());
            } else {
                boolean hasPartRanges = parts.size() > 1 && parts.stream()
                        .anyMatch(p -> p.getAudioStartSec() != null || p.getAudioEndSec() != null);
                int totalSaved = 0;

                if (hasPartRanges) {
                    for (ListeningPartDto p : parts) {
                        p.setTranscriptSegments(new ArrayList<>());
                    }
                    for (JsonNode seg : resultNode.get("segments")) {
                        String text = seg.has("text") ? seg.get("text").asString().trim() : "";
                        if (text.isEmpty()) continue;
                        double start = seg.has("start") ? seg.get("start").asDouble() : 0.0;
                        double end = seg.has("end") ? seg.get("end").asDouble() : start;

                        ListeningPartDto bucket = parts.stream()
                                .filter(p -> (p.getAudioStartSec() == null || start >= p.getAudioStartSec())
                                        && (p.getAudioEndSec() == null || start < p.getAudioEndSec()))
                                .findFirst()
                                .orElseGet(() -> parts.stream()
                                        .filter(p -> p.getAudioStartSec() != null && p.getAudioStartSec() <= start)
                                        .reduce((first, second) -> second)
                                        .orElse(parts.get(0)));

                        List<ListeningTranscriptSegmentDto> bucketList = bucket.getTranscriptSegments();
                        int nextIdx = bucketList.size() + 1;
                        bucketList.add(ListeningTranscriptSegmentDto.builder()
                                .id("p" + bucket.getPartNumber() + "-asr-" + nextIdx)
                                .text(text)
                                .startTime(start)
                                .endTime(end)
                                .build());
                        totalSaved++;
                    }
                } else {
                    List<ListeningTranscriptSegmentDto> segments = new ArrayList<>();
                    int idx = 1;
                    for (JsonNode seg : resultNode.get("segments")) {
                        String text = seg.has("text") ? seg.get("text").asString().trim() : "";
                        if (text.isEmpty()) continue;
                        double start = seg.has("start") ? seg.get("start").asDouble() : 0.0;
                        double end = seg.has("end") ? seg.get("end").asDouble() : start;
                        segments.add(ListeningTranscriptSegmentDto.builder()
                                .id("p1-asr-" + idx)
                                .text(text)
                                .startTime(start)
                                .endTime(end)
                                .build());
                        idx++;
                    }
                    parts.get(0).setTranscriptSegments(segments);
                    totalSaved = segments.size();
                }

                if (node.has("duration")) {
                    int dur = Math.max(0, node.get("duration").asInt());
                    test.setAudioDurationSeconds(dur);
                    if (parts.size() == 1) {
                        parts.get(0).setDurationSeconds(dur);
                    }
                }

                test.setPartsJson(objectMapper.writeValueAsString(parts));
                test.setTranscriptStatus(ListeningTranscriptStatus.READY);
                listeningTestRepository.save(test);
                log.info("Saved {} transcript segments for Listening test {} (part=null, multiPart={})",
                        totalSaved, testId, hasPartRanges);
            }
        } catch (Exception e) {
            log.error("Failed to process Listening transcription result", e);
        }
    }
}
