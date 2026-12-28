-- Đưa MỌI học viên về Luyện Khí và xoá lịch sử bài thi cảnh giới, để ai cũng phải thi lại. Không hoàn tác được: sao lưu trước.
-- Chạy sau khi nihongo-user đã khởi động lại với bản có phần nghe, chép và shadowing.
-- Không đụng XP, cấp Lv, xu, giải đấu, khóa học hay tiến độ học; tu vi N5 được tính lại từ tiến độ học.
START TRANSACTION;
DELETE FROM game_trial;
DELETE FROM game_cultivation;
COMMIT;
