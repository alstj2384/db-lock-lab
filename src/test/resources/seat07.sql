-- optimisticSeat 전용. 실행할 때마다 07의 예제만 한 자리로 되돌린다.
CREATE TABLE IF NOT EXISTS student_07 (
    id BIGINT PRIMARY KEY,
    version BIGINT NOT NULL DEFAULT 0
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS course_07 (
    id BIGINT PRIMARY KEY,
    remaining INT NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS enrollment_07 (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    FOREIGN KEY (course_id) REFERENCES course_07(id),
    FOREIGN KEY (student_id) REFERENCES student_07(id)
) ENGINE=InnoDB;

START TRANSACTION;
DELETE FROM enrollment_07;
DELETE FROM course_07;
DELETE FROM student_07;
INSERT INTO student_07 (id) VALUES (101), (102);
INSERT INTO course_07 (id, remaining) VALUES (1, 1);
COMMIT;
