# Cảnh hội thoại tự tạo + AI giải thích câu sai

## Mục đích
- **Cảnh tự tạo:** 11 cảnh cố định không phủ hết nhu cầu thật của học viên (phỏng vấn đúng chỗ mình sắp làm, gọi điện
  đặt lịch...). Học viên gõ mô tả, AI dựng thành cảnh, lưu lại để luyện nhiều lần.
- **Giải thích câu sai:** tab Câu sai hiện chỉ báo đáp án đúng. Học viên cần hiểu *vì sao* lựa chọn của mình sai để không sai lại.

## Cách tiếp cận (đã chọn)
Cảnh tự tạo:
- A. AI dựng cảnh từ mô tả, lưu vào phiên hội thoại — không có danh sách dùng lại.
- B. Đưa thẳng mô tả vào prompt mỗi lượt — loại: không có nhiệm vụ để chấm cuối buổi, khó chặn mô tả lạc đề.
- **C. Như A + danh sách "Cảnh của tôi" để dùng lại (đã chọn).**

Giải thích câu sai:
- **A. Gọi Gemini khi học viên bấm "Vì sao sai?", lưu cache theo (câu hỏi, đáp án đã chọn) (đã chọn).**
- B. Tạo sẵn lời giải cho mọi câu bên staff — loại: tốn lượt gọi cho câu không ai sai, không giải thích được lựa chọn cụ thể.

## Phần 1 — Cảnh tự tạo

### Hành vi
- Ở màn chọn tình huống có thêm khối **"Tạo tình huống của bạn"**: một ô chữ (≤ 300 ký tự, tiếng Việt hoặc tiếng Nhật)
  và nút **Tạo cảnh**.
- Server gọi Gemini với mô tả đặt trong thẻ riêng (chỉ coi là dữ liệu). Gemini trả JSON:
  `{ok, reason, title, setting, aiRole, learnerRole, mission}`
  - `setting` tiếng Anh (như cảnh có sẵn), `title`/`aiRole`/`learnerRole`/`mission` tiếng Việt.
  - `ok=false` + `reason` (tiếng Việt) khi mô tả không phải tình huống hội thoại, chứa lệnh điều khiển AI, hoặc nội dung
    không phù hợp (tình dục, bạo lực, thù ghét...). Server trả 422 với `reason`, không lưu.
- Cảnh hợp lệ được lưu ngay vào "Cảnh của tôi" và hiện thẻ xem trước (tên, vai AI, vai bạn, nhiệm vụ) với nút
  **Bắt đầu**, **Xóa**. Không có sửa tay ở bản này — muốn khác thì tạo cảnh mới.
- "Cảnh của tôi" hiện như các ô cảnh có sẵn (biểu tượng chung `bi-stars`), mới nhất trước. Cảnh thuộc người dùng,
  dùng được ở mọi khóa học (trình độ lấy theo khóa khi bắt đầu buổi).
- Bắt đầu buổi từ cảnh tự tạo: nội dung cảnh được **chụp lại vào phiên**. Xóa cảnh sau đó không làm hỏng buổi cũ;
  "Buổi gần đây" vẫn mở lại / tiếp tục được.
- Gợi ý, sửa lỗi, tổng kết, chấm "đạt nhiệm vụ" chạy y như cảnh có sẵn.

### Giới hạn (cấu hình được)
- Tối đa 20 cảnh đã lưu/người; tạo mới khi đủ → 409 "Xóa bớt cảnh cũ".
- Tối đa 10 lần tạo cảnh/ngày (tính cả lần bị từ chối, vì đều tốn một lần gọi Gemini).
- Bắt đầu buổi vẫn tính vào giới hạn 20 buổi/ngày và 40 câu/ngày hiện có.

### Dữ liệu
- Bảng mới `ai_custom_scenario`: `id` (uuid 36), `user_uuid`, `description` (text gốc), `title`, `setting`, `ai_role`,
  `learner_role`, `mission`, `created_at`. Index `(user_uuid, created_at)`.
- `ai_conversation` thêm cột `scene_json` (TEXT, null với cảnh có sẵn). Cảnh tự tạo: `scenario = "CUSTOM"`,
  `scene_json` = bản chụp cảnh. `scenarioOf()` đọc `scene_json` khi `scenario = CUSTOM`.
