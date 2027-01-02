# Thi đua: XP, nhiệm vụ, huy hiệu, Boss tuần, giải đấu, hành trình, đấu 1–1, shadowing

Mã nằm trong package `com.thang.nihongo_user.gamification`. Production chạy `docs/sql/gamification-migration.sql`
trước khi bật bản mới (schema `ddl-auto: validate`).

## XP

- Mọi phần thưởng là một dòng `game_xp_event` với `source_key` duy nhất theo học viên, nên cùng một việc không được
  thưởng hai lần. Tổng XP nằm ở `game_profile.total_xp`.
- Các tính năng cũ chỉ phát `GameEvents.XpEarned`; `XpLedger.Listener` ghi sau khi giao dịch của tính năng đó commit,
  trong giao dịch riêng. Lỗi ghi XP không bao giờ làm hỏng thao tác học.
- Nguồn XP: ôn thẻ 2, luyện lại câu sai 3, nộp bài tập 10 + số câu đúng, ván Game phản xạ 10 + số câu đúng, mỗi câu
  hội thoại AI 3, hoàn thành nhiệm vụ AI 20 (nhiệm vụ bí ẩn 40), nhiệm vụ ngày 10 mỗi cái + 20 khi xong cả ba, hạ Boss
  50, đấu 1–1 10 (thắng thêm 30), mỗi chặng hành trình 20, mỗi câu shadowing đạt 3 (tối đa 30 câu/ngày).
- Cấp độ: cần `25·(cấp−1)²` XP để đạt cấp đó.

## Nhiệm vụ ngày, chuỗi và băng giữ chuỗi

- `POST /api/nihongo-user/game/today` (navbar gọi khi tải app và khi chuyển trang, tối đa mỗi phút một lần): trả về
  XP, chuỗi, nhiệm vụ; đồng thời thưởng nhiệm vụ đã xong, cấp huy hiệu mới, dùng/nhận băng, ghi danh giải đấu tuần.
- Ba nhiệm vụ mỗi ngày: luôn có "Kiếm 50 XP" (không tính XP thưởng nhiệm vụ) và 2 nhiệm vụ chọn theo học viên + ngày.
- Ngày có XP cũng giữ chuỗi (cả trên dashboard cũ). Học 7 ngày liên tiếp được 1 băng, giữ tối đa 2. Khi quay lại sau
  khi lỡ N ngày mà còn ≥ N băng, băng được dùng (ghi `freeze:<ngày>` 0 XP) và chuỗi tiếp tục.

## Huy hiệu

`Badge` liệt kê 20 huy hiệu và luật của chúng. Huy hiệu được chấm khi đọc `today`/`profile`; huy hiệu hành trình do
trang hành trình cấp. `POST /game/badges/seen` đánh dấu đã thông báo.

## Boss tuần (`GET/POST /game/boss`)

Mỗi tuần (thứ Hai–Chủ nhật) học viên có ≥ 3 câu sai được triệu hồi một boss, máu = số câu sai (tối đa 10). Mỗi câu sai
được sửa đúng trong tuần (qua `WrongAnswerPracticeService`, ở bất kỳ trang nào) là một đòn. Server đếm đòn.

## Giải đấu tuần (`GET /game/league`)

Nhóm tối đa 20 người cùng hạng (Đồng → Kim cương), xếp theo XP trong tuần. Hết tuần: top 5 có XP lên hạng, 5 người cuối
xuống hạng (chỉ nhóm > 10 người, không xuống dưới Đồng). Kết quả tuần trước được tính khi học viên vào tuần mới.
Tên hiển thị lấy từ `LearnerNameClient` như bảng xếp hạng Game phản xạ.

## Hành trình (`GET /game/journey/{courseId}`)

Các bài của khóa (theo `CourseProgressService`) rải đều từ Tokyo tới Okinawa (13 thành phố). Đến thành phố nào thì mở
tình huống hội thoại AI ở đó (`?scenario=` trên trang hội thoại AI).

## Nhiệm vụ bí ẩn (hội thoại AI)

`AiConversationScenarios` có thêm 3 tình huống `quest`: AI giữ một bí mật (chỉ có trong prompt) và chỉ gợi ý khi được
hỏi bằng tiếng Nhật; `goalReached` khi học viên nói ra đáp án. Giao diện cho 1–3 sao theo số câu đã dùng.

