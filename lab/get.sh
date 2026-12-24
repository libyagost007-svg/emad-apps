# sources and models that are too big for the repository, each at one exact version and checked
set -e
J=app/src/main/cpp/libjpeg-turbo; git clone -q --depth 1 --branch 3.1.2 https://github.com/libjpeg-turbo/libjpeg-turbo $J
test "$(git -C $J rev-parse HEAD)" = 4e151a4ad91001b3aa8c2ece2205c15f487ce320
[ -f lab/models.sha256 ] && sha256sum -c lab/models.sha256; echo "sources ready"
