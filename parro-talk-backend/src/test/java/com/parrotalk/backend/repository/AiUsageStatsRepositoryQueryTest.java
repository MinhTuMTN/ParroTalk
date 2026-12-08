package com.parrotalk.backend.repository;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

class AiUsageStatsRepositoryQueryTest {

    private static final Pattern NAMED_PARAM = Pattern.compile(":([a-zA-Z][a-zA-Z0-9_]*)");

    @Test
    void allNativeQueriesHaveValidWhitespaceAndMatchingParams() {
        int checked = 0;
        for (Method method : AiUsageStatsRepository.class.getDeclaredMethods()) {
            Query query = method.getAnnotation(Query.class);
            if (query == null) {
                continue;
            }
            checked++;
            assertTrue(query.nativeQuery(), () -> method.getName() + " should be nativeQuery = true");
            String sql = query.value();
            assertFalse(sql.contains("WHEREe."), () -> method.getName() + " has glued WHEREe. token:\n" + sql);
            assertTrue(Pattern.compile("\\bWHERE\\s+e\\.created_at\\b").matcher(sql).find(),
                    () -> method.getName() + " must separate WHERE and e.created_at with whitespace:\n" + sql);

            Set<String> declaredParams = new HashSet<>();
            for (Parameter p : method.getParameters()) {
                Param param = p.getAnnotation(Param.class);
                assertNotNull(param, () -> method.getName() + " parameter " + p.getName() + " missing @Param");
                declaredParams.add(param.value());
            }

            Set<String> referencedParams = new HashSet<>();
            Matcher m = NAMED_PARAM.matcher(sql);
            while (m.find()) {
                referencedParams.add(m.group(1));
            }
            assertEquals(declaredParams, referencedParams,
                    () -> method.getName() + " SQL named parameters must match @Param declarations");
        }
        assertEquals(5, checked, "Expected 5 @Query methods on AiUsageStatsRepository");
    }

    @Test
    void byUserQuerySupportsSearchingSystemRow() throws NoSuchMethodException {
        Method byUser = AiUsageStatsRepository.class.getDeclaredMethod(
                "byUser",
                java.time.Instant.class, java.time.Instant.class,
                String.class, boolean.class, String.class, String.class, String.class, String.class);
        String sql = byUser.getAnnotation(Query.class).value();
        assertTrue(sql.contains("'system' LIKE CAST(:search AS text)"),
                "byUser query should match 'system' when e.user_id IS NULL");
    }
}
