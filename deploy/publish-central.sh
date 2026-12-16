#!/usr/bin/env bash
# ============================================================================
# 把 bs-ui 发到 Maven Central（Central Publishing Portal）
# 配置在 gradle/publish.gradle，步骤和排错见 docs/publish-maven-central.md。Windows 上在 Git Bash 里跑。
#
#   deploy/publish-central.sh staging             ① 直接 PUT 到 OSSRH Staging API，传完转到 Portal
#   deploy/publish-central.sh pack                ② 只打包：build/central-bundle/bs-ui-<版本>.zip（不联网）
#   deploy/publish-central.sh upload <zip>        ② 把打好的 zip 传给 Publisher API
#   deploy/publish-central.sh bundle              ② = pack + upload
#   deploy/publish-central.sh status  <部署号>     查一个部署的状态
#   deploy/publish-central.sh release <部署号>    正式发布（发了就收不回）
#   deploy/publish-central.sh drop    <部署号>    丢弃一个还没发布的部署
#   deploy/publish-central.sh repos              ① 传完没拿到部署号时，列出还停在兼容层里的仓库
#
# 两种传法缺省都停在"通过校验、等人发布"（publishing_type=user_managed）：包传上去了，外面还下载不到；
# 到 Portal（https://central.sonatype.com/publishing）里点 Publish，或者跑 release，才真发。传完自动发：加 --auto。
#
# 账号：环境变量 CENTRAL_USER / CENTRAL_TOKEN（Portal 里生成的用户令牌）；没设就读
#       GRADLE_USER_HOME/gradle.properties（缺省 ~/.gradle/gradle.properties）里的 centralUser / centralToken。
#       签名钥匙 Gradle 也是从这个文件里读的（signingKey / signingPassword）。
# 版本：取 gradle.properties 里的 projectVersion；临时换一个就带环境变量 VERSION=0.4.16。
# 两条路选哪条：bundle 是 Portal 自己的接口，传一个文件就完事，官方更推荐；staging 是 bs-ui 发 0.3.2 用过的那条。
#
# 试脚本用的开关（平时不用管）：CENTRAL_PORTAL_URL / CENTRAL_OSSRH_URL / CENTRAL_STAGING_URL / CENTRAL_SNAPSHOT_URL
# 能把几个端点指到别处（比如本机的假服务器上）。
# ============================================================================
set -euo pipefail

NAMESPACE='cn.pingyuanren'          # Central 上验证过的 namespace（和 gdx-backend 共用）
# 要发布的模块，空格隔开。icon / emoji 两个资源模块**不发**（2026-12-16 定的）：中央仓库上的 0.3.2 和仓库里的逐个文件一样，
# core-all 往外发的时候依赖钉在那一版上（gradle.properties 的 assetsPublishedVersion）。
# 以后资源改了要重发：把 assets-icons assets-emoji 加回这一行，并把 assetsPublishedVersion 改成新版本号。
MODULES='common core bs-res assets-skin core-all'
# 和 MODULES 一一对应的 artifactId（打下载地址用）
ARTIFACTS='bs-ui-common bs-ui-core bs-ui-res bs-assets-skin bs-ui-core-all'
# bundle 那条路里包收哪些模块，是各模块 build.gradle 里的 ext.publishToCentral 说的，要和上面这两行对得上
PROJECT='bs-ui'
PORTAL="${CENTRAL_PORTAL_URL:-https://central.sonatype.com}"
OSSRH="${CENTRAL_OSSRH_URL:-https://ossrh-staging-api.central.sonatype.com}"

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

usage() { sed -n '3,/^# =*$/p' "${BASH_SOURCE[0]}" | sed '$d' | sed 's/^# \{0,1\}//'; }
die()   { echo "错误：$*" >&2; exit 1; }
info()  { echo "==> $*"; }

