package twoservers;

import jakarta.persistence.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class SeatService {
    private final Object monitor = new Object();
    private final TransactionTemplate tx;
    private final Observation observation;
    @PersistenceContext private EntityManager em;

    SeatService(TransactionTemplate tx, Observation observation) {
        this.tx = tx;
        this.observation = observation;
    }

    boolean enroll(long studentId, boolean dbLock) {
        if (dbLock) return inTransaction(studentId, LockModeType.PESSIMISTIC_WRITE);
        return withLocalLock(studentId);
    }

    private boolean withLocalLock(long studentId) {
        // TODO 10 · monitor와 synchronized를 사용해 한 번에 한 요청만 통과시키자.
        synchronized (monitor){
            // 아래 호출이 끝나면 커밋 또는 롤백까지 끝난다.
            return inTransaction(studentId, LockModeType.NONE);
        }
    }

    private boolean inTransaction(long studentId, LockModeType mode) {
        return tx.execute(status -> {
            observation.beforeRead(studentId);
            Course course = em.find(Course.class, 1L, mode);
            observation.afterRead(studentId, course.remaining);
            if (course.remaining == 0) return false;
            course.remaining--;
            em.persist(new Enrollment(studentId));
            return true;
        });
    }
}

@Entity
@Table(name = "course_10")
class Course {
    @Id Long id;
    int remaining;
}

@Entity
@Table(name = "enrollment_10")
class Enrollment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    Long courseId;
    Long studentId;

    protected Enrollment() {}
    Enrollment(long studentId) {
        this.courseId = 1L;
        this.studentId = studentId;
    }
}
