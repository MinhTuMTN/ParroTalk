package com.parrotalk.backend.dto.ai;

/**
 * Result wrapper returned by {@code AiCoreClient} containing both the validated response payload
 * and the formatted provider/model identifier used for the call.
 *
 * @param data          validated response payload
 * @param providerModel provider and model identifier (e.g. {@code groq:openai/gpt-oss-120b})
 * @param <R>           payload type
 * @author MinhTuMTN
 */
public record AiCallResult<R>(R data, String providerModel) {}