# ---------- 参数 ----------
AUTO=false
ARGS=()
for a in "$@"; do
  case "$a" in
    --auto) AUTO=true ;;
    -h|--help|help) usage; exit 0 ;;
    *) ARGS+=("$a") ;;
  esac
done
CMD="${ARGS[0]:-}"
if [ -z "$CMD" ]; then usage; exit 1; fi
ARG="${ARGS[1]:-}"

# properties 文件里的一个值（只认 key=value 这种简单写法）；文件不在、键不在都回空串
read_prop() {
  [ -f "$2" ] || return 0
  sed -n "s/^$1[[:space:]]*=[[:space:]]*//p" "$2" 2>/dev/null | tail -1 || true
}

VERSION_OVERRIDE="${VERSION:-}"
VERSION="${VERSION:-$(read_prop projectVersion gradle.properties)}"
[ -n "$VERSION" ] || die "gradle.properties 里没找到 projectVersion"
IS_SNAPSHOT=false; case "$VERSION" in *-SNAPSHOT) IS_SNAPSHOT=true ;; esac

# ---------- 账号 ----------
# 从环境变量来的话，待会儿也要转交给 Gradle（它只认 properties 文件或 -P）
CREDS_FROM_ENV=false
if [ -n "${CENTRAL_USER:-}" ] && [ -n "${CENTRAL_TOKEN:-}" ]; then
  CREDS_FROM_ENV=true
else
  PROPS="${GRADLE_USER_HOME:-$HOME/.gradle}/gradle.properties"
  CENTRAL_USER="$(read_prop centralUser "$PROPS")"
  CENTRAL_TOKEN="$(read_prop centralToken "$PROPS")"
fi
need_creds() {
  if [ -z "${CENTRAL_USER:-}" ] || [ -z "${CENTRAL_TOKEN:-}" ]; then
    die "没有 Central 的账号。设环境变量 CENTRAL_USER / CENTRAL_TOKEN，或者写进 \${GRADLE_USER_HOME}/gradle.properties 的 centralUser / centralToken"
  fi
}
bearer() { printf '%s:%s' "$CENTRAL_USER" "$CENTRAL_TOKEN" | base64 | tr -d '\r\n'; }

# http <METHOD> <URL> [curl 参数…]：回话放进 RESP，状态码放进 CODE
http() {
  local method="$1" url="$2"
  shift 2
  RESP="$(curl -sS -X "$method" -H "Authorization: Bearer $(bearer)" -w '\n%{http_code}' "$url" "$@")" \
    || die "请求失败（curl 退出码 $?）：$method $url"
  CODE="${RESP##*$'\n'}"
  RESP="${RESP%$'\n'*}"
}
# 从 stdin 的 JSON 里取一个字串值（不靠 python / jq）
json_field() { sed -n "s/.*\"$1\"[[:space:]]*:[[:space:]]*\"\([^\"]*\)\".*/\1/p" | head -1; }
win_path() { if command -v cygpath >/dev/null 2>&1; then cygpath -m "$1"; else echo "$1"; fi; }

gradle_args() {  # 版本覆盖、账号（环境变量来的时候）、试脚本用的端点
  GRADLE_ARGS=(-PcentralRelease=true)
  if [ -n "$VERSION_OVERRIDE" ]; then GRADLE_ARGS+=("-PprojectVersion=$VERSION"); fi
  if [ "$1" = staging ] && [ "$CREDS_FROM_ENV" = true ]; then
    GRADLE_ARGS+=("-PcentralUser=$CENTRAL_USER" "-PcentralToken=$CENTRAL_TOKEN")
  fi
  if [ -n "${CENTRAL_STAGING_URL:-}" ]; then GRADLE_ARGS+=("-PcentralStagingUrl=$CENTRAL_STAGING_URL"); fi
  if [ -n "${CENTRAL_SNAPSHOT_URL:-}" ]; then GRADLE_ARGS+=("-PcentralSnapshotUrl=$CENTRAL_SNAPSHOT_URL"); fi
}
module_tasks() {  # module_tasks <前缀> <后缀>：每个模块一项，放进 TASKS
  TASKS=()
  local m
  for m in $MODULES; do TASKS+=("$1$m$2"); done
}

