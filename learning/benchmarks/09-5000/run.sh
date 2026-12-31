#!/bin/bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
cd "$here/../../.."
work=$(mktemp -d /private/tmp/db-lab09-burst.XXXXXXXX)
echo "$work"
cp -R src gradle gradlew build.gradle settings.gradle "$work/"
cd "$work"
python3 "$here/instrument.py"
docker run -d --rm -p 127.0.0.1::3306 -e MYSQL_RANDOM_ROOT_PASSWORD=yes -e MYSQL_DATABASE=lock_lab -e MYSQL_USER=lab -e MYSQL_PASSWORD=lab mysql:8.4 > cid
cid=$(cat cid)
trap 'docker stop "$cid" >/dev/null' EXIT
port=$(docker port "$cid" 3306 | cut -d: -f2)
test -n "$port"; test "$port" != 3307
sed -i '' "s/:3307\//:$port\//" src/main/resources/application.properties
grep -F "jdbc:mysql://127.0.0.1:$port/lock_lab" src/main/resources/application.properties
for i in {1..50}; do
 if docker exec "$cid" sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" mysql -h127.0.0.1 -u"$MYSQL_USER" "$MYSQL_DATABASE" -e "SELECT version(),@@transaction_isolation"' 2>/dev/null; then break; fi
 sleep 1
done
./gradlew --offline popularSeat -Pcompare > compare.log 2>&1 || { tail -65 compare.log; exit 1; }
grep -E '총 시도|BUILD SUCCESSFUL' compare.log
python3 "$here/summarize.py" "$work"
echo "Results: $work/summary.csv and $work/samples.csv.gz"
