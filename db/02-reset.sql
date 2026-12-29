START TRANSACTION;
DELETE FROM enrollment;
DELETE FROM course;
DELETE FROM student;
INSERT INTO student (id) VALUES (101), (102);
INSERT INTO course (id, remaining) VALUES (1, 1);
COMMIT;
