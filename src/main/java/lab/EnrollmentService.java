package lab;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EnrollmentService {
    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;

    public EnrollmentService(CourseRepository courses, EnrollmentRepository enrollments) {
        this.courses = courses;
        this.enrollments = enrollments;
    }

    @Transactional
    public boolean enroll(long courseId, long studentId) {
        // TODO 1. courses에서 courseId에 해당하는 강좌를 조회한다. 없는 강좌라면 예외를 던진다.
        Course course = courses.findById(courseId).orElseThrow(() -> new IllegalArgumentException("강의가 존재하지 않습니다."));

        // TODO 2. 남은 자리가 없으면 아무것도 변경하지 않고 false를 반환한다.
        int remain = course.getRemaining();
        if(remain == 0){
            return false;
        }

        // TODO 3. 한 자리를 차감하고 신청 내역을 저장한 뒤 true를 반환한다.
        course.setRemaining(remain -1);
        enrollments.save(new Enrollment(courseId, studentId));
        return true;
    }
}
