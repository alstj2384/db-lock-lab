package redislock;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import twoservers.LabHttp;

import java.time.Duration;

@SpringBootApplication
public class RedisSeatServer {
    @Bean(destroyMethod = "shutdown")
    RedissonClient redisson() {
        Config config = new Config();
        config.setThreads(2).setNettyThreads(2);
        config.useSingleServer().setAddress("redis://127.0.0.1:6381")
                .setConnectionMinimumIdleSize(1).setConnectionPoolSize(4);
        return Redisson.create(config);
    }

    public static void main(String[] args) throws Exception {
        String server = args[0];
        long courseB = Long.parseLong(args[1]);
        boolean noLock = Boolean.parseBoolean(args[2]);
        try (var context = SpringApplication.run(RedisSeatServer.class,
                "--spring.sql.init.mode=always", "--spring.sql.init.schema-locations=classpath:seat11-schema.sql",
                "--spring.jpa.show-sql=false", "--logging.level.org.hibernate.orm.jdbc.bind=OFF")) {
            var service = context.getBean(RedisEnrollment.class);
            var watch = context.getBean(RedisObservation.class);
            var db = context.getBean(JdbcTemplate.class);
            var probe = context.getBean(RedissonClient.class).<String>getBucket("probe11:" + System.getenv("SEAT_RUN"));
            LabHttp.serve(path -> switch (path) {
                case "/db" -> db.queryForObject("select concat(@@server_uuid, '/', database())", String.class);
                case "/probe" -> { probe.set(server, Duration.ofSeconds(30)); yield "ok"; }
                case "/verify" -> {
                    if (!"A".equals(probe.getAndDelete())) throw new IllegalStateException("Redis 공유 확인 실패");
                    yield "같은 Redis 확인 · A가 쓴 값을 B에서 읽음";
                }
                case "/prepare" -> {
                    context.getBean(TransactionTemplate.class).executeWithoutResult(status -> {
                        db.update("delete from enrollment_11 where course_id in (1,2)");
                        db.update("insert into course_11 values (1,1),(2,1) on duplicate key update remaining=1");
                    });
                    yield "ok";
                }
                case "/enroll/101" -> service.enroll(server, 101, 1, noLock).name();
                case "/enroll/102" -> service.enroll(server, 102, courseB, noLock).name();
                case "/paused" -> Boolean.toString(watch.paused());
                case "/observe" -> watch.evidence();
                case "/resume" -> { watch.resume(); yield "ok"; }
                case "/lockState" -> server + " · " + watch.lockState();
                case "/state" -> String.join(" / ", db.queryForList("""
                        select concat('강좌 ', c.id, ' 잔여석 ', c.remaining, ' · 신청 명단 [',
                            coalesce(group_concat(e.student_id order by e.student_id), ''), ']')
                        from course_11 c left join enrollment_11 e on e.course_id=c.id
                        where c.id in (1,2) group by c.id, c.remaining order by c.id
                        """, String.class));
                default -> throw new IllegalArgumentException(path);
            }, watch::resume);
        }
    }
}
