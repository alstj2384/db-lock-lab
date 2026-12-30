package lab;

import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@EnabledIfSystemProperty(named = "lab.race", matches = "true")
@Import(ConcurrentEnrollmentTest.AfterCourseRead.class)
class ConcurrentEnrollmentTest {
    @Autowired EnrollmentService service;
    @Autowired JdbcTemplate db;
    @Autowired AfterCourseRead reads;

    private void verifyCapacity(boolean accepted101, boolean accepted102,
                                int remaining, List<Long> studentIds) {
        assertThat(accepted101 && accepted102)
                .as("한 자리에 두 학생이 모두 신청 성공할 수 없다")
                .isFalse();

        assertThat(!accepted101 && !accepted102)
                .as("한 자리에 두 학생이 모두 실패할 수 없다.")
                .isFalse();

        long acceptedStudentId = accepted101 ? 101L : 102L;
        assertThat(remaining).isZero();
        assertThat(studentIds).containsExactly(acceptedStudentId);
    }

    @Test
    void twoStudentsApplyForTheLastSeat() throws Exception {
        assertThat(remaining()).as("시작 전 잔여석 · 필요하면 ./gradlew resetLab").isEqualTo(1);
        assertThat(studentIds()).as("시작 전 신청 명단").isEmpty();

        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> apply(101));
            var b = pool.submit(() -> apply(102));
            boolean accepted101 = a.get(30, TimeUnit.SECONDS);
            boolean accepted102 = b.get(30, TimeUnit.SECONDS);
            assertThat(reads.connections).as("서로 다른 MySQL 연결").hasSize(2);

            int remaining = remaining();
            List<Long> studentIds = studentIds();
            System.out.printf("최종 잔여석 %d · 신청 명단 %s%n", remaining, studentIds);
            verifyCapacity(accepted101, accepted102, remaining, studentIds);
        }
    }

    private boolean apply(long studentId) {
        Thread.currentThread().setName("학생 " + studentId);
        boolean accepted = service.enroll(1L, studentId);
        System.out.printf("학생 %d · %s%n", studentId, accepted ? "신청 성공" : "신청 거절");
        return accepted;
    }

    private int remaining() {
        return db.queryForObject("select remaining from course where id = 1", Integer.class);
    }

    private List<Long> studentIds() {
        return db.queryForList("select student_id from enrollment where course_id = 1 order by id", Long.class);
    }

    // 이 테스트에서만 두 요청이 각각 강좌를 다 읽을 때까지 서비스로 돌아가지 않는다.
    @Aspect
    static class AfterCourseRead {
        @Autowired JdbcTemplate db;
        private final CyclicBarrier bothRead = new CyclicBarrier(2);
        private final Set<Long> connections = ConcurrentHashMap.newKeySet();

        // 03에서 신청용 조회에 락을 붙여도 02는 기존 일반 조회로 재현한다.
        @Around("execution(* lab.CourseRepository.findForEnrollmentById(..))")
        public Optional<Course> waitForBoth(ProceedingJoinPoint call) throws Exception {
            var courses = (CourseRepository) call.getThis();
            var result = courses.findById((Long) call.getArgs()[0]);
            Course course = result.orElseThrow();
            long connection = db.queryForObject("select connection_id()", Long.class);
            connections.add(connection);
            System.out.printf("%s · 연결 %d · 최초 잔여석 %d%n",
                    Thread.currentThread().getName(), connection, course.getRemaining());
            bothRead.await(10, TimeUnit.SECONDS);
            return result;
        }
    }
}
