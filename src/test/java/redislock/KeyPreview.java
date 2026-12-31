package redislock;

public class KeyPreview {
    public static void main(String[] args) {
        System.out.println("두 실험에서 사용할 키 미리보기 · 각 실험은 A와 B의 요청 한 쌍");
        show("A", 101, 1);
        show("B", 102, 1);
        show("B", 102, 2);
    }

    private static void show(String server, long student, long course) {
        System.out.printf("서버 %s · 학생 %d · 강좌 %d → %s%n", server, student, course,
                RedisEnrollment.lockKey(server, student, course));
    }
}
