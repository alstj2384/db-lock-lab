-- 07은 강좌 1의 초기 상태만 복원한다.
START TRANSACTION;
INSERT INTO student_07 (id) VALUES (101), (102) ON DUPLICATE KEY UPDATE id = student_07.id;
DELETE FROM enrollment_07 WHERE course_id = 1;
DELETE FROM course_07 WHERE id = 1;
INSERT INTO course_07 (id, remaining) VALUES (1, 1);
COMMIT;
