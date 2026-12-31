package optimistic;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import optimistic.SeatModel.Course;
import optimistic.SeatModel.Enrollment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "lab.popularSeat", matches = "true")
@SpringBootTest(classes = OptimisticSeatTest.Config.class, properties = {
        "spring.sql.init.mode=always", "spring.sql.init.schema-locations=classpath:seat-schema.sql",
        "spring.datasource.hikari.maximum-pool-size=20", "spring.jpa.show-sql=false",
        "logging.level.org.hibernate.orm.jdbc.bind=OFF"
})
class PopularSeatTest {
    @PersistenceContext EntityManager em;
    @Autowired Courses courses;
    @Autowired Enrollments enrollments;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate db;

    // 이 메서드는 이미 한 트랜잭션 안에서 호출된다. 강좌는 항상 존재한다.
    // 세 방식에서 같은 엔티티를 사용하므로 직접 실행하는 SQL도 version을 증가시킨다.
    private boolean conditional(long courseId, long studentId, AtomicInteger changes) {
        int changed = em.createNativeQuery("""
                update course_07 set remaining = remaining - 1, version = version + 1
                where id = :id and remaining > 0
                """).setParameter("id", courseId).executeUpdate();
        changes.addAndGet(changed); // 측정용. 판단에는 이 요청의 changed만 사용한다.

        // TODO 09 · changed에 따라 신청 내역 저장 여부와 반환값을 결정하자.
        // changed 결과에 여러 의미가 내포된 거 아닐까?
        // 변경 행이 존재한다 -> 선점에 성공했다.
        // 변경 행이 없다 -> 선점에 실패했다 또는 자리가 없다. 이걸 구분해야할까
        if(changed == 0){
            // 신청 내역을 저장하지 않는다. 그렇다고 false는 아니다. 충돌이 발생한 것이므로.
            // 예외를 터트리는게 맞을까?
            return false;
        }
        // 대기 선점에 성공
        enrollments.save(new Enrollment(courseId, studentId));
        return true;
    }

    // 03과 07의 조회 방식만 바꾼다. 한 번의 시도는 항상 하나의 트랜잭션이다.
    private boolean attempt(Plan plan, long studentId, AtomicInteger changes) {
        long id = plan.courseId;
        if (plan == Plan.CONDITIONAL) return conditional(id, studentId, changes);
        Course course = plan == Plan.WRITE_LOCK
                ? em.find(Course.class, id, LockModeType.PESSIMISTIC_WRITE)
                : em.find(Course.class, id);
        if (course.remaining == 0) return false;
        course.remaining--;
        courses.flush();
        enrollments.save(new Enrollment(id, studentId));
        return true;
    }

    // 한도는 최초 시도를 제외한 횟수다. 각 방식의 마지막 명단은 MySQL에 남긴다.
    enum Plan {
        CONDITIONAL(9, "조건부 UPDATE", 0), WRITE_LOCK(90, "비관적", 0),
        OPT_0(91, "낙관적+0", 0), OPT_1(92, "낙관적+1", 1),
        OPT_3(93, "낙관적+3", 3), OPT_5(94, "낙관적+5", 5);

        final long courseId;
        final String label;
        final int limit;
        Plan(long courseId, String label, int limit) {
            this.courseId = courseId;
            this.label = label;
            this.limit = limit;
        }
    }

    enum Outcome { SUCCESS, FULL, CONFLICT, ERROR }
    record Result(long student, Outcome outcome, int retries, long nanos, RuntimeException error) {}

    private Result request(Plan plan, long student, AtomicInteger changes) {
        long start = System.nanoTime();
        for (int retries = 0; ; retries++) {
            try {
                boolean ok = tx.execute(status -> attempt(plan, student, changes));
                return new Result(student, ok ? Outcome.SUCCESS : Outcome.FULL,
                        retries, System.nanoTime() - start, null);
            } catch (OptimisticLockingFailureException conflict) {
                if (retries < plan.limit) continue;
                return new Result(student, Outcome.CONFLICT, retries, System.nanoTime() - start, null);
            } catch (RuntimeException failure) {
                return new Result(student, Outcome.ERROR, retries, System.nanoTime() - start, failure);
            }
        }
    }

    static final int SEATS = 10;
    static final List<Long> STUDENTS = LongStream.rangeClosed(101, 120).boxed().toList();