print_state() {  # print_state <部署号> <状态>
  case "$2" in
    VALIDATED)
      echo "    已通过校验，还没发布。发布（收不回）：deploy/publish-central.sh release $1"
      echo "    或到 $PORTAL/publishing 里点 Publish；不想要了：deploy/publish-central.sh drop $1" ;;
    PUBLISHED)
      # 仓库路径里 group 的点要换成斜杠
      local m path_ns="${NAMESPACE//./\/}"
      for m in $ARTIFACTS; do echo "    已发布：https://repo1.maven.org/maven2/$path_ns/$m/$VERSION/"; done ;;
    FAILED)
      echo "    校验没过。Portal 说：$RESP" ;;
    *)
      echo "    状态：$2" ;;
  esac
}

# 把 Portal 上的部署等到"校验完"为止；--auto 的时候等到发完
wait_deployment() {
  local id="$1" state="" waited=0
  info "等 Portal 校验（部署号 $id）……"
  while true; do
    http POST "$PORTAL/api/v1/publisher/status?id=$id"
    [ "$CODE" = 200 ] || die "查状态没成（HTTP $CODE）：$RESP"
    state="$(printf '%s' "$RESP" | json_field deploymentState)"
    case "$state" in
      PENDING|VALIDATING|PUBLISHING)
        if [ "$waited" -ge 1800 ]; then
          die "等了 30 分钟还在 $state。过会儿再查：deploy/publish-central.sh status $id"
        fi
        sleep 10; waited=$((waited + 10)) ;;
      *) break ;;
    esac
  done
  echo "    ${waited} 秒后：$state"
  print_state "$id" "$state"
  if [ "$state" = FAILED ]; then exit 1; fi
}

