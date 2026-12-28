# Cảnh giới tu luyện theo cấp JLPT

Trạng thái: chờ duyệt. Chưa có code.

## Mục tiêu
Cảnh giới của học viên phản ánh trình độ JLPT thật và tăng nhờ việc học: bài học trong giáo trình, bài tập, hội thoại,
shadowing. Người học thẳng một cấp cao hơn phải chứng minh đã nắm các cấp dưới bằng một bài thi tổng hợp.

Giao diện đã có sẵn ở `nihongo-app` (`CultivationView`, `TrialView`, commit `74af809`), nhưng `nihongo-user` chưa có API.

## Không làm trong lần này
- Không đổi XP, cấp Lv, xu, giải đấu. Chúng chạy song song với cảnh giới.
- Không khoá bài học theo cảnh giới.
- Không soạn giáo trình N5, N2, N1.
- Không đụng các service khác ngoài `nihongo-user` và giao diện `nihongo-app`.

## Dữ liệu hiện có (đếm trên database ngày 28/12/2026, chỉ đọc)
| Cấp | Bài học | Câu bài tập | Bộ từ vựng / ngữ pháp trong code | Hội thoại, shadowing |
|---|---|---|---|---|
| N5 | 1 | 0 | không | không |
| N4 | 49 (TRY! 24, Minna 25) | 2036 | 842 từ, 225 câu | có |
| N3 | 26 | 243 | 880 từ, 250 câu | có |
| N2, N1 | 0 | 0 | không | không |

Hệ quả:
- **Đề N5 không lấy từ bài tập được.** Cần soạn bộ câu hỏi N5 mới (xem "Nguồn câu hỏi").
- **N5, N2, N1 chưa đủ bài để tính tu vi.** Với 1 bài học, xong một bài sẽ thành 100%.

## Cảnh giới
| Cấp | Cảnh giới | Bậc theo tu vi của cấp đó |
|---|---|---|
| N5 | Luyện Khí | 13 tầng: tầng = 1 + phần nguyên của (tu vi × 13 / 90), tối đa 13 |
| N4 | Trúc Cơ | sơ kỳ 0%, trung kỳ 35%, hậu kỳ 70% |
| N3 | Kết Đan | như trên |
| N2 | Nguyên Anh | như trên |
| N1 | Hóa Thần | như trên; cảnh giới cuối |

- Ai cũng bắt đầu ở Luyện Khí tầng 1.
- Từ 90% là **viên mãn** và được độ thiên kiếp để sang cảnh giới kế tiếp.
- Cảnh giới đã đạt được lưu lại và không bao giờ giảm. Bậc cao nhất đã đạt trong cảnh giới cũng được lưu, nên giáo trình
  thêm bài hay khoá hết hạn không làm tụt bậc.
- Tu vi của cấp cao hơn vẫn được tích trong lúc chưa mở. Mở cảnh giới xong thì bậc hiện ra ngay theo tu vi đã có.

## Tu vi của một cấp (0–100%)
| Thành phần | Tỉ trọng | Cách tính | Nguồn |
|---|---|---|---|
| Bài học | 50 | bài đã hoàn thành / tổng số bài | `CourseProgressService.finished` |
| Bài tập | 20 | bài có điểm cao nhất ≥ 80 / số bài có bài tập | `user_exercise_attempt` |
| Hội thoại | 15 | min(1, số cuộc đã kết thúc có ≥ 5 lượt nói / 15) | `ai_conversation` |
| Shadowing | 15 | min(1, số câu khác nhau đã đạt / 150) | `game_xp_event`, khoá `shadow:<khóa>:<câu>:<ngày>` |

- Cấp không có hội thoại và shadowing: chia lại thành bài học 70, bài tập 30.
- Cấp có dưới 10 bài học: chưa tính tu vi, trang ghi "Giáo trình cấp này đang được bổ sung".
- Làm lại cùng một bài, một câu không cộng thêm.
- Khi `staff` không trả lời: giữ bậc đã lưu, không báo lỗi trên thanh trạng thái.

## Thay đổi đã duyệt sau bản này: câu nghe và mức đạt 95%
Thay cho số câu và mức đạt ghi ở hai mục bên dưới.
- **Mục đích:** người học không đoán bừa được phần nghe, và lên cảnh giới khó hơn.
- Mỗi cấp trong đề có 20 câu: 10 câu chữ (từ vựng, kanji, ngữ pháp) và 10 câu nghe. Nghe tối đa 2 lần rồi gõ hoặc nói lại cả
  câu, mỗi câu 60 giây. Bỏ kiểu nghe rồi chọn nghĩa. Gõ giống từ 80%, nói giống từ 70% là đúng. Micro không bắt buộc.
- Mọi bài đạt khi đúng từ 95%: 19/20, 38/40, 57/60. Bỏ điểm sàn riêng của từng cấp và của phần nghe.
- Trượt bài vượt cấp: cấp nào đúng từ 19/20, liên tiếp từ N5, mới được tính.
- Thiên kiếp 20 câu, sai câu thứ 2 là dừng. Hướng bị loại: giữ 10 câu và phải đúng cả 10, vì micro nghe nhầm một lần là trượt.
- Mọi bài thi: trượt thì thi lại được ngay, không giới hạn số lần (trước là mỗi ngày một lần, bài vượt cấp sau 7 ngày).
- Cảnh giới và bài đã đạt giữ nguyên. Không đổi database.

