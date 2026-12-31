package lease;

import jakarta.persistence.*;
import org.redisson.api.RLock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.TimeUnit;

@Service
class LeaseEnrollment {
    private final TransactionTemplate tx;
    private final Pause pause;
    @PersistenceContext private EntityManager em;

    LeaseEnrollment(TransactionTemplate tx, Pause pause) {
        this.tx = tx;
        this.pause = pause;
    }

    String enroll(long student, RLock lock, boolean conditional, boolean earlyUnlock) throws InterruptedException {
        boolean first = student == 101;
        // 12-1 · A만 자동 연장 없이 3초 동안 보유한다. 첫 인자 10은 획득 대기 한도다.
        boolean acquired = first && !earlyUnlock
                ? lock.tryLock(10, 3, TimeUnit.SECONDS)
                : lock.tryLock(10, TimeUnit.SECONDS);
        if (!acquired) throw new IllegalStateException("잠금 획득 실패");
        try {
            System.out.printf("학생 %d · 키 %s 획득 · TTL %d ms%n", student, lock.getName(), lock.remainTimeToLive());
            String result = tx.execute(status -> {
                long connection = ((Number) em.createNativeQuery("select connection_id()").getSingleResult()).longValue();
                Course course = em.find(Course.class, 1L);
                System.out.printf("학생 %d · MySQL %d · 조회 remaining=%d%n", student, connection, course.remaining);
                if (first && !earlyUnlock || !first && earlyUnlock) {
                    pause.afterRead(lock, course.remaining);
                    // TODO 12-1 · 재개 직후 acquired와 course.remaining을 한 줄에 출력해 보자.
                    System.out.println("잠금 현황: " + acquired + ", 좌석 현황: " + course.remaining);
                    // 추가 조회 없이 현재 객체의 값을 사용한다. 현재 잠금 소유 여부는 바로 앞 로그에 나온다.
                }

                // 두 경로 모두 같은 지점에서 멈춘다. 차감에 사용하는 값의 출처만 바꾼다.
                if (conditional) {
                    if (!claimSeat(course.id, student)) return "FULL";
                } else {
                    if (course.remaining == 0) return "FULL";
                    course.remaining--;
                }
                em.persist(new Enrollment(course.id, student));
                em.flush();
                if (first && earlyUnlock) {
                    // 12-3 · 의도적으로 잘못된 해제 위치. 만료 실험과 별도로 실행한다.
                    lock.unlock();
                    pause.beforeCommit(lock);
                }
                return "SUCCESS";
            });
            System.out.printf("학생 %d · COMMIT 완료 · %s%n", student, result);
            return result;
        } finally {
            // 실습에서 이미 만료되거나 직접 해제된 락의 unlock 예외로 DB 결과를 가리지 않는다.
            if (lock.isHeldByCurrentThread()) lock.unlock();
        }
    }

    // 12-2 · 09의 판정 방식. 이번 엔티티에는 version이 없다.
    // 이 경로에서 조회한 course는 관찰용이다. 벌크 UPDATE 뒤 그 객체를 수정하거나 다시 읽지 않는다.
    private boolean claimSeat(long courseId, long student) {
        int changed = em.createNativeQuery("""
                update course_12 set remaining = remaining - 1
                where id = :id and remaining > 0
                """).setParameter("id", courseId).executeUpdate();
        System.out.printf("학생 %d · 조건부 UPDATE changed=%d%n", student, changed);
        return changed == 1;
    }
}

@Entity
@Table(name = "course_12")
class Course {
    @Id Long id;
    int remaining;
}

@Entity
@Table(name = "enrollment_12")
class Enrollment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    Long courseId;
    Long studentId;
    protected Enrollment() {}
    Enrollment(long courseId, long studentId) {
        this.courseId = courseId;
        this.studentId = studentId;
    }
}
