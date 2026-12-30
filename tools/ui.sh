#!/bin/bash
# joins the screens and copies the service core into the app
BAL='رصيد دَرب'   # what the balance is called on every screen: change it here alone
cd "$(dirname "$0")/.." && W=app/src/main/assets/www && cat app/ui/*.js | sed "s/@رصيد@/$BAL/g" > $W/ui.js && mkdir -p $W/core && cp server/src/{engine,reports,bots,store,sha,terms,wallet,iban,words,talk,call}.js $W/core/ && node --check $W/ui.js && wc -c $W/ui.js
