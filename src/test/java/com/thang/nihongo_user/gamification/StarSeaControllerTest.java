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

import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(value = StarSeaController.class, properties = {"spring.config.import=", "security.session-validation.enabled=false", "security.origin-check.enabled=false"})
@Import({SecurityConfig.class, CommonSecurityConfig.class})
class StarSeaControllerTest {
    static final String TALK = "/api/nihongo-user/courses/5/ai-conversation/beasts/3";
    static final String SEA = "/api/nihongo-user/game/star-sea";
    @Autowired MockMvc mvc;
    @MockitoBean StarSeaService sea;
    @MockitoBean JwtDecoder decoder;

    @Test void needsSignIn() throws Exception {
        mvc.perform(get(SEA)).andExpect(status().isUnauthorized());
        verifyNoInteractions(sea);
    }

    @Test void talksToTheBeastAsTheSignedInLearner() throws Exception {
        mvc.perform(post(TALK)).andExpect(status().isUnauthorized());
        verifyNoInteractions(sea);
        mvc.perform(post(TALK).param("userId", "other")
                .with(jwt().jwt(j -> j.subject("owner")).authorities(new SimpleGrantedAuthority("ROLE_USER")))).andExpect(status().isOk());
        verify(sea).talk("owner", 5L, 3);
    }

    @Test void readsOnlyTheSignedInLearnersSea() throws Exception {
        var islands = StarSeaIslands.plain(List.of(new com.thang.nihongo_user.repository.IStaffClient.LessonChecklistItem(1L, "Bài 1", 9L, 3)), java.util.Set.of());
        when(sea.sea("owner", 5L)).thenReturn(new StarSeaService.Sea(Realm.TRUC_CO.view(0), "Trúc Cơ", true,
                new StarSeaService.Chart(5L, "N4", 1, 0, islands, false), null, List.of(new StarSeaService.Core(LocalDate.parse("2026-12-28"), "Lôi Man", "eel", 3)),
                new TrialService.Palace(false, LocalDate.parse("2027-01-02"), false, 0, List.of("N5"), 4, 3, 16, null), StarSeaService.treasures(1),
                new TrialService.Seclusion(true, false, "Kết Đan", 20, 20, 19, 19, null),
                new StarSeaService.RegionView(Region.LOAN_TINH_HAI, "Loạn Tinh Hải", "N3", CourseGate.Closed.TELEPORT, 4L, Trial.Type.SECLUSION)));
        mvc.perform(get(SEA).param("courseId", "5").param("userId", "other")
                        .with(jwt().jwt(j -> j.subject("owner")).authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chart.islands[0].state").value("CURRENT"))
                .andExpect(jsonPath("$.chart.islands[0].nextLessonId").value(1))
                .andExpect(jsonPath("$.cores[0].kind").value("eel"))
                .andExpect(jsonPath("$.palace.opens").value("2027-01-02"))
                .andExpect(jsonPath("$.seclusion.ready").value(true))
                .andExpect(jsonPath("$.region.id").value("LOAN_TINH_HAI"))
                .andExpect(jsonPath("$.region.closed").value("TELEPORT"))
                .andExpect(jsonPath("$.treasures[0].count").value(1));
    }
}