# ---------- 命令 ----------
case "$CMD" in
  # ① ------------------------------------------------------------------------
  staging)
    need_creds
    gradle_args staging
    module_tasks ':' ':publishMavenJavaPublicationToCentralPortalRepository'
    info "PUT 到 OSSRH Staging API：$MODULES $VERSION"
    ./gradlew "${TASKS[@]}" "${GRADLE_ARGS[@]}"
    if [ "$IS_SNAPSHOT" = true ]; then
      info "快照版本直接进了 snapshot 仓库，不用再做什么："
      for m in $ARTIFACTS; do echo "    https://central.sonatype.com/repository/maven-snapshots/$NAMESPACE/$m/$VERSION/"; done
      exit 0
    fi
    PTYPE=user_managed; if [ "$AUTO" = true ]; then PTYPE=automatic; fi
    info "把兼容层里的仓库转成 Portal 的部署（publishing_type=$PTYPE）"
    http POST "$OSSRH/manual/upload/defaultRepository/$NAMESPACE?publishing_type=$PTYPE"
    ID="$(printf '%s' "$RESP" | json_field deploymentId)"
    if [ "$CODE" != 200 ] && [ "$CODE" != 201 ]; then
      echo "没转成（HTTP $CODE）：$RESP"
      echo "仓库可能还停在兼容层里，列出来看：deploy/publish-central.sh repos"
      exit 1
    fi
    if [ -z "$ID" ]; then
      echo "转过去了，但回话里没有部署号，到 $PORTAL/publishing 里看。回话：$RESP"
      exit 0
    fi
    wait_deployment "$ID" ;;

  repos)
    need_creds
    http GET "$OSSRH/manual/search/repositories?ip=any&profile_id=$NAMESPACE"
    echo "$RESP"
    echo
    echo "把列出来的某个仓库转成部署：curl -X POST -H \"Authorization: Bearer <令牌>\" \\"
    echo "    $OSSRH/manual/upload/repository/<key>?publishing_type=user_managed" ;;

  # ② ------------------------------------------------------------------------
  pack)
    if [ "$IS_SNAPSHOT" = true ]; then
      die "bundle 不收快照版本（$VERSION）：把 gradle.properties 里的 projectVersion 改成正式版本号，或者带 VERSION=0.2.12"
    fi
    gradle_args bundle
    ZIP="$ROOT/build/central-bundle/$PROJECT-$VERSION.zip"
    info "打包：build/central-bundle/$PROJECT-$VERSION.zip"
    # 汇总任务在根工程上：应用了 gradle/publish.gradle 的模块都会打进这同一个 zip
    ./gradlew centralBundle "${GRADLE_ARGS[@]}"
    if [ ! -f "$ZIP" ]; then die "没找到 $ZIP"; fi
    echo "包好了：$ZIP（$(du -h "$ZIP" | cut -f1)）。里面的文件："
    unzip -Z1 "$ZIP" | grep -v '/$' | grep -v '\.\(md5\|sha1\|sha256\|sha512\|asc\)$' | sed "s|$NAMESPACE/|    $NAMESPACE/|" ;;

  upload)
    need_creds
    if [ -z "$ARG" ]; then die "要给 zip 的路径：deploy/publish-central.sh upload <zip>"; fi
    if [ ! -f "$ARG" ]; then die "找不到 $ARG"; fi
    PTYPE=USER_MANAGED; if [ "$AUTO" = true ]; then PTYPE=AUTOMATIC; fi
    NAME="$(basename "$ARG" .zip)"
    info "上传 $NAME（publishingType=$PTYPE）"
    http POST "$PORTAL/api/v1/publisher/upload?name=$NAME&publishingType=$PTYPE" --form "bundle=@$(win_path "$ARG")"
    ID="$(printf '%s' "$RESP" | tr -d '\r\n')"
    if [ "$CODE" != 200 ] && [ "$CODE" != 201 ]; then
      die "上传没成（HTTP $CODE）：$RESP"
    fi
    case "$ID" in
      *[!0-9a-fA-F-]*|'') die "上传了，但回话不是部署号：$RESP" ;;
    esac
    wait_deployment "$ID" ;;

  bundle)
    FLAGS=(); if [ "$AUTO" = true ]; then FLAGS=(--auto); fi
    "$0" pack "${FLAGS[@]}"
    "$0" upload "$ROOT/build/central-bundle/$PROJECT-$VERSION.zip" "${FLAGS[@]}" ;;

  # 部署的后续 ------------------------------------------------------------------------
  status)
    need_creds
    if [ -z "$ARG" ]; then die "要部署号：deploy/publish-central.sh status <部署号>"; fi
    http POST "$PORTAL/api/v1/publisher/status?id=$ARG"
    echo "$RESP" ;;

  release)
    need_creds
    if [ -z "$ARG" ]; then die "要部署号：deploy/publish-central.sh release <部署号>"; fi
    info "发布部署 $ARG（发出去就收不回）"
    http POST "$PORTAL/api/v1/publisher/deployment/$ARG"
    if [ "$CODE" != 204 ] && [ "$CODE" != 200 ]; then die "发布没成（HTTP $CODE）：$RESP"; fi
    wait_deployment "$ARG" ;;

  drop)
    need_creds
    if [ -z "$ARG" ]; then die "要部署号：deploy/publish-central.sh drop <部署号>"; fi
    info "丢弃部署 $ARG"
    http DELETE "$PORTAL/api/v1/publisher/deployment/$ARG"
    if [ "$CODE" != 204 ] && [ "$CODE" != 200 ]; then die "丢弃没成（HTTP $CODE）：$RESP"; fi
    echo "已丢弃。" ;;

  *)
    usage
    die "不认识的命令：$CMD" ;;
esac
