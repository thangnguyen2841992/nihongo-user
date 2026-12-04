# Luyện hội thoại với AI — bản 1 (chữ)

## Mục đích
Học viên gần như chưa có chỗ luyện **nói/viết câu** tiếng Nhật. Tính năng cho học viên nhập vai một tình huống đời thường với AI,
mỗi câu được sửa lỗi ngay bằng tiếng Việt, cuối buổi có tổng kết và lưu từ mới vào sổ tay (lịch ôn tập).

## Phạm vi bản 1
- Có: chọn tình huống (danh mục cố định + hội thoại tự do), chọn bài trọng tâm (tùy chọn), hội thoại bằng chữ,
  sửa lỗi từng câu, gợi ý câu trả lời, tổng kết, lưu từ mới vào sổ tay, xem lại/tiếp tục các buổi gần đây.
- Không có (để bản 2): mic / nhận dạng giọng nói, nghe câu của AI bằng giọng đọc.
- Không làm: chấm điểm xếp hạng, chia sẻ hội thoại.

## Cách tiếp cận (đã chọn)
- **Gọi Gemini mỗi lượt, gửi cả bối cảnh + lịch sử ngắn trong một prompt, bắt trả JSON theo schema** (chọn).
  Dễ kiểm soát định dạng, không cần lưu trạng thái phía Gemini.
- Dùng API hội thoại nhiều lượt (contents có role user/model): không cần, vì mỗi lượt cần thêm phần sửa lỗi có cấu trúc.
- Gọi AI từ trình duyệt: loại, lộ khóa API và không kiểm soát được chi phí.

## Thiết kế
- Backend nihongo-user, đường dẫn `/api/nihongo-user/courses/{courseId}/ai-conversation`
  - `GET /options` — tình huống, danh sách bài, lượt đã dùng hôm nay, các buổi gần đây.
  - `POST /sessions` `{scenario, unit}` — tạo buổi, AI nói câu mở đầu.
  - `GET /sessions/{id}` — xem lại / tiếp tục.
  - `POST /sessions/{id}/messages` `{text}` — sửa câu của học viên + AI trả lời.
  - `POST /sessions/{id}/hints` — 3 câu gợi ý (tối đa 3 lần/buổi).
  - `POST /sessions/{id}/finish` — tổng kết (lỗi hay gặp, điểm tốt, từ mới, đạt nhiệm vụ chưa).
- Quyền: chỉ học viên có khóa học còn hạn (dùng kiểm tra của bộ flashcard của khóa). Buổi hội thoại chỉ chủ sở hữu xem được.
- Trình độ lấy theo khóa (N4/N3). Bài trọng tâm: lấy danh sách bài từ ngân hàng ngữ pháp; prompt kèm các mẫu ngữ pháp của bài,
  và với N4 (Minna II, số bài trùng) kèm thêm từ vựng của bài.
- Giới hạn (cấu hình được): 40 câu học viên/ngày, 20 buổi/ngày, 12 câu/buổi, câu ≤ 200 ký tự, gợi ý 3 lần/buổi.
- Gọi Gemini qua `GeminiJsonClient` mới: cùng model chính/dự phòng, thử lại khi quá tải như phần tra cứu AI.
  `JapaneseAiService` giữ nguyên (không đụng code đang chạy ổn).
- Lưu: bảng `ai_conversation` và `ai_conversation_turn` (`docs/sql/ai-conversation-migration.sql`).
- An toàn: hướng dẫn hệ thống nằm ở server; câu học viên được đặt trong thẻ riêng và AI được dặn chỉ coi đó là lời thoại;
  lạc đề thì kéo về tình huống. Giao diện ghi "AI có thể nhầm".
- Frontend: trang `/course/:courseId/ai-conversation`, mục "Hội thoại AI" trong sidebar khóa học.
  Từ mới lưu vào sổ tay bằng API thẻ học có sẵn (`PUT /study/cards`, kind VOCAB, khóa nguồn cố định theo từ để không trùng).

## Quyết định do Claude tự chọn
- Danh mục 10 tình huống cố định + tự do; có thể sửa trong `AiConversationScenarios`.
- Các con số giới hạn ở trên.
- Câu mở đầu không tính vào lượt/ngày (đã có giới hạn số buổi/ngày).
