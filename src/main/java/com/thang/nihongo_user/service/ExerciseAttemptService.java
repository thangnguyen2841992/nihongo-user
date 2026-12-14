package com.thang.nihongo_user.service;
import com.thang.nihongo_user.model.UserExerciseAttempt;
import com.thang.nihongo_user.model.dto.*;
import com.thang.nihongo_user.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.stream.Collectors;
import com.thang.nihongo_user.model.WrongAnswer;
@Service @RequiredArgsConstructor
public class ExerciseAttemptService {
 private final IStaffClient staff;
 private final IUserExerciseAttemptRepository attempts;
 private final WrongAnswerRepository wrongAnswers;
 // Remote grading runs before any DB transaction starts, so no pooled connection or lock is held while waiting.
 private TransactionOperations transactions=TransactionOperations.withoutTransaction();
 @Autowired(required=false) void setTransactionManager(PlatformTransactionManager manager){transactions=new TransactionTemplate(manager);}
 private org.springframework.context.ApplicationEventPublisher gameEvents;
 /** Setter injection: XP rewards are optional (unit tests build this service by hand). */
 @Autowired(required=false) void setGameEvents(org.springframework.context.ApplicationEventPublisher gameEvents){this.gameEvents=gameEvents;}
 public ExerciseGrade submit(String userId,SubmitLessonResultRequest request) {
  if (request.getSubmissionId() != null) {
   var existing = attempts.findByUserIdAndSubmissionId(userId, request.getSubmissionId());
   if (existing.isPresent()) return replay(existing.get(), request);
  }
  // Staff validates entitlement and grades authoritative answers using the forwarded JWT.
  ExerciseGrade grade=staff.grade(request.getLessonId(),request.getAnswers());
  if(grade==null||grade.totalQuestion()<=0||grade.correctCount()<0||grade.correctCount()>grade.totalQuestion()
          ||grade.wrongCount()!=grade.totalQuestion()-grade.correctCount()
          ||grade.correctAnswers()==null||grade.correctAnswers().size()!=grade.totalQuestion())
   throw new IllegalStateException("Invalid grading response");
  int unanswered = (int) grade.correctAnswers().keySet().stream().filter(id -> !request.getAnswers().containsKey(id)).count();
  if (unanswered > grade.wrongCount()) throw new IllegalStateException("Invalid unanswered count");
  ExerciseGrade result = new ExerciseGrade(grade.totalQuestion(), grade.correctCount(), grade.wrongCount() - unanswered,
          grade.correctAnswers(), grade.aiSolutions(), unanswered);
  return transactions.execute(status -> persist(userId, request, grade, result, unanswered));
 }

 private ExerciseGrade persist(String userId, SubmitLessonResultRequest request, ExerciseGrade grade, ExerciseGrade result, int unanswered) {
  var saved = attempts.saveAndFlush(UserExerciseAttempt.builder().userId(userId).lessonId(request.getLessonId())
   .submissionId(request.getSubmissionId()).snapshot(new com.thang.nihongo_user.model.AttemptSnapshot(Map.copyOf(request.getAnswers()), result))
   .totalQuestion(result.totalQuestion()).correctCount(result.correctCount()).wrongCount(result.wrongCount()).unansweredCount(unanswered)
   .score(100.0*grade.correctCount()/grade.totalQuestion()).submittedAt(LocalDateTime.now()).build());
  // Only the grading service's answer key may determine which answers are wrong.
  Map<Long, WrongAnswer> previous = wrongAnswers.findByUserIdAndLessonId(userId, request.getLessonId())
          .stream().collect(Collectors.toMap(WrongAnswer::getExerciseId, answer -> answer));
  for (var answer : grade.correctAnswers().entrySet()) {
   String chosen = request.getAnswers().get(answer.getKey());
   if (answer.getValue().equalsIgnoreCase(chosen == null ? "" : chosen)) {
    WrongAnswer old = previous.remove(answer.getKey());
    if (old != null) wrongAnswers.delete(old);
   } else {
    WrongAnswer wrong = previous.remove(answer.getKey());
    if (wrong == null) {
     wrong = new WrongAnswer(); wrong.setUserId(userId); wrong.setLessonId(request.getLessonId());
     wrong.setExerciseId(answer.getKey());
    }
    wrong.setChosenAnswer(chosen); wrong.setCorrectAnswer(answer.getValue()); wrong.setUpdatedAt(LocalDateTime.now());
    wrongAnswers.save(wrong);
   }
  }
  wrongAnswers.deleteAll(previous.values());
  if (saved != null && saved.getUserExerciseAttemptId() != null)
   com.thang.nihongo_user.gamification.GameEvents.award(gameEvents, userId, "lesson-attempt:" + saved.getUserExerciseAttemptId(),
           com.thang.nihongo_user.gamification.XpKind.LESSON, 10 + result.correctCount(), java.time.LocalDate.now());
  return result;
 }

 static ExerciseGrade replay(UserExerciseAttempt attempt, SubmitLessonResultRequest request) {
  if (attempt.getLessonId() != request.getLessonId() || attempt.getSnapshot() == null
          || !attempt.getSnapshot().chosenAnswers().equals(request.getAnswers())) {
   throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
           "Submission ID already used for another attempt");
  }
  return attempt.getSnapshot().grade();
 }
}
