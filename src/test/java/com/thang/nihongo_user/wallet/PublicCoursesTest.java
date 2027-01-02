package com.thang.nihongo_user.wallet;

import com.nihongo.security.CommonSecurityConfig;
import com.thang.nihongo_user.config.SecurityConfig;
import com.thang.nihongo_user.controller.NihongoUserRestController;
import com.thang.nihongo_user.repository.*;
import com.thang.nihongo_user.service.IUserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(value = NihongoUserRestController.class, properties = {"security.session-validation.enabled=false", "security.origin-check.enabled=false"})
@Import({SecurityConfig.class, CommonSecurityConfig.class})
class PublicCoursesTest {
    @Autowired MockMvc mvc;
    @MockitoBean IUserService service;
    @MockitoBean com.thang.nihongo_user.service.CoursePurchaseService purchases;
    @MockitoBean com.thang.nihongo_user.service.ExerciseSubmissionService exerciseAttempts;
    @MockitoBean com.thang.nihongo_user.service.LearningPositionService learningPositions;
    @MockitoBean IUserSubscriptionRepository subscriptions;
    @MockitoBean ICourseRepository courses;
    @MockitoBean IStaffClient staff;
    @MockitoBean com.thang.nihongo_user.gamification.CourseGate gate;
    @MockitoBean JwtDecoder decoder;
    @Test void userCannotCreateButStaffCanCreateCourse() throws Exception {
        String body = "{\"courseName\":\"N5\",\"levelId\":1,\"active\":\"ACTIVE\"}";
        mvc.perform(post("/api/nihongo-user/courses").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt().authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")))
            .contentType("application/json").content(body)).andExpect(status().isForbidden());
        verifyNoInteractions(service);
        mvc.perform(post("/api/nihongo-user/courses").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt().authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_STAFF")))
            .contentType("application/json").content(body)).andExpect(status().isCreated());
        verify(service).createNewCourse(any());
    }
    private static org.springframework.test.web.servlet.request.RequestPostProcessor signedIn(String role) {
        return org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject("u").claim("roles", List.of(role)))
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role));
    }
    @Test void aLevelIsOpenWithBothTheCourseAndTheRealm() throws Exception {
        for (boolean course : new boolean[]{true, false}) for (boolean realm : new boolean[]{true, false}) {
            when(subscriptions.hasLevelAccess("u", 3L)).thenReturn(course);
            when(gate.open("u", 3L)).thenReturn(realm);
            mvc.perform(get("/api/nihongo-user/access/levels/3").with(signedIn("USER")))
                    .andExpect(status().isOk()).andExpect(content().string(String.valueOf(course && realm)));
        }
    }
    @Test void booksOfAGatedCourseWaitForTheRealmButNotForStaff() throws Exception {
        when(service.hasActiveSubscription("u", 7L)).thenReturn(true);
        when(courses.findById(7L)).thenReturn(java.util.Optional.of(com.thang.nihongo_user.model.Course.builder().courseId(7L).levelId(3L).build()));
        when(gate.closed("u", 3L)).thenReturn(com.thang.nihongo_user.gamification.CourseGate.Closed.DUNGEON);
        mvc.perform(get("/api/nihongo-user/getBooksByLevel/7").with(signedIn("USER"))).andExpect(status().isForbidden());
        verifyNoInteractions(staff);
        mvc.perform(get("/api/nihongo-user/getBooksByLevel/7").with(signedIn("STAFF"))).andExpect(status().isOk());
        when(gate.closed("u", 3L)).thenReturn(null);
        mvc.perform(get("/api/nihongo-user/getBooksByLevel/7").with(signedIn("USER"))).andExpect(status().isOk());
        verify(staff, times(2)).getBooksByLevel(3L);
    }
    @Test void anonymousCanReadCatalog() throws Exception {
        when(service.getAllCourse()).thenReturn(List.of());
        mvc.perform(get("/api/nihongo-user/courses")).andExpect(status().isOk()).andExpect(content().json("[]"));
        verify(service).getAllCourse();
    }
    @Test void anonymousCannotReadPrivateCoursesOrPurchaseOrCreate() throws Exception {
        mvc.perform(get("/api/nihongo-user/my-courses-dto")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/nihongo-user/subscriptions").param("courseId", "1").param("packageId", "1")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/nihongo-user/courses").contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/nihongo-user/getBooksByLevel/1")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }
}
