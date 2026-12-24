# results go to their own throwaway branch, so they can be read without the artifact store
set -e; d=$(mktemp -d); cp -r "$2"/. "$d"; cd "$d"; git init -q -b out; git config user.name github-actions; git config user.email github-actions@users.noreply.github.com
git add -A; git commit -qm "lab results $1"; git push -qf "https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}" out:marsam-out-$1
