package com.thang.nihongo_user.service;

import com.thang.nihongo_user.model.Course;
import com.thang.nihongo_user.model.CoursePackage;
import com.thang.nihongo_user.model.UserExerciseAttempt;
import com.thang.nihongo_user.model.UserSubscription;
import com.thang.nihongo_user.model.dto.*;
import com.thang.nihongo_user.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class UserServiceImpl implements IUserService {

    private final ICourseRepository courseRepository;
    private final ICoursePackageRepository coursePackageRepository;
    private final IUserSubscriptionRepository subscriptionRepository;
    private final IStaffClient staffClient;
    private final IUserExerciseAttemptRepository userExerciseAttemptRepository;
    private final JapaneseAiService japaneseAiService;
    private final AdminCommerceAuditRepository commerceAudits;
    // The public course list is read by every visitor and rarely changes: keep it 30 seconds. Local edits refresh it
    // right after commit; another instance's edits show within 30 seconds (prices are always re-read when buying).
    private final com.github.benmanes.caffeine.cache.Cache<Boolean, List<CourseDTO>> publicCatalog =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumSize(1)
                    .expireAfterWrite(java.time.Duration.ofSeconds(30)).build();

    @org.springframework.transaction.event.TransactionalEventListener(fallbackExecution = true)
    public void catalogChanged(CourseCatalogChanged event) { publicCatalog.invalidateAll(); }
    // ================= COURSE =================

    @Override
    @Transactional
    public CourseDTO createNewCourse(Course course) {
        Course saved=courseRepository.saveAndFlush(course);
        publicCatalog.invalidateAll();
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive())
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCompletion(int status) { publicCatalog.invalidateAll(); }
                    });
        var audit=new com.thang.nihongo_user.model.AdminCommerceAudit();
        var auth=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        audit.setActor(auth!=null&&auth.getPrincipal() instanceof org.springframework.security.oauth2.jwt.Jwt jwt?jwt.getSubject():"system");
        audit.setAction("COURSE_CREATE");audit.setTarget("course:"+saved.getCourseId());audit.setDetail(saved.getCourseName()+" / "+saved.getActive());audit.setCreatedAt(java.time.LocalDateTime.now());commerceAudits.save(audit);
        return mappingCourseToDTO(saved);
    }

    // Only a cache miss opens a (read-only) transaction, so a cache hit does not borrow a pooled connection at all.
    private org.springframework.transaction.support.TransactionOperations readOnly =
            org.springframework.transaction.support.TransactionOperations.withoutTransaction();
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setTransactionManager(org.springframework.transaction.PlatformTransactionManager manager) {
        var template = new org.springframework.transaction.support.TransactionTemplate(manager);
        template.setReadOnly(true);
        readOnly = template;
    }

    @Override
    public List<CourseDTO> getAllCourse() {
        return publicCatalog.get(Boolean.TRUE, ignored -> readOnly.execute(status ->
                courseRepository.findAll().stream().map(this::mappingCourseToDTO).toList()));
    }

    @Override
    public List<Long> findCourseIdsByUserId(String userId) {
        return subscriptionRepository.findByUserId(userId).stream().map(UserSubscription::getCourseId).distinct().toList();
    }

    @Override
    public boolean hasActiveSubscription(String userId, Long courseId) {
        return subscriptionRepository.existsActive(userId, courseId);
    }

    private CourseProgressService courseProgress;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setCourseProgress(CourseProgressService courseProgress) {
        this.courseProgress = courseProgress;
    }

    /** Progress computed from finished lessons; the last stored value when it cannot be computed now. */
    private Integer progressOf(String userId, UserSubscription sub, Course course) {
        Integer computed = courseProgress == null ? null : courseProgress.progress(userId, course.getLevelId());
        if (computed == null) return sub.getProgress();
        if (!computed.equals(sub.getProgress())) subscriptionRepository.updateProgress(sub.getId(), computed);
        return computed;
    }

    @Override
    // No surrounding transaction: computing progress may ask staff-service for the course's lessons.
    public List<MyCourseDTO> findMyCourses(String userId) {
        var subscriptions = subscriptionRepository.findByUserId(userId);
        if (subscriptions.isEmpty()) return List.of();
        Map<Long, Course> courses = new HashMap<>();
        courseRepository.findAllById(subscriptions.stream().map(UserSubscription::getCourseId).distinct().toList())
                .forEach(course -> courses.put(course.getCourseId(), course));
        Map<Long, CoursePackage> packages = new HashMap<>();
        coursePackageRepository.findAllById(subscriptions.stream().map(UserSubscription::getPackageId).distinct().toList())
                .forEach(pack -> packages.put(pack.getPackageId(), pack));
        return subscriptions.stream().map(sub -> {
            Course course = courses.get(sub.getCourseId());
            CoursePackage pack = packages.get(sub.getPackageId());
            if (course == null) throw new IllegalStateException("Course not found");
            if (pack == null) throw new IllegalStateException("Package not found");

            return MyCourseDTO.builder().courseId(course.getCourseId()).courseName(course.getCourseName()).packageId(pack.getPackageId()).packageName(pack.getPackageName()).progress(progressOf(userId, sub, course))
                    .startedAt(sub.getStartedAt()).lastBookId(sub.getLastBookId()).lastLessonId(sub.getLastLessonId()).lastStudiedAt(sub.getLastStudiedAt())
                    .enrolledAt(sub.getCreatedAt())
                    .expiredAt(sub.getExpiredAt())    // ✅ FIX
                    .build();
        }).toList();
    }

    @Override
    // No surrounding transaction: the lesson-name lookup is an HTTP call and must not hold a DB connection.
    public org.springframework.data.domain.Page<LessonResultResponse> getLessonResultsPage(String userId, Long lessonId, org.springframework.data.domain.Pageable pageable) {
        var page = userExerciseAttemptRepository.findByUserIdAndLessonIdOrderBySubmittedAtDescUserExerciseAttemptIdDesc(userId, lessonId, pageable);
        if (page.isEmpty()) return page.map(attempt -> convert(attempt, "Bài " + lessonId));
        String name = lessonName(lessonId);
        return page.map(attempt -> convert(attempt, name));
    }

    @Override
    public LessonResultResponse convert(UserExerciseAttempt entity) {
        return convert(entity, lessonName(entity.getLessonId()));
    }

    private String lessonName(Long lessonId) {
        String lessonName = "Bài học " + lessonId;
        try {
            lessonName = staffClient.getLessonLocation(lessonId).name();
        } catch (feign.FeignException e) {
            // An expired subscription does not remove ownership of past results.
            if (e.status() != 403 && e.status() != 404) throw e;
        }
        return lessonName;
    }

    private LessonResultResponse convert(UserExerciseAttempt entity, String lessonName) {
        var snapshot = entity.getSnapshot();
        return LessonResultResponse.builder().resultId(entity.getUserExerciseAttemptId()).lessonId(entity.getLessonId()).lessonName(lessonName).totalQuestion(entity.getTotalQuestion()).correctCount(entity.getCorrectCount()).wrongCount(entity.getWrongCount()).unansweredCount(entity.getUnansweredCount()).chosenAnswers(snapshot == null ? null : snapshot.chosenAnswers()).correctAnswers(snapshot == null ? null : snapshot.grade().correctAnswers()).score(entity.getScore()).submittedAt(entity.getSubmittedAt()).build();
    }

    @Override
    public Mono<JapaneseAiResponse> analyzeJapanese(String text) {
        return japaneseAiService.analyzeJapanese(text);
    }

    private CourseDTO mappingCourseToDTO(Course course) {

        return CourseDTO.builder().courseId(course.getCourseId()).courseName(course.getCourseName()).courseDescription(course.getCourseDescription()).levelId(course.getLevelId()).active(course.getActive().getDescription()).packages(course.getPackages().stream().filter(p -> Boolean.TRUE.equals(p.getIsActive())).map(this::mappingPackageToDTO).toList()).build();
    }

    private CoursePackageDTO mappingPackageToDTO(CoursePackage p) {
        return CoursePackageDTO.builder().packageId(p.getPackageId()).packageName(p.getPackageName()).durationDays(p.getDurationDays()).price(p.getPrice()).build();
    }

}
