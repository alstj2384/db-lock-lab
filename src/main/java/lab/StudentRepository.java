package lab;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface StudentRepository extends Repository<Student, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Student> findForEnrollmentById(Long id);
}
