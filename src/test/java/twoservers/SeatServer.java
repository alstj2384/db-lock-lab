package twoservers;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.jdbc.core.JdbcTemplate;

// twoServers가 실행하는 독립적인 Spring JVM 한 대. HTTP 작업 스레드는 요청마다 따로 사용한다.
@SpringBootApplication
public class SeatServer {
    public static void main(String[] args) throws Exception {
        try (var context = SpringApplication.run(SeatServer.class,
                "--spring.sql.init.mode=always", "--spring.sql.init.schema-locations=classpath:seat10-schema.sql",
                "--spring.jpa.show-sql=false", "--logging.level.org.hibernate.orm.jdbc.bind=OFF")) {
            var service = context.getBean(SeatService.class);
            var watch = context.getBean(Observation.class);
            var db = context.getBean(JdbcTemplate.class);
            boolean dbLock = Boolean.parseBoolean(args[0]);
            LabHttp.serve(path -> switch (path) {
                case "/enroll/101", "/enroll/102" -> {
                    long id = path.endsWith("101") ? 101 : 102;
                    watch.entered(id);
                    yield Boolean.toString(service.enroll(id, dbLock));
                }
                case "/db" -> db.queryForObject("select concat(@@server_uuid, '/', database())", String.class);
                case "/paused" -> Boolean.toString(watch.paused());
                case "/observe" -> watch.evidence();
                case "/resume" -> { watch.resume(); yield "ok"; }
                case "/state" -> db.queryForObject("""
                        select concat('잔여석 ', c.remaining, ' · 신청 명단 [',
                            coalesce(group_concat(e.student_id order by e.student_id), ''), ']')
                        from course_10 c left join enrollment_10 e on e.course_id=c.id
                        where c.id=1 group by c.id, c.remaining
                        """, String.class);
                case "/prepare" -> {
                    context.getBean(org.springframework.transaction.support.TransactionTemplate.class)
                            .executeWithoutResult(status -> {
                                db.update("delete from enrollment_10 where course_id=1");
                                db.update("insert into course_10 values(1,1) on duplicate key update remaining=1");
                            });
                    yield "ok";
                }
                default -> throw new IllegalArgumentException(path);
            }, watch::resume);
        }
    }
}
