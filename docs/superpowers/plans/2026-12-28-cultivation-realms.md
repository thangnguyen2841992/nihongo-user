# Cảnh giới tu luyện – Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Học viên lên cảnh giới (N5 Luyện Khí → N1 Hóa Thần) nhờ việc học thật, thiên kiếp và bài thi vượt cấp.

**Architecture:** `nihongo-user` tính tu vi từ hồ sơ học đã có, chỉ lưu cảnh giới và bậc cao nhất. Bài thi do server ra đề, tính giờ và chấm, theo mẫu `DuelService`. `nihongo-app` hiển thị dữ liệu server trả về.

**Tech Stack:** Spring Boot 3.5, JPA, H2 (test), JUnit 5, Mockito; Vue 3, TypeScript, vitest.

**Spec:** `docs/superpowers/specs/2026-12-28-cultivation-realms-design.md`

## Global Constraints
- Không khởi động `nihongo-user` bản mới trước khi người dùng đồng ý file SQL: `ddl-auto=update` ghi vào database thật.
- Test chỉ dùng H2 và API giả lập. Không commit, không push khi người dùng chưa yêu cầu.
- Chỉ sửa `nihongo-user` và `nihongo-app`. Không đổi XP, cấp Lv, xu, giải đấu.
- Cảnh giới 0–4 ứng với `levelId` 5–1: `levelId = 5 - realm`. Tên: Luyện Khí, Trúc Cơ, Kết Đan, Nguyên Anh, Hóa Thần.
- Tỉ trọng 50/20/15/15; cấp không có hội thoại và shadowing: 70/30. Dưới 10 bài học: không tính tu vi.
- Mốc: trung kỳ 35, hậu kỳ 70, viên mãn 90. Bài tập đạt từ 80 điểm. 15 cuộc hội thoại ≥ 5 lượt; 150 câu shadowing.
- Thiên kiếp: 10 câu, đúng 8, sai câu thứ 3 dừng, 10 phút, một lần mỗi ngày. Vượt cấp: 20 câu mỗi cấp, 80% tổng và ≥ 14/20 mỗi cấp, thi lại sau 7 ngày.
- 30 giây mỗi câu. Ngày tính theo `Asia/Ho_Chi_Minh`. Đáp án không gửi xuống trình duyệt trước khi chấm.

## Review Focus
- Tải lại trang giữa bài thi: tiếp tục bài đang dở, đồng hồ câu hiện tại không chạy lại từ đầu (Task 4).
- Gửi lại câu trả lời khi mất mạng, hoặc mở hai tab: nhận lại kết quả cũ, không mất câu (Task 4).
- `staff` tắt hoặc khoá hết hạn: giữ bậc đã lưu, `/game/today` vẫn trả 200 (Task 3, 5).
- Bấm bắt đầu hai lần cùng lúc: chỉ có một bài thi (Task 4).
- Rời trang tới khi hết giờ rồi quay lại sau nửa đêm: bài cũ được chấm và tính cho ngày bắt đầu (Task 4).

## Files
Gói `com.thang.nihongo_user.gamification` (viết tắt `G/`), test cùng gói:
- `G/Realm.java`: tên, bậc, mốc. Thuần tính toán.
- `G/CultivationMeter.java`: tu vi của một cấp từ hồ sơ học.
- `G/Cultivation.java`, `G/CultivationRepository.java`: bảng `game_cultivation`.
- `G/CultivationService.java`: trạng thái của học viên, giữ bậc cao nhất.
- `G/Trial.java`, `G/TrialRepository.java`: bảng `game_trial`.
- `G/TrialRules.java`: điều kiện đạt. Thuần tính toán.
- `G/TrialService.java`: ra đề, tính giờ, chấm.
- `service/ExamQuestions.java`: câu hỏi theo cấp, từ bộ N5 mới và bộ N4, N3 có sẵn.
- `docs/sql/cultivation-migration.sql`.

---

### Task 1: Câu hỏi theo cấp
**Files:** Create `service/ExamQuestions.java`; Modify `service/VocabularyDeckService.java`; Content `content/n5-entrance.json` (đã soạn); Test `service/ExamQuestionsTest.java`

**Interfaces**
- Produces: `boolean ExamQuestions.available(String level)`; `List<WordGameService.PlayQuestion> ExamQuestions.pick(String level, int vocabulary, int kanji, int grammar)`; `Deck VocabularyDeckService.deckForLevel(String level)` (null nếu không có).

