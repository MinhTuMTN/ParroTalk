package com.parrotalk.backend.ielts.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.ai.AiFeature;
import com.parrotalk.backend.ai.AiUsageRecorder;
import com.parrotalk.backend.config.IeltsWritingProperties;
import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto;
import com.parrotalk.backend.dto.ielts.IeltsVisualDataSpecDto;
import com.parrotalk.backend.dto.ielts.RawIeltsGradingPayload;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AnthropicIeltsClientTest {

    @Test
    void gradeEssaySendsPromptCacheToolChoiceAndRecordsUsage() {
        IeltsWritingProperties props = new IeltsWritingProperties();
        props.getAnthropic().setApiKeys("sk-ant-test-key-123456");
        props.getAnthropic().setModel("claude-haiku-4-5");
        props.getAnthropic().setPromptCachingEnabled(true);

        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.anthropic.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AiUsageRecorder usageRecorder = mock(AiUsageRecorder.class);

        AnthropicIeltsClient client = new AnthropicIeltsClient(
                props, new ObjectMapper(), builder.build(), usageRecorder, null);

        String anthropicJson = """
                {
                  "id": "msg_1",
                  "type": "message",
                  "usage": {
                    "input_tokens": 900,
                    "cache_creation_input_tokens": 0,
                    "cache_read_input_tokens": 1200,
                    "output_tokens": 450
                  },
                  "content": [
                    {
                      "type": "tool_use",
                      "id": "toolu_1",
                      "name": "submit_ielts_assessment",
                      "input": {
                        "taTr": { "rawBand": 7, "evidenceQuotes": ["quote"], "checklist": { "hasClearOverview": true } },
                        "cc": { "rawBand": 7, "evidenceQuotes": ["quote"], "checklist": { "logicalParagraphing": true } },
                        "lr": { "rawBand": 7, "evidenceQuotes": ["quote"], "checklist": { "spellingErrorsImpedeMeaning": false } },
                        "gra": { "rawBand": 7, "evidenceQuotes": ["quote"], "checklist": { "majoritySentencesErrorFree": true } },
                        "inlineIssues": [],
                        "upgradedSentences": [],
                        "overallSummary": "Solid Band 7 academic essay."
                      }
                    }
                  ]
                }
                """;

        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-api-key", "sk-ant-test-key-123456"))
                .andExpect(header("anthropic-version", "2023-06-01"))
                .andExpect(jsonPath("$.model").value("claude-haiku-4-5"))
                .andExpect(jsonPath("$.system[0].cache_control.type").value("ephemeral"))
                .andExpect(jsonPath("$.tools[0].cache_control.type").value("ephemeral"))
                .andExpect(jsonPath("$.tool_choice.name").value("submit_ielts_assessment"))
                .andRespond(withSuccess(anthropicJson, MediaType.APPLICATION_JSON));

        IeltsWritingPrompt prompt = IeltsWritingPrompt.builder()
                .module(IeltsModule.ACADEMIC)
                .taskType(IeltsTaskType.TASK_2)
                .questionType(IeltsQuestionType.OPINION)
                .title("Test Essay")
                .topic("Education")
                .promptText("Prompt text")
                .minWords(250)
                .build();

        AiCallResult<RawIeltsGradingPayload> res = client.gradeEssay(
                prompt,
                "Candidate essay paragraph.",
                null,
                IeltsNlpDossierDto.builder().netWordCount(260).rawWordCount(260).build(),
                "vi");

        assertEquals("anthropic:claude-haiku-4-5", res.providerModel());
        assertEquals(7, res.data().getTaTr().getRawBand());
        assertEquals("Solid Band 7 academic essay.", res.data().getOverallSummary());
        verify(usageRecorder).record(
                any(),
                eq("anthropic"),
                eq("claude-haiku-4-5"),
                eq(AiFeature.IELTS_WRITING_GRADING),
                eq(2100),
                eq(450),
                eq("OK"));
        server.verify();
    }

    @Test
    void rotatesKeyOnHttp429AndExtractsVisionVisualDataSpec() {
        IeltsWritingProperties props = new IeltsWritingProperties();
        props.getAnthropic().setApiKeys("sk-ant-key-A, sk-ant-key-B");
        props.getAnthropic().setVisionModel("claude-haiku-4-5");

        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.anthropic.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        AnthropicIeltsClient client = new AnthropicIeltsClient(
                props, new ObjectMapper(), builder.build(), null, null);

        String visionJson = """
                {
                  "id": "msg_v1",
                  "usage": { "input_tokens": 500, "output_tokens": 200 },
                  "content": [
                    {
                      "type": "tool_use",
                      "name": "submit_visual_data_spec",
                      "input": {
                        "chartType": "LINE_GRAPH",
                        "title": "Urban Share",
                        "units": "%",
                        "timePeriod": "2000-2020",
                        "categories": ["2000", "2020"],
                        "keyNumbers": [
                          { "label": "City A", "value": "64%", "unit": "%", "period": "2020" }
                        ],
                        "overviewTrends": ["Upward trend"],
                        "keyFeatures": ["Peak at 64%"],
                        "notableComparisons": ["Higher than City B"]
                      }
                    }
                  ]
                }
                """;

        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-api-key", "sk-ant-key-A"))
                .andExpect(jsonPath("$.messages[0].content[0].type").value("image"))
                .andExpect(jsonPath("$.messages[0].content[0].source.media_type").value("image/png"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-api-key", "sk-ant-key-B"))
                .andExpect(jsonPath("$.messages[0].content[0].source.data", containsString("AQID")))
                .andRespond(withSuccess(visionJson, MediaType.APPLICATION_JSON));

        AiCallResult<IeltsVisualDataSpecDto> result = client.extractChartVisualData(
                new byte[]{1, 2, 3}, "image/png", "Compare urban populations.");

        assertNotNull(result.data());
        assertEquals("LINE_GRAPH", result.data().getChartType());
        assertEquals("64%", result.data().getKeyNumbers().get(0).getValue());
        server.verify();
    }
}
