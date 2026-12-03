package com.thang.nihongo_user.repository;

import com.nihongo.security.InternalCredentials;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import java.util.List;

/** Short public names ("Thắng N.") of learners, for the game leaderboard. Never returns e-mail addresses. */
@FeignClient(name = "user-service", contextId = "learnerNames", url = "${services.user.url:}")
public interface LearnerNameClient {
    record DisplayName(String userId, String displayName) {}

    @PostMapping("/api/auth/internal/display-names")
    List<DisplayName> displayNames(@RequestHeader(InternalCredentials.HEADER) String internalKey, @RequestBody List<String> userIds);
}
