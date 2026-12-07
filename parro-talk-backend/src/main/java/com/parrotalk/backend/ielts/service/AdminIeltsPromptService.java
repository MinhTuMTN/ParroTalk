package com.parrotalk.backend.ielts.service;

import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPromptSource;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.ielts.IeltsPromptCreateRequest;
import com.parrotalk.backend.dto.ielts.IeltsPromptDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptUpdateRequest;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.repository.IeltsWritingPromptRepository;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminIeltsPromptService {

    private final IeltsWritingPromptRepository promptRepository;
    private final IeltsWritingPersistenceService persistenceService;

    @Transactional(readOnly = true)
    public PageResponse<IeltsPromptDto> listPrompts(
            @Nullable IeltsModule module,
            @Nullable IeltsTaskType taskType,
            @Nullable IeltsQuestionType questionType,
            @Nullable Boolean published,
            @Nullable String search,
            int page,
            int size) {
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 50));
        String pattern = IeltsWritingPersistenceService.buildLikePattern(search);
        Page<IeltsWritingPrompt> result = promptRepository.findAdminPrompts(
                module, taskType, questionType, published, pattern, pageable);
        return PageResponse.<IeltsPromptDto>builder()
                .content(result.getContent().stream().map(persistenceService::toPromptDto).toList())
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .build();
    }

    @Transactional(readOnly = true)
    public IeltsPromptDto getPrompt(UUID id) {
        return persistenceService.toPromptDto(findPromptOrThrow(id));
    }

    @Transactional
    public IeltsPromptDto createPrompt(IeltsPromptCreateRequest request) {
        IeltsWritingPersistenceService.validatePromptTypeCombination(
                request.getModule(), request.getTaskType(), request.getQuestionType());
        String slug = StringUtils.trimToNull(request.getSlug());
        if (slug == null) {
            slug = "curated-" + UUID.randomUUID().toString().substring(0, 8);
        }
        IeltsWritingPrompt entity = IeltsWritingPrompt.builder()
                .slug(slug)
                .module(request.getModule())
                .taskType(request.getTaskType())
                .questionType(request.getQuestionType())
                .title(request.getTitle().trim())
                .topic(StringUtils.defaultIfBlank(request.getTopic(), "General").trim())
                .promptText(request.getPromptText().trim())
                .bulletPointsJson(persistenceService.writeJsonNullable(request.getBulletPoints()))
                .expectedTone(StringUtils.trimToNull(request.getExpectedTone()))
                .imageUrl(StringUtils.trimToNull(request.getImageUrl()))
                .chartConfigJson(StringUtils.trimToNull(request.getChartConfigJson()))
                .visualDataSpecJson(persistenceService.writeJsonNullable(request.getVisualDataSpec()))
                .minWords(request.getTaskType().getMinWords())
                .recommendedMinutes(request.getTaskType().getRecommendedMinutes())
                .source(IeltsPromptSource.CURATED)
                .isPublished(request.getIsPublished() != null ? request.getIsPublished() : Boolean.TRUE)
                .difficultyBand(StringUtils.trimToNull(request.getDifficultyBand()))
                .build();
        return persistenceService.toPromptDto(promptRepository.save(entity));
    }

    @Transactional
    public IeltsPromptDto updatePrompt(UUID id, IeltsPromptUpdateRequest request) {
        IeltsWritingPrompt entity = findPromptOrThrow(id);
        IeltsModule targetModule = request.getModule() != null ? request.getModule() : entity.getModule();
        IeltsTaskType targetTask = request.getTaskType() != null ? request.getTaskType() : entity.getTaskType();
        IeltsQuestionType targetQuestion = request.getQuestionType() != null ? request.getQuestionType() : entity.getQuestionType();
        IeltsWritingPersistenceService.validatePromptTypeCombination(targetModule, targetTask, targetQuestion);

        entity.setModule(targetModule);
        entity.setTaskType(targetTask);
        entity.setQuestionType(targetQuestion);
        entity.setMinWords(targetTask.getMinWords());
        entity.setRecommendedMinutes(targetTask.getRecommendedMinutes());
        if (StringUtils.isNotBlank(request.getTitle())) entity.setTitle(request.getTitle().trim());
        if (StringUtils.isNotBlank(request.getTopic())) entity.setTopic(request.getTopic().trim());
        if (StringUtils.isNotBlank(request.getPromptText())) entity.setPromptText(request.getPromptText().trim());
        entity.setBulletPointsJson(persistenceService.writeJsonNullable(request.getBulletPoints()));
        entity.setExpectedTone(StringUtils.trimToNull(request.getExpectedTone()));
        entity.setImageUrl(StringUtils.trimToNull(request.getImageUrl()));
        entity.setChartConfigJson(StringUtils.trimToNull(request.getChartConfigJson()));
        entity.setVisualDataSpecJson(persistenceService.writeJsonNullable(request.getVisualDataSpec()));
        entity.setDifficultyBand(StringUtils.trimToNull(request.getDifficultyBand()));
        entity.setCoachingCacheJson(null);
        if (request.getIsPublished() != null) entity.setIsPublished(request.getIsPublished());
        return persistenceService.toPromptDto(promptRepository.save(entity));
    }

    @Transactional
    public IeltsPromptDto setPublished(UUID id, boolean published) {
        IeltsWritingPrompt entity = findPromptOrThrow(id);
        entity.setIsPublished(published);
        return persistenceService.toPromptDto(promptRepository.save(entity));
    }

    @Transactional
    public void deletePrompt(UUID id) {
        IeltsWritingPrompt entity = findPromptOrThrow(id);
        promptRepository.delete(entity);
    }

    private IeltsWritingPrompt findPromptOrThrow(UUID id) {
        return promptRepository.findById(id)
                .orElseThrow(() -> new ParroTalkException(
                        ErrorCode.IELTS_PROMPT_NOT_FOUND.getMessage(),
                        ErrorCode.IELTS_PROMPT_NOT_FOUND.name(),
                        ErrorCode.IELTS_PROMPT_NOT_FOUND.getHttpStatus()));
    }
}
