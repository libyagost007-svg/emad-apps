#!/bin/bash
# يبطّئ نت الهاتف الافتراضي من داخله (تبطيء المحاكي -netspeed ما يأثرش على الشبكة الجديدة):
# throttle.sh <كيلوبت في الثانية> ، أو throttle.sh off
adb root > /dev/null; sleep 2
for d in $(adb shell ls /sys/class/net | tr -d '\r'); do
  [ "$d" = lo ] && continue
  adb shell tc qdisc del dev $d ingress 2>/dev/null; adb shell tc qdisc del dev $d root 2>/dev/null
  [ "$1" = off ] && continue
  adb shell tc qdisc add dev $d handle ffff: ingress && adb shell tc filter add dev $d parent ffff: protocol all u32 match u32 0 0 police rate ${1}kbit burst 16k drop flowid :1 && echo "throttled $d to ${1}kbit"
  adb shell tc qdisc add dev $d root tbf rate ${1}kbit burst 16k latency 400ms 2>/dev/null
done
adb shell tc -s qdisc 2>/dev/null | head -20