## Thiên kiếp
10 câu của cấp hiện tại, 30 giây mỗi câu, xong trong 10 phút. Đúng 8 câu thì lên cảnh giới; sai câu thứ 3 thì dừng.
Mỗi ngày thử một lần (giờ Việt Nam). Trượt không mất gì.

## Bài thi vượt cấp
Thay cho "Trắc linh căn" trên giao diện.

| Vào | Đề | Điều kiện đạt |
|---|---|---|
| Trúc Cơ (N4) | 20 câu N5 | 16/20 |
| Kết Đan (N3) | 20 câu N5 + 20 câu N4 | 32/40 và mỗi cấp ≥ 14/20 |
| Nguyên Anh (N2) | 20 câu mỗi cấp N5, N4, N3 | 48/60 và mỗi cấp ≥ 14/20 |
| Hóa Thần (N1) | cần thêm bộ câu hỏi N2 | đóng cho tới khi có |

- Học viên tự chọn bài: mọi cảnh giới cao hơn hiện tại, tới cấp của khoá cao nhất còn hạn (khoá N3 thi được cả Trúc Cơ).
- 30 giây mỗi câu; tổng thời gian tối đa bằng 30 giây × số câu. Câu các cấp trộn ngẫu nhiên. Không báo đúng sai tới khi xong.
- Trượt: xét lần lượt từ N5, mỗi cấp liên tiếp đúng ≥ 16/20 mở cảnh giới kế tiếp. Ví dụ thi vào Kết Đan, N5 được 17 và
  N4 được 11 thì vào Trúc Cơ sơ kỳ.
- Mỗi bài thi lại sau 7 ngày, tính riêng. Trượt không khoá bài học.
- Kết quả kèm danh sách câu sai và đáp án.

## Nguồn câu hỏi
- **N4, N3:** `WordGameService` đã biết tạo câu từ vựng, kanji và ngữ pháp từ bộ có sẵn. Tách phần tạo câu ra để dùng được
  theo cấp, vì học viên N3 không có khoá N4. Không dùng bài tập TRY! vì nhiều câu ghi "Chưa đối chiếu đáp án".
- **N5:** soạn mới `content/n5-questions.json` khoảng 200 câu (100 từ vựng, 40 kanji, 60 ngữ pháp), tự viết chứ không chép
  từ sách. **Bạn duyệt nội dung trước khi dùng.**
- Tỉ lệ mỗi cấp trong đề: 8 từ vựng, 5 kanji, 7 ngữ pháp (thiên kiếp: 4, 2, 4).

## Các hướng đã cân nhắc
1. **Tính từ hồ sơ học (chọn).** Không cày được, tính được cả việc học trước đây. Phải đọc nhiều nguồn, nên cần cache.
2. **Gắn XP theo cấp.** Ít việc hơn, nhưng ôn mãi một thẻ cũng lên cảnh giới, trái với mục tiêu.
3. **Chỉ dùng bài thi.** Đơn giản nhất, nhưng việc học hằng ngày không làm cảnh giới tăng.

## Thay đổi kỹ thuật
**Database: thêm 2 bảng, không sửa bảng cũ.** File `docs/sql/cultivation-migration.sql` để bạn xem trước.
- `game_cultivation`: `user_uuid` (khoá chính), `realm` (0–4), `best_percent`, `reached_at`, `reached_by` (START, TRIBULATION, ENTRANCE).
- `game_trial`: `id`, `user_uuid`, `type`, `target_realm`, `questions_json` (kèm đáp án), `answers_json`, `position`,
  `started_at`, `question_sent_at`, `finished_at`, `passed`. Đáp án không gửi xuống trình duyệt, như Game phản xạ.

`ddl-auto=update` sẽ tự tạo hai bảng này khi khởi động lại `nihongo-user`, nên **chỉ khởi động bản mới sau khi bạn đồng ý**.

**API** dưới `/api/nihongo-user/game`, giữ đường dẫn mà giao diện đã gọi:
- `GET /cultivation`: cảnh giới, danh sách 5 cảnh giới, tu vi từng thành phần, thiên kiếp và bài thi vượt cấp có mở không.
- `POST /trials` với `type` = `TRIBULATION` hoặc `PLACEMENT`. Với `PLACEMENT`, `target` là vị trí cảnh giới muốn lên (0–4).
- `POST /trials/{id}/next`, `POST /trials/{id}/answers`.
- `POST /today` và `GET /friends` có thêm `realm`.

**Giao diện:** 5 cảnh giới thay cho 8; bốn thanh tu vi thành phần kèm phần còn thiếu; đổi chữ "Trắc linh căn" thành
"Thi vượt cấp" và ghi đúng luật mới; thanh trên cùng hiện tên cảnh giới (đã có sẵn).

## Kiểm thử
- Test đơn vị: mốc 0/35/70/90, đủ 13 tầng, chia lại tỉ trọng, cấp dưới 10 bài, không tụt bậc.
- Bài thi: điều kiện đạt từng cấp, xếp lại khi trượt, hết giờ, gửi lại câu trả lời, giới hạn ngày và 7 ngày.
- Nội dung N5: mỗi câu đúng một đáp án, đủ 4 lựa chọn khác nhau, không trùng câu.
- Dùng H2 trong bộ nhớ và API giả lập, không ghi vào database thật.

## Thứ tự làm
1. Bộ 200 câu N5, đưa duyệt.
2. Tính tu vi và cảnh giới, API `GET /cultivation`.
3. Thiên kiếp và bài thi vượt cấp.
4. Giao diện.
5. Bạn xem file SQL và đồng ý, rồi mới chạy bản mới với database thật.
