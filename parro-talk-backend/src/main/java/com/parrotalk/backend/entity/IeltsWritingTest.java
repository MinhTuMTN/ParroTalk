package com.parrotalk.backend.entity;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPracticeMode;
import com.parrotalk.backend.constant.ielts.IeltsTestMode;
import com.parrotalk.backend.constant.ielts.IeltsTestStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "ielts_writing_tests", indexes = {
        @Index(name = "idx_ielts_tests_user_created", columnList = "user_id, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE ielts_writing_tests SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class IeltsWritingTest extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "module", nullable = false, length = 20)
    private IeltsModule module;

    @Enumerated(EnumType.STRING)
    @Column(name = "test_mode", nullable = false, length = 20)
    private IeltsTestMode testMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "practice_mode", nullable = false, length = 20)
    private IeltsPracticeMode practiceMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    @Builder.Default
    private IeltsTestStatus status = IeltsTestStatus.IN_PROGRESS;

    @Column(name = "time_limit_seconds")
    private Integer timeLimitSeconds;

    @Column(name = "elapsed_seconds", nullable = false)
    @Builder.Default
    private Integer elapsedSeconds = 0;

    @Column(name = "task1_band")
    private Double task1Band;

    @Column(name = "task2_band")
    private Double task2Band;

    @Column(name = "overall_writing_band")
    private Double overallWritingBand;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;
}
