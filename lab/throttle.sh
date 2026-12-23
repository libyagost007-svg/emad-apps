#!/bin/bash
# يبطّئ نت الهاتف الافتراضي: وكيل على الجهاز المضيف ينزّل بسرعة محددة، والهاتف يمر عليه (تبطيء المحاكي العادي ما يأثرش).
# throttle.sh <ك.ب في الثانية> ، أو throttle.sh off
D=$(cd "$(dirname "$0")" && pwd)
if [ "$1" = off ] || [ "$1" = 0 ]; then adb shell settings put global http_proxy :0; pkill -f tproxy.py; echo "network normal"; exit 0; fi
nohup python3 "$D/tproxy.py" "$1" 8899 > /tmp/tproxy.log 2>&1 &
sleep 2; cat /tmp/tproxy.log
adb shell settings put global http_proxy 10.0.2.2:8899
echo "phone proxy: $(adb shell settings get global http_proxy) at $1 KB/s"
