package lab;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EnrollmentService {
    private final StudentRepository students;
    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;

    @Value("${lab.fail-before-insert:false}")
    private boolean failBeforeInsert;

    public EnrollmentService(CourseRepository courses, EnrollmentRepository enrollments,
                             StudentRepository students) {
        this.students = students;
        this.courses = courses;
        this.enrollments = enrollments;
    }

    @Transactional
    public boolean enroll(long courseId, long studentId) {
        Course course = courses.findForEnrollmentById(courseId).orElseThrow(() -> new IllegalArgumentException("강의가 존재하지 않습니다."));

        return register(courseId, studentId, course);
    }

    @Transactional
    public boolean enrollWithStudentLock(long courseId, long studentId) {
        students.findForEnrollmentById(studentId).orElseThrow();
        Course course = courses.findById(courseId).orElseThrow();
        return register(courseId, studentId, course);
    }

    private boolean register(long courseId, long studentId, Course course) {
        int remain = course.getRemaining();
        if(remain == 0){
            return false;
        }

        course.setRemaining(remain -1);
        courses.flush();

        if (failBeforeInsert) {
            throw new SimulatedFailure();
        }

        enrollments.save(new Enrollment(courseId, studentId));
        return true;
    }

    static class SimulatedFailure extends RuntimeException {}
}
