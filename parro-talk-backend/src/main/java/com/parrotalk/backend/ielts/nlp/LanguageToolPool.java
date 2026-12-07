package com.parrotalk.backend.ielts.nlp;

import com.parrotalk.backend.config.IeltsWritingProperties;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.exception.ParroTalkException;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.languagetool.JLanguageTool;
import org.languagetool.Language;
import org.languagetool.language.BritishEnglish;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded pool of {@link JLanguageTool} instances sharing a single {@link BritishEnglish} language singleton,
 * executed on a tiny dedicated thread pool to protect low-CPU / 3GB RAM VPS environments.
 */
@Component
@Slf4j
public class LanguageToolPool {

    private static final List<String> DISABLED_NOISE_RULES = List.of(
            "WHITESPACE_RULE",
            "EN_QUOTES",
            "DASH_RULE",
            "CURRENCY",
            "PLUS_MINUS"
    );

    private final int maxPoolSize;
    private final int timeoutSeconds;
    private final BlockingQueue<JLanguageTool> pool;
    private final AtomicInteger createdCount = new AtomicInteger(0);
    private final ThreadPoolExecutor executor;
    private volatile Language sharedLanguage;

    public LanguageToolPool(IeltsWritingProperties properties) {
        IeltsWritingProperties.NlpProperties nlp = properties != null && properties.getNlp() != null
                ? properties.getNlp()
                : new IeltsWritingProperties.NlpProperties();
        this.maxPoolSize = Math.max(1, Math.min(2, nlp.getPoolSize()));
        this.timeoutSeconds = Math.max(5, nlp.getTimeoutSeconds());
        this.pool = new ArrayBlockingQueue<>(this.maxPoolSize);

        int threads = Math.max(1, Math.min(2, nlp.getExecutorThreads()));
        int queueCap = Math.max(4, nlp.getExecutorQueueCapacity());
        AtomicInteger threadSeq = new AtomicInteger(1);
        ThreadFactory factory = r -> {
            Thread t = new Thread(r, "ielts-nlp-worker-" + threadSeq.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
        this.executor = new ThreadPoolExecutor(
                threads,
                threads,
                60L,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(queueCap),
                factory,
                new ThreadPoolExecutor.AbortPolicy());
    }

    @FunctionalInterface
    public interface LanguageToolTask<T> {
        T run(JLanguageTool langTool) throws Exception;
    }

    public <T> T execute(LanguageToolTask<T> task) {
        Future<T> future;
        try {
            future = executor.submit(() -> {
                JLanguageTool instance = borrowInstance();
                try {
                    return task.run(instance);
                } finally {
                    returnInstance(instance);
                }
            });
        } catch (RejectedExecutionException e) {
            throw new ParroTalkException(
                    ErrorCode.IELTS_NLP_BUSY.getMessage(),
                    ErrorCode.IELTS_NLP_BUSY.name(),
                    ErrorCode.IELTS_NLP_BUSY.getHttpStatus());
        }

        try {
            return future.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new IllegalStateException("LanguageTool analysis timed out after " + timeoutSeconds + "s", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("LanguageTool analysis interrupted", e);
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new IllegalStateException("LanguageTool analysis failed: " + cause.getMessage(), cause);
        }
    }

    private JLanguageTool borrowInstance() throws InterruptedException {
        JLanguageTool pooled = pool.poll();
        if (pooled != null) {
            return pooled;
        }
        int current = createdCount.get();
        if (current < maxPoolSize && createdCount.compareAndSet(current, current + 1)) {
            try {
                return createConfiguredInstance();
            } catch (Throwable t) {
                createdCount.decrementAndGet();
                throw t;
            }
        }
        JLanguageTool waited = pool.poll(timeoutSeconds, TimeUnit.SECONDS);
        if (waited == null) {
            throw new IllegalStateException("Timed out waiting for LanguageTool instance from pool");
        }
        return waited;
    }

    private void returnInstance(JLanguageTool instance) {
        if (instance != null && !pool.offer(instance)) {
            log.debug("LanguageTool pool already at capacity ({}); discarding extra instance", maxPoolSize);
        }
    }

    private JLanguageTool createConfiguredInstance() {
        Language lang = getSharedLanguage();
        JLanguageTool tool = new JLanguageTool(lang);
        tool.disableRules(DISABLED_NOISE_RULES);
        log.info("Initialized pooled JLanguageTool instance ({}/{})", createdCount.get(), maxPoolSize);
        return tool;
    }

    private Language getSharedLanguage() {
        if (sharedLanguage == null) {
            synchronized (this) {
                if (sharedLanguage == null) {
                    sharedLanguage = BritishEnglish.getInstance();
                }
            }
        }
        return sharedLanguage;
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
        pool.clear();
    }
}
