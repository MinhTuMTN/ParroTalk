package com.parrotalk.backend.listener;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.parrotalk.backend.constant.TranslationLanguage;
import com.parrotalk.backend.dto.LessonCompletedEvent;
import com.parrotalk.backend.service.LessonService;
import com.parrotalk.backend.service.LessonStudyNotesService;

import lombok.RequiredArgsConstructor;

/**
 * Listener for lesson completed events.
 * 
 * @author MinhTuMTN
 */
@Component
@RequiredArgsConstructor
public class LessonCompletedListener {

    /** Lesson service */
    private final LessonService lessonService;

    /** Lesson study notes service */
    private final LessonStudyNotesService lessonStudyNotesService;

    /**
     * Handle lesson completed event.
     *
     * @param event Lesson completed event
     */
    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleTranslationLessonAfterCompleted(LessonCompletedEvent event) {
        lessonService.requestAdminTranslationGeneration(event.lessonId());
    }

    /**
     * Trigger AI study notes generation after transcription completes.
     *
     * @param event Lesson completed event
     */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleStudyNotesAfterCompleted(LessonCompletedEvent event) {
        lessonStudyNotesService.triggerAsyncGenerationIfAbsent(
                event.lessonId(),
                TranslationLanguage.VIETNAMESE.getCode());
    }
}