- Migration SQL trong `docs/sql/` như các tính năng trước (`ddl-auto=update` tự tạo khi chạy local).

### API (tiền tố `/api/nihongo-user/courses/{courseId}/ai-conversation`)
- `GET /options` — thêm `customScenarios: [{id,title,aiRole,learnerRole,mission,createdAt}]`, `customLeftToday`.
- `POST /scenarios` `{description}` → cảnh đã lưu, hoặc 422 `{reason}`.
- `DELETE /scenarios/{id}` — chỉ chủ sở hữu.
- `POST /sessions` `{scenario, unit, customScenarioId}` — `scenario="CUSTOM"` thì bắt buộc `customScenarioId` thuộc người dùng.

## Phần 2 — AI giải thích câu sai

### Hành vi
- Trong tab **Câu sai** của trang Ôn tập, khi học viên chọn sai và hiện "Chưa đúng. Đáp án: B…", có thêm nút
  **Vì sao sai?**. Bấm → hiện khung giải thích ngay dưới (đang tải: "AI đang giải thích…").
- Nội dung (tiếng Việt, ngắn): vì sao đáp án đúng là đúng; vì sao lựa chọn của bạn sai; một mẹo nhớ hoặc câu ví dụ.
  Ghi chú nhỏ "AI có thể nhầm".
- Câu đã có lời giải nhập từ sách (`aiSolution`) → hiện lời giải đó, kèm phần "vì sao lựa chọn của bạn sai" từ Gemini.
- Câu nghe (có audio) mà không có lời giải sách → nút hiện thông báo "Câu nghe chưa hỗ trợ giải thích AI" (AI không nghe được audio).

### Server
- Endpoint mới `POST /api/nihongo-user/study/wrong-answers/{id}/explanation` `{answer}`.
  - Kiểm tra câu sai thuộc người dùng. Lấy đề + 4 lựa chọn từ staff (`/api/staff/getAllExcercisesKeywordOfLesson/{lessonId}`,
    đã kiểm tra quyền học) và đáp án đúng từ `grade` như luồng luyện hiện có — **không tin nội dung đề do trình duyệt gửi**.
  - Khóa cache = SHA-256(đề, 4 lựa chọn, đáp án đúng, đáp án đã chọn). Staff sửa đề → khóa đổi → tự tạo lời giải mới.
  - Có cache → trả ngay, không tính lượt. Chưa có → gọi Gemini (`GeminiJsonClient`), lưu, trả.
- Bảng mới `ai_wrong_explanation`: `cache_key` (unique), `exercise_id`, `chosen_answer`, `body_json`, `created_at`.
  Dùng chung giữa học viên (nội dung chỉ phụ thuộc đề và lựa chọn).
- Giới hạn: 30 lần gọi Gemini mới/người/ngày (cache không tính) → 429 với lời nhắn tiếng Việt.
- `answer` phải là lựa chọn sai (khác đáp án đúng), nếu không → 400.

## Không làm ở bản này
- Sửa tay cảnh tự tạo, chia sẻ cảnh cho người khác, staff duyệt cảnh.
- Giải thích cho câu đúng; hỏi tiếp AI kiểu chat sau lời giải.
- Giải thích ở màn làm bài / lịch sử làm bài (chỉ tab Câu sai).

## Kiểm thử
- Backend: test service với Gemini giả (cảnh hợp lệ, bị từ chối, vượt giới hạn, xóa cảnh rồi mở buổi cũ, cache trúng/trượt,
  đề đổi → khóa đổi, câu audio). Frontend: spec cho khối tạo cảnh và nút "Vì sao sai?".

## Quyết định do Claude tự chọn
- Các con số giới hạn (300 ký tự, 20 cảnh, 10 lần tạo/ngày, 30 lời giải/ngày).
- Không cho sửa tay cảnh; cảnh dùng chung mọi khóa học.
- Lưu cảnh ngay khi tạo thành công (không có bước "lưu" riêng).
- Cache lời giải dùng chung giữa học viên.
- Chỉ hiện nút "Vì sao sai?" ở tab Câu sai.
