package lab;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;

public interface CourseRepository extends JpaRepository<Course, Long> {
    // TODO 03 · 신청할 강좌를 읽으면서 쓰기용 비관적 락을 획득하도록 한 줄 추가한다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Course> findForEnrollmentById(Long id);
}
