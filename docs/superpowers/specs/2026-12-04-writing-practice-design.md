# Luyện viết đoạn văn ngắn (作文) — học viên tự luyện

## Mục đích
Cho học viên luyện tự viết câu tiếng Nhật: viết 3–6 câu theo đề, AI chữa từng câu bằng tiếng Việt, chấm điểm, viết lại bài
cho tự nhiên và đưa bài mẫu. Giáo viên giao/chấm bài: chưa làm (để sau, có thể nối với lớp học và "Bài được giao & thi").

## Thiết kế
- Backend nihongo-user `/api/nihongo-user/courses/{courseId}/writing`:
  `GET /options`, `POST /submissions`, `GET /submissions/{id}`, `GET /submissions/{id}/speech?part=model|improved`.
- Đề: 10 đề cố định (`WritingTopics`) + đề tự chọn (≤100 ký tự, đặt trong thẻ riêng trong prompt).
- Bài trọng tâm (tùy chọn): danh sách bài và mẫu ngữ pháp lấy từ ngân hàng ngữ pháp; chọn tối đa 3 mẫu để AI chấm có dùng đúng không.
- Bài viết 10–600 ký tự; 15 bài/ngày (`writing.daily-submissions`).
- AI trả JSON: từng câu (gốc/sửa/đúng-sai/giải thích), 4 tiêu chí 0–10 (ngữ pháp, từ vựng, tự nhiên, đáp ứng đề), dùng mẫu
  ngữ pháp, nhận xét chung, điểm tốt, bản viết lại, bài mẫu + bản dịch, từ mới. Điểm /100 = tổng 4 tiêu chí × 2,5.
- Lưu bảng `writing_submission` (`docs/sql/writing-practice-migration.sql`); xem lại bài cũ, viết lại bài (bài mới).
- Nghe bản viết lại / bài mẫu bằng VOICEVOX (dự phòng giọng trình duyệt); lưu từ mới vào Sổ tay; nhập bằng mic.

## Quyết định do Claude tự chọn
Danh mục đề, các giới hạn, cách tính điểm, chỉ làm phần học viên tự luyện.
