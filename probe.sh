#!/bin/bash
J=/data/local/tmp/s.dex
R="CLASSPATH=$J app_process /system/bin ly.emad.roam.SimShell"
sleep 15
adb push classes.dex $J >/dev/null
echo "### A services/features"
adb shell "service list | grep -E 'isub|econtroller|euicc'; pm list features | grep -i -E 'euicc|telephony.subscription'"
echo "### B once"
adb shell "$R once PING"; adb shell "$R once LIST"
echo "### C daemon survives adb session (setsid + trap HUP + cgroup escape)"
adb shell "cat > /data/local/tmp/d.sh <<'X'
trap '' HUP
for cg in /sys/fs/cgroup/cgroup.procs /acct/cgroup.procs /dev/cpuctl/cgroup.procs /dev/cpuset/cgroup.procs ; do echo \$\$ > \$cg 2>/dev/null && break ; done
exec </dev/null >/data/local/tmp/d.log 2>&1
CLASSPATH=$J exec app_process /system/bin ly.emad.roam.SimShell serve \$1
X
setsid sh /data/local/tmp/d.sh 2000 >/dev/null 2>&1 </dev/null & echo launched"
sleep 3
adb shell "ps -A -o PID,UID,NAME | grep -E 'app_process|main' | head; cat /data/local/tmp/d.log"
echo "### D calls through daemon (timed)"
SUB=$(adb shell "$R once LIST" | sed -E 's/^OK ([0-9]+)\|.*/\1/' | tr -d '\r')
echo "sub=$SUB"
for i in 1 2 3; do
  adb shell "t=\$(date +%s%N); $R call OFF $SUB; e=\$(date +%s%N); echo wall=\$(( (e-t)/1000000 ))ms"
  adb shell "$R call LIST"
  adb shell "t=\$(date +%s%N); $R call ON $SUB; e=\$(date +%s%N); echo wall=\$(( (e-t)/1000000 ))ms"
done
adb shell "$R call PING"
echo "### E pending intent + euicc call (no eUICC expected on emulator)"
adb shell "$R once OFF 99999"
echo "### F uid gate: restart daemon allowing only uid 10999, shell must be denied"
adb shell "$R call QUIT"; sleep 1
adb shell "setsid sh /data/local/tmp/d.sh 10999 >/dev/null 2>&1 </dev/null & echo relaunched"; sleep 3
adb shell "$R call PING"
adb shell "$R call OFF $SUB"; adb shell "$R once LIST"
echo "### G adb root / keys / tcp"
adb shell getprop ro.adb.secure; adb shell getprop service.adb.tcp.port; adb shell getprop ro.debuggable
adb root; sleep 3; adb wait-for-device; adb shell "id; ls -l /data/misc/adb/ 2>&1"
adb shell "netstat -tln 2>/dev/null || ss -tln" | head -20
adb unroot; sleep 3; adb wait-for-device; adb shell id
echo "### H daemon still alive after adbd restarts?"
adb shell "ps -A | grep app_process | head -3"
echo DONE
