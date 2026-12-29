CREATE TABLE student (
    id BIGINT PRIMARY KEY
) ENGINE=InnoDB;

CREATE TABLE course (
    id BIGINT PRIMARY KEY,
    remaining INT NOT NULL
) ENGINE=InnoDB;

CREATE TABLE enrollment (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    FOREIGN KEY (course_id) REFERENCES course(id),
    FOREIGN KEY (student_id) REFERENCES student(id)
) ENGINE=InnoDB;
