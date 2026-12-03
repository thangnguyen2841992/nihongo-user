package com.thang.nihongo_user.controller;

import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.PutMapping;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertTrue;

class LearningFeaturesControllerTest {
    @Test void learnersCannotTickOrUntickALessonByHand() {
        assertTrue(Arrays.stream(LearningFeaturesController.class.getDeclaredMethods())
                        .noneMatch(method -> method.isAnnotationPresent(PutMapping.class)),
                "lesson completion follows the lesson quizzes only");
    }
}
