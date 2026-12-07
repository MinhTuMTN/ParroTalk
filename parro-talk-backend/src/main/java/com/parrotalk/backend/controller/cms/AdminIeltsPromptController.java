package com.parrotalk.backend.controller.cms;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.dto.ApiResponse;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.ielts.IeltsChartUploadResponseDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptCreateRequest;
import com.parrotalk.backend.dto.ielts.IeltsPromptDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptUpdateRequest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.ielts.service.AdminIeltsPromptService;
import com.parrotalk.backend.ielts.service.IeltsWritingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/ielts-writing/prompts")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")
public class AdminIeltsPromptController {

    private final AdminIeltsPromptService adminPromptService;
    private final IeltsWritingService ieltsWritingService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<IeltsPromptDto>>> listPrompts(
            @RequestParam(required = false) IeltsModule module,
            @RequestParam(required = false) IeltsTaskType taskType,
            @RequestParam(required = false) IeltsQuestionType questionType,
            @RequestParam(required = false) Boolean published,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        PageResponse<IeltsPromptDto> result = adminPromptService.listPrompts(
                module, taskType, questionType, published, search, page, size);
        return ResponseEntity.ok(ApiResponse.<PageResponse<IeltsPromptDto>>builder()
                .code(1000)
                .result(result)
                .build());
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<IeltsPromptDto>> getPrompt(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.<IeltsPromptDto>builder()
                .code(1000)
                .result(adminPromptService.getPrompt(id))
                .build());
    }

    @PostMapping
    public ResponseEntity<ApiResponse<IeltsPromptDto>> createPrompt(
            @Valid @RequestBody IeltsPromptCreateRequest request) {
        return ResponseEntity.ok(ApiResponse.<IeltsPromptDto>builder()
                .code(1000)
                .result(adminPromptService.createPrompt(request))
                .build());
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<IeltsPromptDto>> updatePrompt(
            @PathVariable UUID id,
            @Valid @RequestBody IeltsPromptUpdateRequest request) {
        return ResponseEntity.ok(ApiResponse.<IeltsPromptDto>builder()
                .code(1000)
                .result(adminPromptService.updatePrompt(id, request))
                .build());
    }

    @PatchMapping("/{id}/publish")
    public ResponseEntity<ApiResponse<IeltsPromptDto>> togglePublish(
            @PathVariable UUID id,
            @RequestBody Map<String, Boolean> body) {
        boolean published = Boolean.TRUE.equals(body.get("published"));
        return ResponseEntity.ok(ApiResponse.<IeltsPromptDto>builder()
                .code(1000)
                .result(adminPromptService.setPublished(id, published))
                .build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deletePrompt(@PathVariable UUID id) {
        adminPromptService.deletePrompt(id);
        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .code(1000)
                .message("Deleted IELTS writing prompt.")
                .build());
    }

    @PostMapping(value = "/upload-chart", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<IeltsChartUploadResponseDto>> uploadChart(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "promptText", required = false) String promptText) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        User user = auth != null && auth.getPrincipal() instanceof User u ? u : null;
        return ResponseEntity.ok(ApiResponse.<IeltsChartUploadResponseDto>builder()
                .code(1000)
                .result(ieltsWritingService.uploadAndExtractChart(file, promptText, user))
                .build());
    }
}
