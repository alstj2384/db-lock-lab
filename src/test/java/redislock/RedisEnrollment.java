package redislock;

import jakarta.persistence.*;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.TimeUnit;

@Service
class RedisEnrollment {
    // TODO 11-1 · 이 한 줄만 수정하고 ./gradlew redisKeys 로 비교한다.
    // 같은 규칙으로 키를 만드는 데 서버 이름, 학생 번호, 강좌 번호 중 무엇이 필요할까?
    static String lockKey(String server, long studentId, long courseId) {
        return "lab11:" + courseId;
    }

    enum Result { SUCCESS, FULL, LOCK_TIMEOUT }

    Result enroll(String server, long studentId, long courseId, boolean noLock) throws InterruptedException {
        if (noLock) return inTransaction(studentId, courseId);

        String key = lockKey(server, studentId, courseId);
        RLock lock = redis.getLock(key);
        watch.attempt(lock, studentId);

        // TODO 11-2 · 최대 10초 동안 획득을 시도한다. 획득 실패와 매진을 구별한다.
        boolean acquired = lock.tryLock(10, TimeUnit.SECONDS);
        try{
            if(acquired){
                // TODO 11-3 · 획득한 경우에만 inTransaction(studentId, courseId)를 호출한다.
                return inTransaction(studentId, courseId);
            }
            return Result.LOCK_TIMEOUT;
        } finally {
            // 예외가 발생해도 획득한 잠금을 해제한다.
            if(acquired) {
                lock.unlock();
            }
        }
    }

    // 이 호출이 끝나면 커밋 또는 롤백이 끝난다. 두 비교 조건 모두 같은 일반 조회를 쓴다.
    private Result inTransaction(long studentId, long courseId) {
        return tx.execute(status -> {
            watch.beforeRead(studentId);
            Course course = em.find(Course.class, courseId);
            watch.afterRead(studentId, course.remaining);
            if (course.remaining == 0) return Result.FULL;
            course.remaining--;
            em.persist(new Enrollment(courseId, studentId));
            return Result.SUCCESS;
        });
    }

    private final RedissonClient redis;
    private final TransactionTemplate tx;
    private final RedisObservation watch;
    @PersistenceContext private EntityManager em;

    RedisEnrollment(RedissonClient redis, TransactionTemplate tx, RedisObservation watch) {
        this.redis = redis;
        this.tx = tx;
        this.watch = watch;
    }
}

@Entity
@Table(name = "course_11")
class Course {
    @Id Long id;
    int remaining;
}

@Entity
@Table(name = "enrollment_11")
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
