# results go to their own throwaway branch, so they can be read without the artifact store
set -e; d=$(mktemp -d); cp -r "$2"/. "$d"; cd "$d"; git init -q -b out; git config user.name github-actions; git config user.email github-actions@users.noreply.github.com
git add -A; git commit -qm "lab results $1"; for n in 1 2 3 4; do git push -qf "https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}" out:matn-out-vnew-$1 && exit 0; sleep $((n*6)); done
echo "::warning::the results of $1 could not be stored; the verdict of the tests stands"