- [ ] **Step 1: Test**
```java
@Test void eachLevelGivesTheRequestedMix() {
    for (String level : List.of("N5", "N4", "N3")) {
        var list = exam.pick(level, 8, 5, 7);
        assertEquals(20, list.size());
        assertEquals(7, list.stream().filter(q -> q.kind().equals("GRAMMAR")).count());
        for (var q : list) {
            assertEquals(4, new HashSet<>(q.options()).size());
            assertTrue(q.options().contains(q.answer()));
        }
        assertEquals(20, list.stream().map(q -> q.kind().equals("GRAMMAR") + q.ref()).distinct().count());
    }
}
@Test void n2HasNoQuestions() { assertFalse(exam.available("N2")); }
@Test void n5DeckIsNotOfferedAsFlashcards() { assertNull(decks.deckForLevel("N5")); }
```
- [ ] **Step 2:** `./mvnw -o -q test -Dtest=ExamQuestionsTest` → FAIL (chưa có lớp).
- [ ] **Step 3:** Viết `ExamQuestions` bằng `WordGameQuestions.cards` và `.grammar`. Một thẻ không xuất hiện ở cả phần từ vựng lẫn kanji. File N5 đi qua `GrammarQuizService.validate`.
- [ ] **Step 4:** Chạy lại → PASS.

### Task 2: Bậc và điều kiện đạt
**Files:** Create `G/Realm.java`, `G/TrialRules.java`; Test `RealmTest.java`, `TrialRulesTest.java`

**Interfaces**
- Produces: `enum Realm`; `long levelId()`; `String level()` ("N5"); `static View view(Realm realm, int percent)`; `record View(int index, String name, String fullName, String shortName, boolean perfected, int stage, int percent, int stageProgress, int stageSize)`; `TrialRules.Outcome TrialRules.entrance(List<Integer> correctByLevel, Realm target)`; `record Outcome(boolean passed, Realm placed)`.

- [ ] **Step 1: Test**
```java
assertEquals("Luyện Khí tầng 1", Realm.view(LUYEN_KHI, 0).fullName());
assertEquals("Luyện Khí tầng 13 · viên mãn", Realm.view(LUYEN_KHI, 90).fullName());
assertEquals("Trúc Cơ sơ kỳ", Realm.view(TRUC_CO, 34).fullName());
assertEquals("Trúc Cơ trung kỳ", Realm.view(TRUC_CO, 35).fullName());
assertEquals("Trúc Cơ hậu kỳ", Realm.view(TRUC_CO, 70).fullName());
assertTrue(Realm.view(TRUC_CO, 90).perfected());
IntStream.rangeClosed(1, 13).forEach(t -> assertTrue(IntStream.rangeClosed(0, 100).anyMatch(p -> Realm.view(LUYEN_KHI, p).stage() == t)));

assertEquals(new Outcome(true, KET_DAN), entrance(List.of(18, 14), KET_DAN));
assertEquals(new Outcome(false, TRUC_CO), entrance(List.of(19, 13), KET_DAN)); // 32 nhưng N4 dưới 14
assertEquals(new Outcome(false, TRUC_CO), entrance(List.of(17, 11), KET_DAN));
assertEquals(new Outcome(false, LUYEN_KHI), entrance(List.of(15, 16), KET_DAN)); // 31, N5 dưới 16
assertEquals(new Outcome(true, TRUC_CO), entrance(List.of(16), TRUC_CO));
```
- [ ] **Step 2:** Chạy → FAIL. **Step 3:** Viết hai lớp. **Step 4:** Chạy → PASS.

### Task 3: Tu vi và trạng thái
**Files:** Create `G/CultivationMeter.java`, `G/Cultivation.java`, `G/CultivationRepository.java`, `G/CultivationService.java`, `docs/sql/cultivation-migration.sql`; Modify `IUserExerciseAttemptRepository`, `AiConversationRepository`; Test `CultivationMeterTest.java`, `CultivationPersistenceTest.java`

**Interfaces**
- Consumes: `Realm`, `CourseProgressService.exerciseCounts/finished`, `XpEventRepository.sourceKeys`, `VocabularyDeckService.deckForLevel`.
- Produces: `record Part(String code, String title, int weight, long done, long total)`; `record Meter(int percent, List<Part> parts)`; `Optional<Meter> CultivationMeter.measure(String userId, Realm realm)` (rỗng: chưa đủ bài hoặc chưa đọc được); `Realm.View CultivationService.current(String userId)`; `void CultivationService.advance(String userId, Realm realm, Cultivation.Reason reason)` (không bao giờ hạ); `Map<String, Realm.View> CultivationService.saved(Collection<String> userIds)`.

