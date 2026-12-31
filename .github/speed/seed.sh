# يتشغّل داخل measure.sh وsearchtest.sh: بيانات مخترعة، على المحاكي بس (يحتاج adb root)
T0=$(date +%s)
probe -e mode seed -e contacts "${CONTACTS:-4000}" -e messages "${MESSAGES:-40000}" -e kind "${KIND:-search}"
adb root; sleep 3; adb wait-for-device
SQL=$(adb shell 'ls /data/media/0/Android/data/ly.emad.rasaili/files/seed.sql' | tr -d '\r'); echo "sql: $SQL"
cat > seed-device.sh <<'X'
DB=/data/user/0/com.android.providers.telephony/databases/mmssms.db
T=/data/local/tmp; cd $T
sqlite3 $DB "select sql||';' from sqlite_master where type='trigger' and tbl_name='sms';" > trg.sql
sqlite3 $DB "select 'DROP TRIGGER '||name||';' from sqlite_master where type='trigger' and tbl_name='sms';" > drop.sql
echo "triggers: $(wc -l < drop.sql)"
( echo ".timeout 20000"; echo "BEGIN IMMEDIATE;"; cat drop.sql; cat "$1"
  echo "UPDATE threads SET message_count=(SELECT count(*) FROM sms WHERE thread_id=threads._id), date=ifnull((SELECT max(date) FROM sms WHERE thread_id=threads._id),0), snippet=(SELECT body FROM sms WHERE thread_id=threads._id ORDER BY date DESC LIMIT 1), read=1;"
  cat trg.sql; echo "COMMIT;" ) > all.sql
sqlite3 $DB < all.sql; echo "sqlite exit $?"
echo "in db: $(sqlite3 $DB 'select count(*) from sms') messages, triggers back: $(sqlite3 $DB "select count(*) from sqlite_master where type='trigger' and tbl_name='sms'")"
rm -f all.sql trg.sql drop.sql
X
adb push seed-device.sh /data/local/tmp/ >/dev/null; adb shell sh /data/local/tmp/seed-device.sh "$SQL"
adb shell killall com.android.phone 2>/dev/null; # مزوّد الرسائل يعيد فتح القاعدة، والشريحة تاخذ ثواني لين تجهز
SEEN=0; for i in 1 2 3 4 5 6 7 8; do sleep 4; SEEN=$(probe -e mode counts | grep -oE "^messages [0-9]+" | grep -oE "[0-9]+"); [ "${SEEN:-0}" -ge "${MESSAGES:-40000}" ] && break; done
[ "${SEEN:-0}" -ge "${MESSAGES:-40000}" ] && echo "PASS: the app sees $SEEN messages" || echo "FAIL: the app sees only ${SEEN:-0} messages" | tee -a probe.txt
echo "seeded in $(( $(date +%s) - T0 )) s"
