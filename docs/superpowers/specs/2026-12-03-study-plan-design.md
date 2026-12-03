# Mục tiêu hôm nay: bài cần học, giờ hoàn thành và dòng nhắc chạy chữ

## Mục tiêu
Học viên chọn **những bài sẽ học hôm nay** và **phải xong trước mấy giờ**. Từ lúc bắt đầu nhắc đến giờ hẹn, một
dòng chữ chạy lặp liên tục trên đầu mọi trang cho đến khi học xong hoặc hết giờ. Đặt mục tiêu ngay trong sidebar.

## Không làm trong lần này
Đặt mục tiêu cho ngày mai hay lặp theo tuần, thông báo email hoặc đẩy thông báo khi đã đóng app.

## Quy tắc
- Mỗi ngày (theo giờ Việt Nam) có một kế hoạch, gồm 1–10 bài thuộc các khóa còn hạn. Giờ hẹn phải muộn hơn bây giờ.
  Thời điểm bắt đầu nhắc là trước giờ hẹn 15/30/60/120 phút, mặc định 60 phút.
- Một bài tính là xong khi đã tích học xong và làm hết bài tập, giống quy tắc tiến độ khóa học
  (`CourseProgressService`). Bài không có bài tập thì chỉ cần tích.
- Trạng thái: ACTIVE (đang làm), DONE (xong hết, hiện thông báo chúc mừng), MISSED (quá giờ mà chưa xong).
- Dòng nhắc chạy từ thời điểm nhắc đến giờ hẹn khi còn bài chưa xong. Thông báo chung của hệ thống được ưu tiên hiện
  trước. Nút ✕ ẩn dòng nhắc 10 phút, nút "Học ngay" mở bài chưa xong đầu tiên.

## Cách làm (đã chọn)
Server lưu kế hoạch và tính trạng thái từng bài. Trình duyệt hỏi lại trạng thái mỗi phút, khi chuyển trang và khi
quay lại tab, rồi tự canh giờ để chạy dòng nhắc. Không cần tác vụ định kỳ hay đẩy thông báo từ server, vì dòng nhắc
chỉ hiện khi đang mở app. Phương án đã bỏ: server tự hẹn giờ rồi đẩy qua websocket, phức tạp hơn mà không thêm được
gì cho kiểu nhắc này.

## Thành phần
- `nihongo-user`: `StudyPlan` + `StudyPlanLesson` (bảng `study_plan`, `study_plan_lesson`), `StudyPlanService`,
  `StudyPlanController` (`GET/PUT/DELETE /api/nihongo-user/study/plan/today`). Production chạy
  `docs/sql/study-plan-migration.sql` trước khi deploy.
- `nihongo-app`: `services/studyPlan.ts` (trạng thái dùng chung, hỏi lại định kỳ), `StudyPlanTicker.vue` (đặt trong
  App), `StudyPlanPanel.vue` (sidebar và Bảng học tập), `StudyPlanDialog.vue` (chọn khóa → giáo trình → bài, giờ hẹn,
  thời điểm nhắc).
