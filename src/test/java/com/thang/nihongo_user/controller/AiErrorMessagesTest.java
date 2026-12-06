package com.thang.nihongo_user.controller;

import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AiErrorMessagesTest {
    /** Without the advice, Spring's default error body has no "message" and learners only see a generic error. */
    @Test void aiPracticeErrorsReachTheLearnerWithTheirReason() {
        List<Class<?>> covered = List.of(WalletExceptionHandler.class.getAnnotation(RestControllerAdvice.class).assignableTypes());
        assertTrue(covered.contains(AiConversationController.class), "AI conversation errors need a message body");
        assertTrue(covered.contains(WritingPracticeController.class), "writing feedback errors need a message body");
    }
}
