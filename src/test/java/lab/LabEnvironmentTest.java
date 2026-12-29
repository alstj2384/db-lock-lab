package lab;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class LabEnvironmentTest {
    @Autowired CourseRepository courses;
    @Autowired EnrollmentRepository enrollments;
    @Autowired JdbcTemplate db;

    @Test
    void labDataIsReadable() {
        assertThat(db.queryForObject("select database()", String.class)).isEqualTo("lock_lab");
        assertThat(db.queryForList("select id from student order by id", Long.class))
                .contains(101L, 102L);
        assertThat(courses.findById(1L)).isPresent();
        assertThat(enrollments.count()).isEqualTo(
                db.queryForObject("select count(*) from enrollment", Long.class));
    }
}
