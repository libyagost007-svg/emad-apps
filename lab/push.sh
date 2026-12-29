set -e; d=$(mktemp -d); cp -r "$2"/. "$d"; cd "$d"; git init -q -b out; git config user.name github-actions; git config user.email github-actions@users.noreply.github.com
git add -A; git commit -qm "results $1"; git push -qf "https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}" out:$GITHUB_REF_NAME-out-$1
