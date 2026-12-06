package com.thang.nihongo_user.controller;

import com.thang.nihongo_user.service.GeminiUsage;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin: how many Gemini requests the app has sent today, against the daily limits typed in from AI Studio. */
@RestController
@RequestMapping("/api/nihongo-user/admin/gemini-usage")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminGeminiUsageController {
    private final GeminiUsage usage;

    @GetMapping
    public GeminiUsage.Report today() {
        return usage.today();
    }
}
