package lab;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EnrollmentService {
    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;

    @Value("${lab.fail-before-insert:false}")
    private boolean failBeforeInsert;

    public EnrollmentService(CourseRepository courses, EnrollmentRepository enrollments) {
        this.courses = courses;
        this.enrollments = enrollments;
    }

    @Transactional
    public boolean enroll(long courseId, long studentId) {
        Course course = courses.findById(courseId).orElseThrow(() -> new IllegalArgumentException("강의가 존재하지 않습니다."));

        int remain = course.getRemaining();
        if(remain == 0){
            return false;
        }

        course.setRemaining(remain -1);

        // TODO 01. 신청 저장 전에 잔여석 UPDATE를 DB에 보내자. 트랜잭션은 그대로 유지한다.
        courses.flush();

        if (failBeforeInsert) {
            throw new SimulatedFailure();
        }

        enrollments.save(new Enrollment(courseId, studentId));
        return true;
    }

    static class SimulatedFailure extends RuntimeException {}
}
