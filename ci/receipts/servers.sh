#!/bin/bash
# Local test servers with the published rules. No real account, no real data. usage: bash ci/receipts/servers.sh [folder with node_modules] [rules file]
D=${1:-/tmp/fb}; H=$(cd "$(dirname "$0")" && pwd); R=$(realpath "${2:-$H/live.rules}"); mkdir -p "$D" && cd "$D"
[ -d node_modules/firebase-tools ] || npm i --no-fund --no-audit firebase-tools@13 playwright-core@1.49 > npm.txt 2>&1
cp "$R" live.rules
echo '{"emulators":{"auth":{"port":9099,"host":"127.0.0.1"},"firestore":{"port":8080,"host":"127.0.0.1"},"ui":{"enabled":false},"singleProjectMode":false},"firestore":{"rules":"live.rules"}}' > firebase.json
nohup npx firebase emulators:start --only auth,firestore --project legal-9ff40 > emu.txt 2>&1 &
for i in $(seq 90); do curl -s --noproxy '*' http://127.0.0.1:9099/ > /dev/null && curl -s --noproxy '*' http://127.0.0.1:8080/ > /dev/null && exit 0; sleep 1; done; cat emu.txt; exit 1
