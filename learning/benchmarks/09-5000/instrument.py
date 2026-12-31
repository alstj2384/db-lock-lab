"""Patch only a disposable copy of the 09 experiment in src."""
from pathlib import Path
p = Path("src/test/java/optimistic/PopularSeatTest.java")
s = p.read_text()
def swap(a,b):
    global s
    assert s.count(a)==1, a
    s=s.replace(a,b)
swap('classes = OptimisticSeatTest.Config.class', 'classes = {OptimisticSeatTest.Config.class, PopularSeatTest.PoolConfig.class}')
swap('class PopularSeatTest {','''class PopularSeatTest {
    @org.springframework.boot.test.context.TestConfiguration
    static class PoolConfig {
        @org.springframework.context.annotation.Bean
        TimedPool dataSource(org.springframework.boot.autoconfigure.jdbc.DataSourceProperties props) {
            var ds = new TimedPool();
            ds.setJdbcUrl(props.getUrl());
            ds.setUsername(props.getUsername());
            ds.setPassword(props.getPassword());
            ds.setMaximumPoolSize(20);
            return ds;
        }
    }
    static final ThreadLocal<long[]> meter = new ThreadLocal<>();
    static class TimedPool extends com.zaxxer.hikari.HikariDataSource {
        @Override public java.sql.Connection getConnection() throws java.sql.SQLException {
            long[] m = meter.get();
            if (m == null) return super.getConnection();
            long t = System.nanoTime();
            try { return super.getConnection(); }
            finally { m[0] += System.nanoTime()-t; m[1]++; }
        }
    }
    int round;
    record Sample(Result result, long dispatch, long acquire, long calls) {}
''')
swap('rangeClosed(101, 120)','rangeClosed(101, 5100)')
swap('''        try (var pool = Executors.newFixedThreadPool(STUDENTS.size())) {''','''        java.nio.file.Files.writeString(java.nio.file.Path.of("samples.csv"),
                "n,round,plan,student,result,retries,dispatch_ns,request_ns,acquire_ns,calls\\n");
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {''')
swap('runRound(plan, pool, false);','runRound(plan, pool, false, 5000);')
swap('for (Plan plan : plans) samples.get(plan).addAll(runRound(plan, pool, last));','''round = i+1;
                for (Plan plan : plans) {
                    runRound(plan, pool, false, 20);
                    samples.get(plan).addAll(runRound(plan, pool, last, 5000));
                }''')
swap('%d회 × 20명','%d회 × 5000명')
swap('ExecutorService pool, boolean show)', 'ExecutorService pool, boolean show, int n)')
s=s[:s.index('        var start = new CyclicBarrier')] + '''        var ready = new CountDownLatch(n);
        var gate = new CountDownLatch(1);
        var release = new java.util.concurrent.atomic.AtomicLong();
        var futures = new ArrayList<Future<Sample>>();
        for (long student : STUDENTS.subList(0,n)) {
            futures.add(pool.submit(() -> {
                long[] metrics = new long[2];
                meter.set(metrics);
                ready.countDown();
                gate.await();
                long dispatch = System.nanoTime() - release.get();
                Result r = request(plan, student, changes);
                meter.remove();
                return new Sample(r, dispatch, metrics[0], metrics[1]);
            }));
        }
        try { assertThat(ready.await(60, TimeUnit.SECONDS)).isTrue(); }
        finally { release.set(System.nanoTime()); gate.countDown(); }
        var results = new ArrayList<Result>();
        StringBuilder csv = new StringBuilder();
        for (var future : futures) {
            Sample a = future.get(120, TimeUnit.SECONDS);
            Result r = a.result();
            results.add(r);
            csv.append(n).append(',').append(round).append(',').append(plan).append(',')
                .append(r.student()).append(',').append(r.outcome()).append(',').append(r.retries())
                .append(',').append(a.dispatch()).append(',').append(r.nanos()).append(',')
                .append(a.acquire()).append(',').append(a.calls()).append('\\n');
        }
        if (round>0) java.nio.file.Files.writeString(java.nio.file.Path.of("samples.csv"),
                csv, java.nio.file.StandardOpenOption.APPEND);
''' + s[s.index('        int remaining = db.queryForObject'):]
swap('        return results;', '''        System.out.printf("CHECK,%d,%d,%s,%d,%d,%d,%d%n",n,round,plan,remaining,
            roster.size(),count(results, Outcome.CONFLICT),results.stream().mapToInt(Result::retries).sum());
        return results;''')
p.write_text(s)
with open('build.gradle','a') as f:
    f.write("""
tasks.named('popularSeat') {
    systemProperty 'jdk.virtualThreadScheduler.parallelism', '40'
    maxHeapSize = '768m'
}
""")