## Đấu 1–1 (`/api/nihongo-user/courses/{courseId}/duels`)

Người tạo nhận mã 6 ký tự; bạn cùng khóa nhập mã để vào. 10 câu, 10 giây mỗi câu, server gửi từng câu, tính giờ và chấm
như Game phản xạ (`100 − 50·thời gian/giới hạn`). Mỗi thay đổi gửi thông báo tới `/user/queue/duel` của cả hai (đã thêm
vào `WalletSocketAuthorization`); trình duyệt đọc lại qua HTTP, và hỏi định kỳ khi socket không kết nối được. Phòng chờ
hết hạn sau 15 phút; trận bỏ dở tự kết thúc khi hết thời gian.

## Shadowing (`/api/nihongo-user/courses/{courseId}/shadowing`)

Câu mẫu lấy từ câu ví dụ của bộ từ vựng và câu ngữ pháp (điền đáp án vào chỗ trống). Audio qua VOICEVOX (trình duyệt tự
đọc khi không có). Trình duyệt nhận dạng giọng nói (Web Speech API, cần Chrome/Edge) và gửi chữ nghe được; server đổi cả
hai sang kana bằng Kuromoji (`JapaneseReadingService.kanaReading`) rồi chấm theo khoảng cách chỉnh sửa. Từ 60 điểm là đạt.
Lưu ý: chữ nghe được do trình duyệt gửi lên, nên điểm shadowing chỉ dùng để luyện và thưởng XP nhỏ có giới hạn ngày.

Chính tả (`POST .../shadowing/dictations`): nghe câu mẫu rồi gõ lại; server so kana như shadowing, từ 80 điểm là đạt,
3 XP mỗi câu, tối đa 30 XP/ngày. Mở bằng `?mode=dictation` trên trang Shadowing.

## Luyện viết kanji (`POST /game/practice/kanji`)

Trang `/course/:courseId/kanji-writing`: học viên vẽ từng nét, trình duyệt so với nét mẫu KanjiVG
(`public/kanji-strokes/<mã hex>.json`, 819 chữ, giấy phép CC BY-SA 3.0, xem `LICENSE.txt` cùng thư mục) về hướng, vị trí
và thứ tự. Viết xong một chữ với tối đa 3 lỗi được 2 XP, tối đa 40 XP/ngày. Tạo lại dữ liệu nét bằng
`node scripts/build-kanji-strokes.mjs <thư mục svg KanjiVG>`.

## Sự kiện theo mùa

`SeasonalEvents`: Tết (theo âm lịch, 2026–2030), Hanami 25/3–10/4, Tanabata 1–7/7, Momiji 10–24/11, Shōgatsu 29/12–3/1.
Trong sự kiện mọi XP nhân đôi (băng giữ chuỗi vẫn 0 XP); đạt 200 XP trong thời gian sự kiện nhận huy hiệu của sự kiện.
Thẻ trạng thái và trang Thi đua hiện sự kiện đang diễn ra.

## Xu và cửa hàng (`/game/shop`)

Mỗi XP kiếm được cũng cộng 1 xu (`game_profile.coins`). Xu mua khung avatar và danh hiệu (`Cosmetic`), mua một lần, đổi
trang bị bất cứ lúc nào: `POST /shop/{code}/buy`, `/shop/{code}/equip`, `/shop/unequip/{FRAME|TITLE}`. Khung hiện ở avatar
trên thanh điều hướng, danh hiệu hiện trong bảng giải đấu.

## Bạn bè (`/game/friends`)

Mỗi người có mã bạn 6 ký tự. Gửi lời mời bằng mã, bên kia chấp nhận; xóa được từ cả hai phía. Có thể mời bạn đấu 1–1
(`createDuel` với `friendId`): chỉ người được mời vào được phòng đó, và họ nhận thông báo INVITE qua `/user/queue/duel`.
Huy hiệu `FRIENDS_3` khi có 3 bạn.

## Báo cáo tuần và nhắc giữ chuỗi qua email

