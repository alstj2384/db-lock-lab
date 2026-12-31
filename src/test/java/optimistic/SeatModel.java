package optimistic;

import jakarta.persistence.*;

// 07에서는 이 세 엔티티만 사용한다. 00~06의 매핑과 데이터는 그대로 둔다.
// TODO 07 · 마지막 한 자리를 지키려면 어떤 행의 변경을 알아야 할까?
// 아래 세 version 필드 중 하나를 골라 JPA의 버전 필드로 지정한다.
public class SeatModel {

    @Entity
    @Table(name = "student_07")
    public static class Student {
        @Id Long id;
        long version;
    }

    @Entity
    @Table(name = "course_07")
    public static class Course {
        @Id Long id;
        int remaining;
        @Version long version;
    }

    @Entity
    @Table(name = "enrollment_07")
    public static class Enrollment {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
        Long id;
        Long courseId;
        Long studentId;
        long version;

        protected Enrollment() {}

        Enrollment(Long courseId, Long studentId) {
            this.courseId = courseId;
            this.studentId = studentId;
        }
    }
}
