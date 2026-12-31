"""Run after the isolated test succeeds. Argument is the temporary run directory."""
from pathlib import Path
import csv, sys, math, collections, gzip
data = Path(sys.argv[1])
plans = ('CONDITIONAL','WRITE_LOCK','OPT_0','OPT_1','OPT_3','OPT_5')
by_round = collections.defaultdict(list)
log = (data / 'compare.log').read_text()
assert 'BUILD SUCCESSFUL' in log
checks = {}
for line in log.splitlines():
    if line.strip().startswith('CHECK,'):
        _,n,r,p,left,count,conflicts,retries = line.strip().split(',')
        if r != '0':
            checks[int(n),p,int(r)] = tuple(map(int,(left,count,conflicts,retries)))
assert len(checks)==72
with (data / 'samples.csv').open() as f:
    for d in csv.DictReader(f):
        n,p,r = int(d['n']),d['plan'],int(d['round'])
        assert (n,p,r) in checks
        start,duration,acquire,calls,retries = (int(d[k]) for k in
            ('dispatch_ns','request_ns','acquire_ns','calls','retries'))
        assert 0 <= acquire <= duration and start >= 0 and calls == retries + 1
        assert d['result'] in ('SUCCESS','FULL','CONFLICT')
        by_round[n,p,r].append((int(d['student']),d['result'],retries,start+duration,acquire,start,duration))

def pct(series,q):
    return round(sorted(series)[math.ceil(q*len(series)/100)-1]/1e6,3)

def summarize(n,p,r,rows):
    c = collections.Counter(row[1] for row in rows)
    retries = sum(row[2] for row in rows)
    if r:
        assert sorted(row[0] for row in rows)==list(range(101,101+n))
        assert checks[n,p,r] == (10-c['SUCCESS'], c['SUCCESS'], c['CONFLICT'], retries)
    elapsed = [row[3] for row in rows]
    pool = [row[4] for row in rows]
    return dict(n=n,plan=p,round=r or 'ALL',success=c['SUCCESS'],full=c['FULL'],
        conflict=c['CONFLICT'],retries=retries,errors=c['ERROR'],
        p50_ms=pct(elapsed,50),p95_ms=pct(elapsed,95),p99_ms=pct(elapsed,99),
        max_ms=pct(elapsed,100),pool_p95_ms=pct(pool,95),
        pool_share_pct=round(100*sum(pool)/sum(elapsed),3),
        dispatch_p95_ms=pct([row[5] for row in rows],95),
        request_p95_ms=pct([row[6] for row in rows],95),
        success_p95_ms=pct([row[3] for row in rows if row[1]=='SUCCESS'],95),
        success_max_ms=pct([row[3] for row in rows if row[1]=='SUCCESS'],100),
        initial_success=sum(row[1]=='SUCCESS' and row[2]==0 for row in rows))
summaries = []
for n in (20,5000):
    for p in plans:
        combined = []
        for r in range(1,7):
            group = by_round[n,p,r]
            summaries.append(summarize(n,p,r,group))
            combined += group
        summaries.append(summarize(n,p,0,combined))
with (data/'summary.csv').open('w') as f:
    writer=csv.DictWriter(f,fieldnames=summaries[0],lineterminator='\n')
    writer.writeheader()
    writer.writerows(summaries)
with gzip.open(data/'samples.csv.gz','wb') as f:
    f.write((data/'samples.csv').read_bytes())
print('Validated',sum(len(x) for x in by_round.values()),'responses and',len(checks),'rounds')
