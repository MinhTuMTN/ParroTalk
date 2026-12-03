package com.parrotalk.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.dto.lookup.CrawlResponse;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class VocabCrawlerHttpClientTest {

    @Test
    void crawlWordParsesCrawlerJsonPayloadIntoJackson2JsonNode() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            server.createContext("/api/v1/crawl", exchange -> {
                String body = """
                        {
                          "word": "ubiquitous",
                          "status": "SUCCESS",
                          "dataSource": "OXFORD_MW_HYBRID",
                          "error": null,
                          "payload": {
                            "word": "ubiquitous",
                            "pronunciations": [
                              {"accent": "US", "ipa": "/juːˈbɪk.wɪ.təs/", "audioUrl": "https://audio.example.com/us.mp3"}
                            ],
                            "wordForms": [
                              {"word": "ubiquitousness", "partOfSpeech": "noun"}
                            ],
                            "senses": [
                              {
                                "partOfSpeech": "adjective",
                                "cefrLevel": "C1",
                                "definitionEn": "present, appearing, or found everywhere"
                              }
                            ]
                          }
                        }
                        """;
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            server.start();

            VocabCrawlerHttpClient client = new VocabCrawlerHttpClient(new ObjectMapper());
            ReflectionTestUtils.setField(client, "baseUrl", "http://127.0.0.1:" + server.getAddress().getPort());
            ReflectionTestUtils.setField(client, "timeoutSeconds", 5);
            client.init();

            CrawlResponse response = client.crawlWord("ubiquitous");

            assertThat(response.word()).isEqualTo("ubiquitous");
            assertThat(response.isSuccess()).isTrue();
            assertThat(response.dataSource()).isEqualTo("OXFORD_MW_HYBRID");
            assertThat(response.payload()).isNotNull();
            assertThat(response.payload().path("senses").size()).isEqualTo(1);
            assertThat(response.payload().path("wordForms").get(0).path("word").asText())
                    .isEqualTo("ubiquitousness");
        } finally {
            server.stop(0);
        }
    }
}
