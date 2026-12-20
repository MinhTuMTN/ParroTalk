package com.parrotalk.backend.listening;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.constant.listening.ListeningTranscriptStatus;
import com.parrotalk.backend.dto.listening.ListeningPartDto;
import com.parrotalk.backend.entity.ListeningTest;
import com.parrotalk.backend.repository.ListeningTestRepository;
import com.parrotalk.backend.service.listening.ListeningTranscriptionResultHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ListeningTranscriptionResultHandlerTest {

    @Mock
    private ListeningTestRepository listeningTestRepository;

    private final ObjectMapper jackson2 = new ObjectMapper();
    private final tools.jackson.databind.ObjectMapper jackson3 = new tools.jackson.databind.ObjectMapper();

    @Test
    void singleCombinedDistributesSegmentsAcrossPartsByTimeRange() throws Exception {
        ListeningTranscriptionResultHandler handler =
                new ListeningTranscriptionResultHandler(listeningTestRepository, jackson2);

        UUID testId = UUID.randomUUID();
        List<ListeningPartDto> parts = List.of(
                ListeningPartDto.builder()
                        .partNumber(1)
                        .title("Part 1")
                        .audioStartSec(0.0)
                        .audioEndSec(60.0)
                        .build(),
                ListeningPartDto.builder()
                        .partNumber(2)
                        .title("Part 2")
                        .audioStartSec(60.0)
                        .audioEndSec(120.0)
                        .build()
        );

        ListeningTest test = ListeningTest.builder()
                .id(testId)
                .title("Combined Test")
                .audioMode(ListeningAudioMode.SINGLE_COMBINED)
                .transcriptStatus(ListeningTranscriptStatus.PROCESSING)
                .partsJson(jackson2.writeValueAsString(parts))
                .build();

        when(listeningTestRepository.findById(testId)).thenReturn(Optional.of(test));
        when(listeningTestRepository.save(any(ListeningTest.class))).thenAnswer(inv -> inv.getArgument(0));

        String payload = """
                {
                  "listeningTestId": "%s",
                  "status": "COMPLETED",
                  "duration": 120,
                  "result": {
                    "segments": [
                      {"start": 10.0, "end": 14.0, "text": "Welcome to part one."},
                      {"start": 75.5, "end": 80.0, "text": "Now turn to part two."}
                    ]
                  }
                }
                """.formatted(testId);
        JsonNode node = jackson3.readTree(payload);

        handler.process(node);

        List<ListeningPartDto> savedParts = jackson2.readValue(
                test.getPartsJson(), new TypeReference<>() {});
        assertEquals(ListeningTranscriptStatus.READY, test.getTranscriptStatus());
        assertEquals(120, test.getAudioDurationSeconds());
        assertEquals(1, savedParts.get(0).getTranscriptSegments().size());
        assertEquals("p1-asr-1", savedParts.get(0).getTranscriptSegments().get(0).getId());
        assertEquals("Welcome to part one.", savedParts.get(0).getTranscriptSegments().get(0).getText());
        assertEquals(1, savedParts.get(1).getTranscriptSegments().size());
        assertEquals("p2-asr-1", savedParts.get(1).getTranscriptSegments().get(0).getId());
        assertEquals("Now turn to part two.", savedParts.get(1).getTranscriptSegments().get(0).getText());
    }

    @Test
    void perPartRemainsProcessingUntilAllAudioPartsTranscribed() throws Exception {
        ListeningTranscriptionResultHandler handler =
                new ListeningTranscriptionResultHandler(listeningTestRepository, jackson2);

        UUID testId = UUID.randomUUID();
        List<ListeningPartDto> parts = List.of(
                ListeningPartDto.builder()
                        .partNumber(1)
                        .title("Part 1")
                        .audioUrl("https://cdn.example.com/p1.mp3")
                        .build(),
                ListeningPartDto.builder()
                        .partNumber(2)
                        .title("Part 2")
                        .audioUrl("https://cdn.example.com/p2.mp3")
                        .build()
        );

        ListeningTest test = ListeningTest.builder()
                .id(testId)
                .title("Per Part Test")
                .audioMode(ListeningAudioMode.PER_PART)
                .transcriptStatus(ListeningTranscriptStatus.PROCESSING)
                .partsJson(jackson2.writeValueAsString(parts))
                .build();

        when(listeningTestRepository.findById(testId)).thenReturn(Optional.of(test));
        when(listeningTestRepository.save(any(ListeningTest.class))).thenAnswer(inv -> inv.getArgument(0));

        JsonNode p1Payload = jackson3.readTree("""
                {
                  "listeningTestId": "%s",
                  "partNumber": 1,
                  "status": "COMPLETED",
                  "duration": 50,
                  "result": {
                    "segments": [
                      {"start": 0.0, "end": 5.0, "text": "Part one line."}
                    ]
                  }
                }
                """.formatted(testId));

        handler.process(p1Payload);

        assertEquals(ListeningTranscriptStatus.PROCESSING, test.getTranscriptStatus());
        List<ListeningPartDto> afterP1 = jackson2.readValue(
                test.getPartsJson(), new TypeReference<>() {});
        assertEquals(1, afterP1.get(0).getTranscriptSegments().size());
        assertEquals(0, afterP1.get(1).getTranscriptSegments().size());

        JsonNode p2Payload = jackson3.readTree("""
                {
                  "listeningTestId": "%s",
                  "partNumber": 2,
                  "status": "COMPLETED",
                  "duration": 70,
                  "result": {
                    "segments": [
                      {"start": 1.0, "end": 6.0, "text": "Part two line."}
                    ]
                  }
                }
                """.formatted(testId));

        handler.process(p2Payload);

        assertEquals(ListeningTranscriptStatus.READY, test.getTranscriptStatus());
        assertEquals(120, test.getAudioDurationSeconds());
    }
}