`ReportJobs` (giờ Việt Nam): thứ Hai 8:05 xếp báo cáo tuần trước, 19:30 hằng ngày xếp nhắc nhở cho người có chuỗi ≥ 3 ngày
mà hôm nay chưa học. Sự kiện `StudyReportEvent` ghi vào `game_report_outbox` (id cố định theo người/tuần/ngày nên chạy lại
không gửi trùng) rồi đẩy lên Kafka `study.events.v1`. nihongo-notification đọc topic đó (`study.mail.enabled`), chống trùng
bằng `study_mail_inbox` và gửi mail. Tôn trọng `StudyPreference.remindersEnabled`; cần email trong JWT (lưu vào
`game_profile.email` khi học viên mở app).

## Tối ưu

- Trạng thái hôm nay (`/game/today`) cache 2 phút theo người, xóa cache mỗi khi có XP mới hay đổi trang bị.
- Tên học viên (giải đấu, đấu 1–1) cache 30 phút; câu shadowing cache theo khóa học.
- Hành trình đọc các mốc đã thưởng bằng một truy vấn thay vì mỗi mốc một truy vấn.
- Giao diện dùng chung một kết nối websocket cho mỗi đường dẫn (`authenticatedRealtime.ts`).
- Chạy local không có Kafka: `spring.kafka.admin` hết thời gian chờ sau 2 giây thay vì treo lúc khởi động.

## Nâng cấp cơ sở dữ liệu

- `docs/sql/gamification-migration.sql`: chạy phần "upgrade" nếu đã chạy bản phase 1 (thêm cột xu, trang bị, mã bạn,
  email, `invited_uuid`; bảng `game_cosmetic`, `game_friendship`, `game_report_outbox`; xu ban đầu = tổng XP).
- nihongo-notification: `docs/sql/study-mail-migration.sql` (bảng `study_mail_inbox`).
- common-events có lớp mới `StudyReportEvent`: cần `mvn install` lại common-events trước khi chạy hai service.

## Cảnh giới tu luyện
- Mỗi cấp JLPT là một cảnh giới: N5 Luyện Khí (13 tầng), N4 Trúc Cơ, N3 Kết Đan, N2 Nguyên Anh, N1 Hóa Thần (sơ kỳ,
  trung kỳ, hậu kỳ). Cảnh giới không phụ thuộc XP và không bao giờ giảm.
- Tu vi của cấp (`CultivationMeter`): bài học 50, bài tập từ 80 điểm 20, 15 hội thoại từ 5 lượt nói 15, 150 câu
  shadowing khác nhau 15. Cấp không có bộ từ vựng: bài học 70, bài tập 30. Dưới 10 bài học thì chưa tính.
- Trung kỳ và hậu kỳ mở bằng bài kiểm tra (`STAGE_MIDDLE`, `STAGE_LATE`), làm được khi đủ 35% / 70% tu vi.
  Đủ tu vi mà chưa đậu thì ở lại tiểu cảnh giới cũ. Nội dung: N4 bài 26–34, 35–42; N3 từ vựng chương 1–4, 5–8 và ngữ pháp
  bài 1–7, 8–14 (`ExamQuestions.PARTS`). Cấp chưa có câu hỏi (N2, N1) lên theo tu vi; 13 tầng Luyện Khí cũng vậy.
  Bài đã đậu đọc từ `game_trial`, không có cột riêng.
- Mọi bài thi đạt khi đúng từ 95% (`TrialRules.pass`): 19/20. Trượt thì thi lại được ngay, không giới hạn số lần.
- Từ 90% ở hậu kỳ: thiên kiếp 20 câu, sai câu thứ 2 là dừng.
- Phó bản Luyện Khí (`DUNGEON`): cùng đề với thiên kiếp lên Trúc Cơ (20 câu N5, sai câu thứ 2 là dừng), nhưng không cần tu vi.
  Dành cho người ở Luyện Khí có khóa còn hạn từ N4 trở lên; người mới mua N3 buộc phải qua để vào học.
- Bế quan (`SECLUSION`): mở khi xong mọi bài của Loạn Tinh Hải N3. 20 câu N3, chấm ở cuối bài. Đậu thì tu vi N3 cộng 20%
  (`CultivationMeter.CLOSING_BONUS`, tổng không quá 100%), người ở Trúc Cơ lên thẳng Kết Đan. Chỉ cần đậu một lần.
