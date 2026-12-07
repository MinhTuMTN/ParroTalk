package com.parrotalk.backend.ielts;

import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.rabbitmq.listener.simple.auto-startup=false")
class IeltsWritingSecurityTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void enforcesAuthenticationAndAdminAuthorizationOnIeltsEndpoints() throws Exception {
        mockMvc.perform(get("/api/ielts-writing/prompts"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/ielts-writing/prompts"))
                .andExpect(status().isUnauthorized());

        User regularUser = User.builder()
                .id(UUID.randomUUID())
                .email("student@parrotalk.com")
                .fullName("Student")
                .role(Role.USER)
                .enabled(true)
                .build();

        mockMvc.perform(get("/api/ielts-writing/prompts")
                        .with(SecurityMockMvcRequestPostProcessors.user(regularUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1000))
                .andExpect(jsonPath("$.result.totalElements").value(15));

        mockMvc.perform(get("/api/admin/ielts-writing/prompts")
                        .with(SecurityMockMvcRequestPostProcessors.user(regularUser)))
                .andExpect(status().isForbidden());

        User adminUser = User.builder()
                .id(UUID.randomUUID())
                .email("admin@parrotalk.com")
                .fullName("Admin")
                .role(Role.ADMIN)
                .enabled(true)
                .build();

        mockMvc.perform(get("/api/admin/ielts-writing/prompts")
                        .with(SecurityMockMvcRequestPostProcessors.user(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1000))
                .andExpect(jsonPath("$.result.totalElements").value(15));
    }
}
