# Game "Phản xạ nhanh" (từ vựng · kanji · ngữ pháp)

## Mục tiêu
Một game ngắn để học viên ôn lại kiến thức của khóa đang học. Mỗi từ hoặc câu chỉ hiện trong vài giây,
trả lời đúng càng nhanh thì càng được nhiều điểm. Mỗi chế độ lưu kỷ lục cá nhân.

## Không làm trong lần này
Âm thanh, chế độ có mạng (chơi đến khi sai 3 lần), bảng xếp hạng mọi thời đại.

## Luật chơi
- Mỗi ván 20 câu, mỗi câu 4 đáp án. Từ vựng và Kanji có 5 giây mỗi câu, Ngữ pháp có 10 giây vì phải đọc câu.
- Đúng trong thời gian: `100 − 50 × thời gian trả lời / giới hạn` điểm, tức 100 điểm nếu trả lời ngay, 50 điểm nếu sát giờ.
- Từ câu đúng thứ 3 liên tiếp trở đi, mỗi câu đúng được thêm 20%. Sai hoặc hết giờ: 0 điểm và mất combo.
- **Từ vựng:** hỏi nghĩa của từ, hoặc hỏi từ tiếng Nhật ứng với nghĩa. Không lấy từ trùng nghĩa với đáp án làm đáp án nhiễu.
- **Kanji:** chỉ dùng từ có chữ Hán, hỏi cách đọc (kana) hoặc âm Hán Việt.
- **Ngữ pháp:** dùng câu USAGE/FORM trong ngân hàng ngữ pháp của khóa học. Câu MATCH (ghép cặp) không hợp với game nhanh nên bỏ qua.
- Phạm vi chơi: tất cả các bài, hoặc chọn một bài.

## Cách làm (cập nhật 2026-12-03: có bảng xếp hạng)
Vì điểm được vinh danh công khai nên **server điều khiển cả ván chơi**. Server tạo 20 câu và lưu kèm đáp án trong
`word_game_session`, rồi gửi từng câu xuống trình duyệt mà không kèm đáp án (`POST .../sessions/{id}/next`). Thời gian
được tính từ lúc server gửi câu đến lúc server nhận câu trả lời (`POST .../answers`), trừ đi 300 ms bù độ trễ mạng.
Server chấm ngay khi nhận và trả về đáp án đúng. Gửi lại câu trả lời của câu vừa xong (thử lại khi mất mạng) sẽ nhận
lại đúng kết quả đã chấm. Mỗi ván có hiệu lực 30 phút. API cũ cho trình duyệt tự gửi điểm đã bị gỡ.

Phương án đã bỏ: trình duyệt tự tạo câu hỏi và tự báo thời gian. Cách này nhanh hơn nhưng ai cũng có thể sửa điểm,
nên không dùng được cho bảng xếp hạng.

## Bảng xếp hạng tuần
- Xếp riêng theo khóa học và chế độ. Tuần bắt đầu lúc 0 giờ thứ Hai giờ Việt Nam. Mỗi người tính ván điểm cao nhất
  trong tuần. Hiển thị top 10, người bằng điểm nhau thì cùng hạng, kèm hạng của chính người xem nếu nằm ngoài top.
- Chỉ học viên của khóa (khóa học còn hạn) mới xem được bảng.
- Tên hiển thị dạng "Thắng N." (tên và chữ cái đầu của họ). Tên lấy từ `oauth2`
  `POST /api/auth/internal/display-names`, API này yêu cầu internal key và bị gateway chặn từ bên ngoài. Không bao giờ
  trả email. Nếu không lấy được tên thì hiện "Học viên".

## Thành phần
- `nihongo-user`: `WordGameQuestions` (tạo câu hỏi), `WordGameService`, `WordGameController`
  (`/sessions`, `/sessions/{id}/next`, `/sessions/{id}/answers`, `/summary`, `/leaderboard?mode=`),
  `WordGameSession` + `WordGameAttempt`, `LearnerNameClient`. Production chạy `docs/sql/word-game-migration.sql`
  trước khi deploy.
- `oauth2`: `InternalDirectoryController`.
- `nihongo-app`: `src/users/WordGameView.vue`, `src/users/wordGame.ts` (kiểu dữ liệu, định dạng), route
  `/course/:courseId/word-game`, mục "Game phản xạ" trong sidebar.