- Cổ truyền tống trận (`TELEPORT`): bài kết của Thiên Nam N4, cùng luật với bế quan nhưng hỏi N4. Đậu thì tu vi N4 cộng 20%, người ở
  Luyện Khí lên thẳng Trúc Cơ, và khóa N3 mở ra.
- Thi vượt cấp (`PLACEMENT`, `ENTRANCE`) đã bỏ. Hai giá trị này chỉ còn để đọc dòng cũ; bài vượt cấp đang dở bị đóng, tính là trượt.
- Mọi bài thi có một nửa là câu nghe (`HEARD`): nghe tối đa 2 lần rồi gõ hoặc nói lại cả câu, so theo âm kana. Gõ giống từ 80%,
  nói giống từ 70% là đúng; `spoken` trong `POST …/answers` cho biết câu được nói. Số câu ở `TrialRules.MIX`.
- Âm thanh: `GET /game/trials/{id}/speech?index=` trả WAV của câu đang làm; khi VOICEVOX tắt thì trả `{"text"}` để trình duyệt
  tự đọc. `GET /game/speech-sample` để thử loa. Nói cần Chrome hoặc Edge và micro; không có thì gõ.
- Câu hỏi: `ExamQuestions`. N5 dùng `content/n5-entrance.json`; N4, N3 dùng bộ từ vựng và ngữ pháp có sẵn.
- API: `GET /game/cultivation`, `POST /game/trials` (`type`), `POST /game/trials/{id}/next`,
  `POST /game/trials/{id}/answers`. Bài thi đã kết thúc trả 410.
- Tin chúc mừng toàn server (`Breakthroughs`): ai lên cảnh giới, trung kỳ hoặc hậu kỳ thì mọi học viên đang mở web nhận tin qua socket
  `/topic/breakthrough`. Người vào sau đọc 5 tin mới nhất trong 24 giờ ở `GET /game/breakthroughs`, lấy từ `game_trial`. Tên là tên
  rút gọn như bảng xếp hạng ("Lan T."), không kèm mã học viên. Nhiều bản `nihongo-user` chạy cùng lúc thì tin tức thời chỉ tới
  người nối vào cùng bản; người khác thấy khi mở lại web.
- Cho mọi học viên thi lại từ đầu: `docs/sql/cultivation-reset.sql`.
- Hai bảng `game_cultivation`, `game_trial`: `docs/sql/cultivation-migration.sql`.

## Loạn Tinh Hải (`GET /game/star-sea?courseId=`)
- Trang `/user/star-sea`. Mọi thứ tính từ dữ liệu đã có, không có bảng mới, không cho thêm XP hay xu.
- Hải đồ: bài học của khóa chia đều vào tối đa 10 đảo, khoảng 3 bài một đảo khi khóa ngắn. Đảo đầu tiên còn bài chưa xong là chỗ
  thuyền đang đậu; đảo phía sau chưa học bài nào thì còn sương. Từ Trúc Cơ mới ra khơi, bài học không bị khóa (trừ N4, N3).
- Khóa N3 học ngay trên hải đồ (`/course/:courseId/star-sea`), mỗi chương TRY! N3 là một đảo. Dưới Trúc Cơ thì bài N3 bị khóa thật:
  `CourseGate` làm `GET /access/levels/3` trả về `false` nên nihongo-staff từ chối sách và bài học. Người mới lên Trúc Cơ bằng phó bản
  Luyện Khí. Chinh phục hết các đảo thì mở bài bế quan. Chương nhận ra theo tên bài ("01. Tên chương (1)"); nhiều hơn 11 chương thì quay về chia đều.
- Đảo N3 mở lần lượt: xong hết bài và hạ yêu thú ở mọi đảo trước thì đảo sau mới mở (`Island.locked`). Bài đã xong từ trước vẫn mở để ôn. Bài không
  có bài kiểm tra ngữ pháp thì không bao giờ được đánh dấu xong, nên không giữ khóa đảo sau. Khóa thật ở nihongo-staff: `ContentAccess`
  hỏi `GET /access/levels/{levelId}/closed-lessons` rồi từ chối nội dung, bài tập, âm thanh của bài còn khóa và bỏ bài đó khỏi danh sách
  bài của sách. Hạ yêu thú là mở ngay. Không hỏi được danh sách thì không chặn, vì đây là thứ tự học chứ không phải quyền mua.