    @Test
    void popularCourse() throws Exception {
        boolean compare = Boolean.getBoolean("lab.compare");
        var plans = new ArrayList<>(compare ? List.of(Plan.values()) : List.of(Plan.CONDITIONAL));
        var samples = new java.util.EnumMap<Plan, List<Result>>(Plan.class);
        plans.forEach(plan -> samples.put(plan, new ArrayList<>()));
        tx.executeWithoutResult(status -> STUDENTS.forEach(id -> db.update(
                "insert into student_07 (id) values (?) on duplicate key update id = student_07.id", id)));

        try (var pool = Executors.newFixedThreadPool(STUDENTS.size())) {
            // 비교할 때만 방식별 예열 1회 후 순서를 회전해 각 방식이 한 번씩 먼저 실행된다.
            if (compare) for (Plan plan : plans) runRound(plan, pool, false);
            for (int i = 0; i < plans.size(); i++) {
                boolean last = i == plans.size() - 1;
                for (Plan plan : plans) samples.get(plan).addAll(runRound(plan, pool, last));
                Collections.rotate(plans, 1);
            }
        }
        System.out.printf("집계 · 방식별 %d회 × 20명 · 시간은 요청 시작부터 최종 응답까지%n", plans.size());
        samples.forEach(this::report);
    }

    private List<Result> runRound(Plan plan, ExecutorService pool, boolean show) throws Exception {
        tx.executeWithoutResult(status -> {
            db.update("delete from enrollment_07 where course_id=?", plan.courseId);
            db.update("delete from course_07 where id=?", plan.courseId);
            db.update("insert into course_07 (id, remaining) values (?, ?)", plan.courseId, SEATS);
        });

        var changes = new AtomicInteger();
        var start = new CyclicBarrier(STUDENTS.size());
        var futures = new ArrayList<Future<Result>>();
        for (long student : STUDENTS) {
            futures.add(pool.submit(() -> {
                start.await(15, TimeUnit.SECONDS);
                return request(plan, student, changes);
            }));
        }
        var results = new ArrayList<Result>();
        for (var future : futures) results.add(future.get(60, TimeUnit.SECONDS));

        int remaining = db.queryForObject("select remaining from course_07 where id=?", Integer.class, plan.courseId);
        var roster = db.queryForList("select student_id from enrollment_07 where course_id=? order by student_id",
                Long.class, plan.courseId);
        var accepted = results.stream().filter(r -> r.outcome == Outcome.SUCCESS).map(Result::student).toList();
        String state = "강좌 %d · %s · 잔여석 %d · 명단 %s".formatted(plan.courseId, plan.label, remaining, roster);
        if (show) {
            System.out.println(state);
            if (plan == Plan.CONDITIONAL) System.out.println("조건부 UPDATE · 변경 행 합계 " + changes.get());
        }
        var errors = results.stream().filter(r -> r.outcome == Outcome.ERROR).toList();
        if (!errors.isEmpty()) throw new AssertionError(state + " · 오류 " + errors.size() + "건", errors.getFirst().error);
        assertThat(roster).as(state).doesNotHaveDuplicates().containsExactlyElementsOf(accepted);
        assertThat(remaining).as(state).isNotNegative().isEqualTo(SEATS - roster.size());
        if (remaining > 0) assertThat(count(results, Outcome.FULL)).as(state).isZero();
        if (plan == Plan.CONDITIONAL) assertThat(changes.get()).as(state).isEqualTo(roster.size());
        if (plan == Plan.CONDITIONAL || plan == Plan.WRITE_LOCK) {
            assertThat(count(results, Outcome.CONFLICT)).as(state).isZero();
            assertThat(remaining).as(state).isZero();
        }
        return results;
    }

    private long count(List<Result> results, Outcome outcome) {
        return results.stream().filter(r -> r.outcome == outcome).count();
    }

    private void report(Plan plan, List<Result> results) {
        var times = results.stream().mapToLong(Result::nanos).sorted().toArray();
        int n = times.length;
        int retries = results.stream().mapToInt(Result::retries).sum();
        long successes = count(results, Outcome.SUCCESS);
        System.out.printf("%s · 성공 %d/%d (%.1f%%) · 마감 %d · 충돌 종료 %d · 오류 %d · 총 재시도 %d · 총 시도 %d · 응답 p50 %.2f ms / p95 %.2f ms%n",
                plan.label, successes, n, 100.0 * successes / n, count(results, Outcome.FULL),
                count(results, Outcome.CONFLICT), count(results, Outcome.ERROR), retries, n + retries,
                times[(n - 1) / 2] / 1e6, times[(int) Math.ceil(n * .95) - 1] / 1e6);

        for (int i = 0; i <= plan.limit; i++) {
            int retry = i;
            long reached = results.stream().filter(r -> r.retries >= retry).count();
            if (reached == 0) break;
            long won = results.stream().filter(r -> r.retries == retry && r.outcome == Outcome.SUCCESS).count();
            System.out.printf("  %s · 성공/해당 시도 진입 %d/%d (%.1f%%)%n",
                    i == 0 ? "최초" : "재시도 " + i, won, reached, 100.0 * won / reached);
        }
    }
}
