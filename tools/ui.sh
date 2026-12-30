#!/bin/bash
# joins the screens and copies the service core into the app
cd "$(dirname "$0")/.." && W=app/src/main/assets/www && cat app/ui/*.js > $W/ui.js && mkdir -p $W/core && cp server/src/{engine,reports,bots,store,sha,terms}.js $W/core/ && node --check $W/ui.js && wc -c $W/ui.js