- Yêu thú canh đảo N3 (`IslandBeasts`): mỗi chương TRY! N3 một con, thức dậy khi đảo đã mở và học xong bài của đảo. Phải thắng cả hai phần,
  phần nào trước cũng được, và cả hai chỉ hỏi kiến thức của chương đó:
  - Trận đánh: bài thi loại `ISLAND` (`POST /game/trials` với `beast` là số chương), 15 câu: 5 ngữ pháp, 5 từ vựng, 5 câu nghe. Đủ 13 câu đúng là
    thắng ngay, sai câu thứ 3 là thua, đánh lại không giới hạn. `Trial.target` lưu số của yêu thú, không phải cảnh giới. Ngữ pháp và câu nghe lấy từ
    `try-n3-grammar-quiz.json` theo bài của chương. Từ vựng lấy từ `try-n3-island-words.json`, `unit` là số chương; chỉ thêm từ có trong câu của
    chương đó (có test kiểm tra). Đáp án sai của câu từ vựng cũng lấy trong chương.
  - Hội thoại AI: tình huống `ISLE_<số>` (`POST /courses/{courseId}/ai-conversation/beasts/{beast}`), không hiện ở trang Hội thoại thường. Cần 4 câu
    đúng khác nhau và dùng 3 mẫu ngữ pháp của chương trong các câu đúng. AI chỉ chấm từng câu, còn đủ hay chưa là do server đếm. Dùng chung giới hạn
    câu mỗi ngày của Hội thoại AI.
  - Nếu cấp N3 có nhiều hơn 11 chương (ví dụ còn mở sách thứ hai) thì đảo bị chia đều và không có yêu thú, chỉ khóa theo bài học.
- Thiên Nam (`Region.THIEN_NAM`) là bản đồ của khóa N4, cùng trang và cùng luật với đảo N3: 12 chặng theo bài 26–50 của Minna no Nihongo, mỗi chặng
  2–3 bài, yêu thú số 101–112 (`IslandBeasts`). Bài nhận ra theo tên ("第26課 …"); bài của sách khác trong cấp N4 không nằm trên bản đồ và không bị khóa.
  Vì vậy chỉ nên mở một quyển Minna ở cấp N4, nếu không mỗi chặng sẽ có bài trùng. Vào học được ngay từ Luyện Khí. Câu hỏi lấy từ bộ ngữ pháp và
  bộ từ vựng Minna theo số bài; câu nghe lấy cả câu ví dụ của thẻ từ vựng.
- Đường vào N3 (`CourseGate`, `Sea.region.closed`): người có khóa N4 còn hạn phải qua cổ truyền tống trận (`TELEPORT`), phó bản không thay được;
  người chỉ có N3 thì cần Trúc Cơ, lên bằng phó bản (`DUNGEON`). Từ Kết Đan trở lên thì luôn mở. Ai đã học N3 từ trước vẫn học tiếp: đã hạ một
  yêu thú N3, hoặc đã nộp bài kiểm tra ngữ pháp N3 trước mốc `cultivation.teleport-from` (mặc định `2027-01-10T00:00:00`). Hãy đặt mốc này bằng
  ngày đưa bản này lên server.
- Yêu thú tuần này là Boss tuần với bốn loài đổi theo tuần (`BossService.BOSSES`). Mỗi Boss đã hạ là một viên yêu đan: 10 máu thượng phẩm,
  từ 6 máu trung phẩm, còn lại hạ phẩm.
- Hư Thiên Điện là bài thi loại `VOID_PALACE` (`POST /game/trials`), mở thứ Bảy và Chủ nhật giờ Việt Nam, từ Trúc Cơ. 5 tầng, mỗi tầng 3 câu
  chữ và 1 câu nghe, lên cao dần tới cấp của học viên (cao nhất là cấp đã có câu hỏi). Sai câu thứ 4 là dừng, vào lại không giới hạn;
  mỗi cuối tuần chinh phục một lần, được bảo vật kế tiếp trong 8 món. Không đổi cảnh giới, không báo tin toàn server.
- `docs/sql/cultivation-reset.sql` xóa `game_trial` nên cũng xóa bảo vật.
- Hình ở `nihongo-app/src/assets/star-sea`: thay file cùng tên để dùng hình khác.
