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

    // 05에서는 기존에 신청한 강좌까지 모두 3학점이다.
    static final int COURSE_CREDITS = 3;
    static final int MAX_CREDITS = 18;

    // TODO 05 · 처음에는 그대로 실행한다. 이후 두 규칙을 함께 지키도록
    // 이 메서드에서 잠글 대상과 검사 순서를 직접 정한다.
    @Transactional
    public boolean enrollWithinCreditLimit(long courseId, long studentId) {
        Course course = courses.findForEnrollmentById(courseId).orElseThrow();
        // 학생 레코드에 베타락 수행
        Student student = students.findForEnrollmentById(studentId).orElseThrow();

        // 메서드 진입점에서 베타락을 수행하므로, 요청 B에서는 대기해야 한다.

        long currentCredits = enrollments.countByStudentId(studentId) * COURSE_CREDITS;
        // 해당 메서드가 아닌 enrollment를 추가하는 경로가 존재하면 결과가 달라질 수 있지만, 해당 메서드가 수강을 신청하는
        // 단일 진입점이라면 해당 집계 결과는 해당 메서드가 끝날 때까진 변하지 않는다.

        if (currentCredits + COURSE_CREDITS > MAX_CREDITS) {
            return false;
        }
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
