package com.thang.nihongo_user.gamification;

import com.nihongo.security.CommonSecurityConfig;
import com.thang.nihongo_user.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(value = LessonAccessController.class, properties = {"spring.config.import=", "security.session-validation.enabled=false", "security.origin-check.enabled=false"})
@Import({SecurityConfig.class, CommonSecurityConfig.class})
class LessonAccessControllerTest {
    static final String CLOSED = "/api/nihongo-user/access/levels/3/closed-lessons";
    @Autowired MockMvc mvc;
    @MockitoBean StarSeaService sea;
    @MockitoBean JwtDecoder decoder;

    @Test void needsSignIn() throws Exception {
        mvc.perform(get(CLOSED)).andExpect(status().isUnauthorized());
        verifyNoInteractions(sea);
    }

    @Test void listsTheClosedLessonsOfTheSignedInLearnerOnly() throws Exception {
        when(sea.closedLessons("owner", 3L)).thenReturn(List.of(6L, 7L));
        mvc.perform(get(CLOSED).param("userId", "other")
                        .with(jwt().jwt(j -> j.subject("owner")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk())
                .andExpect(content().json("[6,7]", org.springframework.test.json.JsonCompareMode.STRICT));
    }
}
