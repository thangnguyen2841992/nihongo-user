package com.thang.nihongo_user.gamification;

import com.nihongo.security.CommonSecurityConfig;
import com.thang.nihongo_user.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(value = GamificationController.class, properties = {"spring.config.import=", "security.session-validation.enabled=false", "security.origin-check.enabled=false"})
@Import({TrialSpeech.class, SecurityConfig.class, CommonSecurityConfig.class})
class CultivationControllerTest {
    static final String GAME = "/api/nihongo-user/game";
    @Autowired MockMvc mvc;
    @MockitoBean TrialService trials;
    @MockitoBean com.thang.nihongo_user.service.VoicevoxSpeechService voice;
    @MockitoBean GamificationService game;
    @MockitoBean BossService boss;
    @MockitoBean JourneyService journeys;
    @MockitoBean LeagueService leagues;
    @MockitoBean ShopService shop;
    @MockitoBean FriendService friends;
    @MockitoBean PracticeRewardService practice;
    @MockitoBean Breakthroughs breakthroughs;
    @MockitoBean JwtDecoder decoder;

    private static RequestPostProcessor owner() {
        return jwt().jwt(j -> j.subject("owner")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    @Test void needsSignIn() throws Exception {
        mvc.perform(get(GAME + "/cultivation")).andExpect(status().isUnauthorized());
        verifyNoInteractions(trials);
    }

    @Test void stateHasTheFieldsTheAppReads() throws Exception {
        when(trials.state("owner")).thenReturn(new TrialService.State(Realm.TRUC_CO.view(40), List.of("Luyện Khí", "Trúc Cơ"),
                "Kết Đan", "N4", CultivationMeter.Status.READY, List.of(new CultivationMeter.Part("LESSONS", "Bài học", "bài", 50, 1, 2)),
                false, true, new TrialService.StageTest(Trial.Type.STAGE_LATE, "Trúc Cơ hậu kỳ", "Bài 35–42", 70, 20, 16, 10, 7, 17, true, false), List.of(new TrialService.Entrance(2, "Kết Đan", List.of("N5", "N4"), 40, 32, 20, 14, 10, 7, 34, LocalDate.of(2027, 1, 4))), null));
        mvc.perform(get(GAME + "/cultivation").param("userId", "other").with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$.realm.fullName").value("Trúc Cơ trung kỳ"))
                .andExpect(jsonPath("$.realm.perfected").value(false))
                .andExpect(jsonPath("$.parts[0].weight").value(50))
                .andExpect(jsonPath("$.entrances[0].nextDay").value("2027-01-04"))
                .andExpect(jsonPath("$.entrances[0].levelPass").value(14))
                .andExpect(jsonPath("$.stage.type").value("STAGE_LATE"))
                .andExpect(jsonPath("$.stage.lessons").value("Bài 35–42"))
                .andExpect(jsonPath("$.stage.ready").value(true));
    }

    @Test void anOralQuestionIsAudioAndItsTextOnlyWithoutTheEngine() throws Exception {
        when(trials.speech("owner", "t", 3)).thenReturn("雨です");
        when(voice.speech("雨です")).thenReturn(new byte[]{1, 2}).thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE));
        mvc.perform(get(GAME + "/trials/t/speech").param("index", "3").with(owner())).andExpect(status().isOk())
                .andExpect(content().contentType("audio/wav")).andExpect(content().bytes(new byte[]{1, 2}));
        mvc.perform(get(GAME + "/trials/t/speech").param("index", "3").with(owner())).andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("雨です")).andExpect(header().string("Cache-Control", "no-store"));
        when(trials.speech("owner", "t", 4)).thenThrow(new ResponseStatusException(HttpStatus.CONFLICT));
        mvc.perform(get(GAME + "/trials/t/speech").param("index", "4").with(owner())).andExpect(status().isConflict());
        mvc.perform(get(GAME + "/speech-sample")).andExpect(status().isUnauthorized());
    }

    @Test void breakthroughsShowNoUserId() throws Exception {
        when(breakthroughs.recent()).thenReturn(List.of(new Breakthroughs.View("t", "Lan T.", 1, 1, "Trúc Cơ", java.time.Instant.parse("2026-12-28T03:00:00Z"))));
        mvc.perform(get(GAME + "/breakthroughs")).andExpect(status().isUnauthorized());
        mvc.perform(get(GAME + "/breakthroughs").with(owner())).andExpect(status().isOk())
                .andExpect(content().json("[{\"id\":\"t\",\"name\":\"Lan T.\",\"realm\":1,\"stage\":1,\"title\":\"Trúc Cơ\",\"at\":\"2026-12-28T03:00:00Z\"}]", org.springframework.test.json.JsonCompareMode.STRICT));
    }

    @Test void trialsBelongToTheSignedInLearner() throws Exception {
        when(trials.start("owner", Trial.Type.PLACEMENT, 2)).thenReturn(new TrialService.TrialView("t1", Trial.Type.PLACEMENT, 0, 40, 0, "Kết Đan"));
        mvc.perform(post(GAME + "/trials").with(owner()).contentType("application/json").content("{\"type\":\"PLACEMENT\",\"target\":2}")).andExpect(status().isOk());
        verify(trials).start("owner", Trial.Type.PLACEMENT, 2);
        mvc.perform(post(GAME + "/trials/t1/next").with(owner())).andExpect(status().isOk());
        verify(trials).next("owner", "t1");
        mvc.perform(post(GAME + "/trials/t1/answers").with(owner()).contentType("application/json").content("{\"index\":3,\"choice\":\"本\"}")).andExpect(status().isOk());
        verify(trials).answer("owner", "t1", 3, "本");
        when(trials.next("owner", "t2")).thenThrow(new ResponseStatusException(HttpStatus.GONE, "Bài thi đã kết thúc."));
        mvc.perform(post(GAME + "/trials/t2/next").with(owner())).andExpect(status().isGone());
    }
}
