package lab;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class LabApplication {
    public static void main(String[] args) {
        if (args.length != 1 || !("101".equals(args[0]) || "102".equals(args[0]))) {
            throw new IllegalArgumentException("학생 번호 101 또는 102를 입력하세요.");
        }
        long studentId = Long.parseLong(args[0]);
        try (var context = SpringApplication.run(LabApplication.class, args)) {
            var service = context.getBean(EnrollmentService.class);
            boolean accepted = service.enroll(1L, studentId);
            System.out.printf("강좌 1 · 학생 %d · %s%n", studentId, accepted ? "신청 성공" : "신청 거절");
        }
    }
}