- [ ] **Step 1: Test** với `CourseProgressService` giả:
```java
// 20 bài, xong 10; 20 bài có bài tập, 10 bài ≥ 80 điểm; 15 hội thoại; 75 câu shadowing
assertEquals(57, meter.measure("u", TRUC_CO).orElseThrow().percent()); // 25 + 10 + 15 + 7,5
assertEquals(2, meter.measure("u", LUYEN_KHI).orElseThrow().parts().size()); // N5 đủ 10 bài, chia 70/30
assertTrue(meter.measure("u", LUYEN_KHI /* 1 bài */).isEmpty());
// cùng câu shadowing ở hai ngày tính một; hội thoại 4 lượt không tính
// percent giảm hoặc staff lỗi: current() giữ best_percent; advance() xuống thấp hơn: không đổi
```
Mỗi chú thích cuối là một test riêng: `repeatedLineCountsOnce`, `shortConversationDoesNotCount`, `neverFallsWhenLessonsAreAdded`, `keepsStageWhenStaffIsDown`, `advanceNeverLowers`.
- [ ] **Step 2:** FAIL. **Step 3:** Viết. Hàng `game_cultivation` chỉ được tạo khi cần ghi. **Step 4:** PASS.

### Task 4: Thiên kiếp và bài thi vượt cấp
**Files:** Create `G/Trial.java`, `G/TrialRepository.java`, `G/TrialService.java`; Test `TrialServiceTest.java`

**Interfaces**
- Consumes: Task 1–3; `IUserSubscriptionRepository.existsActive`.
- Produces: `State state(String userId)`; `TrialView start(String userId, Trial.Type type)`; `QuestionView next(String userId, String id)`; `Answer answer(String userId, String id, int index, String choice)`. Tên trường JSON đúng như `nihongo-app/src/api/cultivation.ts`.

- [ ] **Step 1: Test**, mỗi dòng một test:
  - `eightOfTenOpensTheNextRealm`, `thirdMistakeEndsTheTribulation`, `oneTribulationADay` (409), `needsPerfection` (409 khi 89%).
  - `entranceMixesN5AndN4`: 40 câu, 20 mỗi cấp; `needsAnActiveCourse` (403); `failedEntrancePlacesByN5`; `entranceAgainAfterSevenDays`; `n1EntranceIsClosed`.
  - `entranceHidesCorrectnessUntilTheEnd`: `correct` là null trước câu cuối; `questionsNeverCarryTheAnswer`.
  - `reloadKeepsTheClock`, `repeatedAnswerReturnsTheSameResult`, `startTwiceReturnsOneTrial`, `expiredTrialCountsForItsOwnDay`, `lateAnswerIsWrong`.
- [ ] **Step 2:** FAIL. **Step 3:** Viết, khoá hàng bằng `PESSIMISTIC_WRITE`; bù trễ `WordGameService.GRACE_MS`. Bài hết giờ trả 410 để giao diện quay về trang Tu luyện. **Step 4:** PASS.

### Task 5: API
**Files:** Modify `G/GamificationController.java`, `G/GamificationService.java`, `G/FriendService.java`, `docs/gamification.md`; Test `CultivationControllerTest.java`, bổ sung `GamificationPersistenceTest`, `ShopAndFriendsTest`

- [ ] **Step 1: Test:** `GET /cultivation`, `POST /trials`, `POST /trials/{id}/next`, `POST /trials/{id}/answers` lấy chủ dữ liệu từ JWT; bài thi của người khác trả 404; `today().realm()` có giá trị và vẫn trả về khi `CultivationService` ném lỗi (`realm` null).
- [ ] **Step 2:** FAIL. **Step 3:** Viết; `Today` và `Friend` thêm trường ở cuối. **Step 4:** `./mvnw -o -q test` → toàn bộ PASS.

### Task 6: Giao diện
**Files (`nihongo-app`):** Modify `src/api/cultivation.ts`, `src/users/CultivationView.vue`, `src/users/TrialView.vue`, `src/components/game/PlacementCard.vue`; Test `src/users/__tests__/Cultivation.spec.ts`, `src/api/__tests__/cultivation.spec.ts`

- [ ] **Step 1: Test:** 5 cảnh giới; mỗi thành phần hiện "10/20 bài"; cấp thiếu bài hiện "Giáo trình cấp này đang được bổ sung"; nút "Thi vượt cấp" ghi "40 câu, đúng 32, mỗi cấp ít nhất 14/20"; không còn chữ "Trắc linh căn" và "cày XP để lên cảnh giới".
- [ ] **Step 2:** `npx vitest run src/users/__tests__/Cultivation.spec.ts` → FAIL. **Step 3:** Sửa. **Step 4:** PASS, rồi `npx vue-tsc --build` và toàn bộ vitest.
- [ ] **Step 5:** Xem trang ở 1440 và 390 px với API giả lập.

### Task 7: Chạy thật
- [ ] Đưa `docs/sql/cultivation-migration.sql` cho người dùng xem. **Dừng, chờ đồng ý.**
- [ ] Build jar, khởi động `nihongo-user`, kiểm tra hai bảng mới và `GET /cultivation` trả 401 khi chưa đăng nhập.
