-- 07과 08은 같은 엔티티를 사용하고 강좌 ID로 데이터를 구분한다.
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
