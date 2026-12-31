package lease;

import org.redisson.Redisson;
import org.redisson.config.Config;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import twoservers.LabHttp;

import java.time.Duration;

@SpringBootApplication
public class LeaseServer {
    public static void main(String[] args) throws Exception {
        String name = args[0];
        long student = name.equals("A") ? 101 : 102;
        boolean conditional = Boolean.parseBoolean(args[1]);
        boolean earlyUnlock = Boolean.parseBoolean(args[2]);
        Config config = new Config();
        config.setThreads(2).setNettyThreads(2);
        config.useSingleServer().setAddress("redis://127.0.0.1:6381")
                .setConnectionMinimumIdleSize(1).setConnectionPoolSize(4);
        try (var context = SpringApplication.run(LeaseServer.class,
                "--spring.sql.init.mode=always", "--spring.sql.init.schema-locations=classpath:seat12-schema.sql",
                "--logging.level.org.hibernate.orm.jdbc.bind=OFF")) {
            var redis = Redisson.create(config);
            try {
                var lock = redis.getLock("lab12:1");
                var probe = redis.<String>getBucket("probe12:" + System.getenv("SEAT_RUN"));
                var service = context.getBean(LeaseEnrollment.class);
                var pause = context.getBean(Pause.class);
                var db = context.getBean(JdbcTemplate.class);
                LabHttp.serve(path -> switch (path) {
                    case "/db" -> db.queryForObject("select concat(@@server_uuid, '/', database())", String.class);
                    case "/probe" -> { probe.set(name, Duration.ofSeconds(30)); yield "ok"; }
                    case "/verify" -> {
                        if (!"A".equals(probe.getAndDelete())) throw new IllegalStateException("Redis 공유 확인 실패");
                        yield "동일한 Redis 확인";
                    }
                    case "/prepare" -> {
                        if (lock.isLocked()) throw new IllegalStateException("lab12:1 사용 중");
                        context.getBean(TransactionTemplate.class).executeWithoutResult(status -> {
                            db.update("delete from enrollment_12 where course_id=1");
                            db.update("insert into course_12 values (1,1) on duplicate key update remaining=1");
                        });
                        yield "ok";
                    }
                    case "/enroll" -> service.enroll(student, lock, conditional, earlyUnlock);
                    case "/paused" -> pause.snapshot();
                    case "/resume" -> { pause.resume(); yield "ok"; }
                    case "/ttl" -> Long.toString(lock.remainTimeToLive());
                    case "/state" -> db.queryForObject("""
                            select concat('remaining=', c.remaining, ' · 학생 [',
                                coalesce(group_concat(e.student_id order by e.student_id), ''), ']')
                            from course_12 c left join enrollment_12 e on e.course_id=c.id
                            where c.id=1 group by c.id, c.remaining
                            """, String.class);
                    default -> throw new IllegalArgumentException(path);
                }, pause::resume);
            } finally {
                redis.shutdown();
            }
        }
    }
}
