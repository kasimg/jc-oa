#!/usr/bin/env bash
#
# gatrondata-oa · 发布与切换（借鉴自 SRC/deploy-java.sh 的五态与归档纪律）
#
#   bash deploy/deploy.sh --provision        在生产装 JRE 21（幂等，不碰在跑的服务）
#   bash deploy/deploy.sh --build            只在本地构建 jar 并跑全门禁（verify.sh full）
#   bash deploy/deploy.sh --stage            构建 + 上传 jar 到生产（**不切换**）
#   bash deploy/deploy.sh --cutover          启用已上传的 jar 并重启（健康检查不过自动回滚上一版）
#   bash deploy/deploy.sh --reload-unit      只更新 systemd 单元并重启（不动 jar）
#   bash deploy/deploy.sh --rollback-jar [n] 换回归档里的第 n 版 jar（不带参数=列出可选版本）
#   bash deploy/deploy.sh --status           看生产在跑哪一版
#
# 回滚只有一条路：换 jar。
#   本仓没有第二运行时可退，所以不列 --rollback-db 之类的出口 —— 一条写着却没人
#   验证过的退路，比没有退路更危险：真出事时才发现它是空的（SRC 曾把已失效的
#   --rollback-node 留在文档里很久，删除时把理由写在了文件头上）。
#   代价是 jar 归档必须够厚 —— 见 JAR_KEEP。
#
# 换 jar 退得掉代码，退不掉 schema：Flyway 只向前，新列被迁移出来后旧 jar 并不认识它
#   写过的行。所以「健康检查过了」不等于「这一版可退」：带 migration 的那一次切换，
#   真正的退路是备份库，不是归档 jar。细则见 docs/deploy.md「回滚退不掉的东西」。
#
# 不变的东西（发布时一个都不动）：
#   服务名 gatrondata-oa、端口 8083、数据目录 $APP_ROOT/data（db.env + uploads）、日志 $APP_ROOT/app.log。
#   **发布只换 jar 与单元文件，不碰数据目录。**
#
# 目标机不写进仓库（借鉴 S4 的反面：SRC 把生产 IP 撒在 11 个文件里）。
#   远程四态（provision/stage/cutover/reload-unit/rollback-jar/status）读本机
#   ~/.gatrondata-oa-deploy/deploy.conf（600 权限、不进 git）：
#       OA_DEPLOY_HOST=10.x.x.x
#       OA_DEPLOY_USER=ubuntu
#       OA_DEPLOY_KEY=~/.gatrondata-oa-deploy/id_ed25519   # 可省，默认同目录 id_ed25519
#       OA_DEPLOY_APP_ROOT=/opt/gatrondata-oa              # 可省
#   只想看会跑什么命令：OA_DEPLOY_DRY_RUN=1 bash deploy/deploy.sh --cutover
#
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"   # 仓库根（本脚本在 deploy/ 下）
APP=oa-copy-server                                        # 与 spring.application.name 一致（部署标识已改名 gatrondata-oa，jar 产物名随 pom/application.yml 仍未动）
SERVICE=gatrondata-oa
PORT=8083
JAR_NAME="$APP.jar"                                       # 远端固定名：本地 jar 带版本号，远端不带
CONF_DIR="$HOME/.gatrondata-oa"
# 归档留几版。回滚只剩这一条路，所以不能只留"上一版"—— 上一版也可能是坏的那一版
# （连发两次才发现问题，就没有干净的包可退了）。一个包几十 M，7 版两三百 M，
# 磁盘上这点空间换的是"出事时有得退"
JAR_KEEP=7
APP_ROOT="${OA_DEPLOY_APP_ROOT:-/opt/gatrondata-oa}"   # require_remote 读 conf 后会重算
APP_DIR="$APP_ROOT/app"
ARCHIVE="$APP_DIR/jar-archive"
HEALTH_PATH=/api/ping
# 启动等得起：JVM + Flyway 校验比 Node 冷启动慢，这里给 90 秒
HEALTH_TRIES=45

C_OK=$'\033[32m'; C_ERR=$'\033[31m'; C_DIM=$'\033[2m'; C_N=$'\033[0m'
say() { echo "${C_DIM}──${C_N} $*"; }
ok()  { echo "  ${C_OK}✓${C_N} $*"; }
die() { echo "  ${C_ERR}✗ $*${C_N}" >&2; exit 1; }

DRY="${OA_DEPLOY_DRY_RUN:-0}"

# 心跳参数照搬 SRC：窄线路（或跨 NAT 的隧道）上传大文件时，连接会长时间没有回包。
# 默认设置下 ssh 判成断线，scp 收到 Broken pipe 退出 —— 表现是「同步一半失败」，
# 而链路其实还活着，只是慢。给足心跳次数让它慢慢传完
SSH_OPTS=()
rsh() { # 远端执行一条命令
  if [ "$DRY" = 1 ]; then echo "  ${C_DIM}[dry-run]${C_N} ssh \$ $*"; return 0; fi
  ssh "${SSH_OPTS[@]}" "$REMOTE" "$*"
}
rcp() { # 上传（末参为远端路径）
  if [ "$DRY" = 1 ]; then echo "  ${C_DIM}[dry-run]${C_N} scp $*"; return 0; fi
  scp "${SSH_OPTS[@]}" "$@"
}
# 需要远端**回话**才能决策的探测。dry-run 下不会有真回话（把要跑的命令打出来反而会
# 被下面的 case 当成回话读进去），所以直接答"有"，让整条命令序列走得完。
rprobe() {
  if [ "$DRY" = 1 ]; then echo "  ${C_DIM}[dry-run]${C_N} ssh \$ test -f $1 && echo HAVE || echo NONE" >&2
    echo HAVE; return 0; fi
  rsh "test -f $1 && echo HAVE || echo NONE"
}

# ── 目标机解析（远程态调用；--build 不需要）──────────────────────
require_remote() {
  [ "$DRY" = 1 ] && { REMOTE="${OA_DEPLOY_USER:-ubuntu}@${OA_DEPLOY_HOST:-DRYRUN}"; return 0; }
  local conf="$CONF_DIR/deploy.conf"
  [ -f "$conf" ] || die "没有 $conf。生产目标机不进仓库（见文件头），请建一个：
     mkdir -p $CONF_DIR && printf 'OA_DEPLOY_HOST=<生产内网地址>\\nOA_DEPLOY_USER=ubuntu\\n' > $conf
     chmod 600 $conf
   只想看会跑什么命令，加 OA_DEPLOY_DRY_RUN=1。"
  # shellcheck source=/dev/null
  . "$conf"
  [ -n "${OA_DEPLOY_HOST:-}" ] || die "$conf 里没有 OA_DEPLOY_HOST"
  REMOTE="${OA_DEPLOY_USER:-ubuntu}@$OA_DEPLOY_HOST"
  SSH_OPTS=(-i "${OA_DEPLOY_KEY:-$CONF_DIR/id_ed25519}" \
            -o StrictHostKeyChecking=no -o ConnectTimeout=15 \
            -o PasswordAuthentication=no -o SetEnv=LC_ALL=C \
            -o ServerAliveInterval=60 -o ServerAliveCountMax=30 -o TCPKeepAlive=yes)
  APP_ROOT="${OA_DEPLOY_APP_ROOT:-/opt/gatrondata-oa}"
  APP_DIR="$APP_ROOT/app"
  ARCHIVE="$APP_DIR/jar-archive"
  ok "目标机：$REMOTE （$APP_ROOT · 端口 $PORT）"
}

# ── 环境准备 ────────────────────────────────────────────────────
# 装 headless JRE 而不是完整 JDK：生产只需要跑 jar，不需要编译。
# 少装一个编译器就少一份攻击面，也少几百 MB。本仓 pom 锁 Java 21。
do_provision() {
  say "检查生产上的 Java"
  if rsh "command -v java >/dev/null 2>&1"; then
    ok "已安装：$(rsh 'java -version 2>&1 | head -1')"
    return
  fi
  say "安装 JRE 21（headless）"
  # apt-get update 失败**不中止**：机器上挂着第三方源时，任一源同步失败都会让 update
  # 返回非零，而 openjdk 在主源里，用现有索引照样装得上。让无关的源挡住装机，
  # 是把耦合建在了不相干的东西上。
  rsh "sudo apt-get update -qq >/dev/null 2>&1 || true"
  rsh "sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -qq openjdk-21-jre-headless" \
    || die "安装失败，请上机手工装：sudo apt-get install -y openjdk-21-jre-headless"
  rsh "command -v java >/dev/null" || die "装完仍找不到 java"
  ok "已安装：$(rsh 'java -version 2>&1 | head -1')"
}

# ── 构建（门禁即构建，产物与绿灯不可能分家）──────────────────────
JAR="$HERE/target/$JAR_NAME"

do_build() {
  # dry-run 只看会往生产发什么命令，不必为此跑一遍分钟级门禁
  if [ "$DRY" = 1 ] && [ -f "$JAR" ]; then say "构建（dry-run：沿用已有 $JAR_NAME，不跑 mvn）"; return 0; fi
  say "构建 jar（verify.sh full：server 全套门禁含 Checkstyle/ArchUnit 与真 PG 集成测试，细则以 harness/rules/server.json 为准）"
  # JAVA_HOME 单源 = server/.agents/scripts/jdk21-env.sh (K-T1 刀 2026-11-09 收编遗留反推副本):
  # 校验 PATH java 与 mvn 两侧都是 21, 不齐走 Homebrew JDK21 回退, 切不齐报错退出 ——
  # 旧反推逻辑不验版本号 (PATH java 是 27 也照推), Lombok 编译炸在 EnDPosTable 才暴露。
  source "$HERE/.agents/scripts/jdk21-env.sh"
  ( cd "$HERE" && bash verify.sh full ) || die "门禁未过 —— 修复后再发布，不要绕"
  # verify.sh 的 mvn verify 产出带版本号的包；远端用固定名，所以在这里归一一份
  # K-T1 核实 (2026-11-09): server.full.integration 跑 mvn verify -Dspring-boot.repackage.skip=true
  #   (finish 提速刀2), 即 verify.sh full 后 target/ 只有薄 jar (.original) —— 本行 grep -v
  #   把它拦下 → die「门禁过了但 target 里没有 jar」。定性: 不会误发薄 jar (守卫有效),
  #   但 --build 现状必然死在这一行; 修复方向 = full 后补 mvn package -DskipTests 或
  #   gate 链摘 repackage.skip —— 动发布路径须配 full 实测, 留注不动作 (总板 215)。
  local versioned
  versioned="$(ls -1 "$HERE"/target/$APP-*.jar 2>/dev/null | grep -v '\.original$' | head -1)"
  [ -n "$versioned" ] || die "门禁过了但 target 里没有 $APP-*.jar (K-T1 核实: full 链 repackage.skip=true 只出薄 jar, 见上行留注)"
  cp -f "$versioned" "$JAR"
  ok "jar 就绪：$(basename "$versioned") → $JAR_NAME（$(du -h "$JAR" | cut -f1)）"
}

# ── 上传（不切换）────────────────────────────────────────────────
do_stage() {
  [ -f "$JAR" ] || die "还没有 jar，先跑 --build"
  say "检查远端 sudo 是否可用（切换要用）"
  rsh "sudo -n true" >/dev/null 2>&1 || die "远端 sudo 不可用"
  do_provision
  say "上传 jar 到生产（不切换，现役版本继续服务）"
  rcp "$JAR" "$REMOTE:/tmp/$JAR_NAME" >/dev/null || die "上传失败"
  rsh "mkdir -p $APP_DIR && sudo mv /tmp/$JAR_NAME $APP_DIR/$JAR_NAME.new \
       && sudo chown \$(id -un):\$(id -gn) $APP_DIR/$JAR_NAME.new"
  rcp "$HERE/deploy/$SERVICE.service" "$REMOTE:/tmp/$SERVICE.service" >/dev/null
  ok "jar 已放到 $APP_DIR/$JAR_NAME.new（尚未启用）"
  echo "  切换：bash deploy/deploy.sh --cutover"
}

# ── 健康检查 ────────────────────────────────────────────────────
# 探针是 /api/ping（common/web/PingController）：permitAll、且免改密闸口，
# 所以它只回答"进程活着且能出信封"，不回答"业务数据对不对" —— 后者是 --status
# 之后人跑冒烟的事（见 docs/deploy.md 验收段）。
health_ok() {
  local i out=""
  [ "$DRY" = 1 ] && { say "健康检查（dry-run 直接放行）"; return 0; }
  for i in $(seq 1 $HEALTH_TRIES); do
    out="$(rsh "curl -s -m 3 http://127.0.0.1:$PORT$HEALTH_PATH || true")"
    case "$out" in *"\"status\":\"UP\""*) return 0 ;; esac
    sleep 2
  done
  echo "  最后一次探针响应：${out:-（空）}" >&2
  return 1
}

# ── jar 归档与回滚 ──────────────────────────────────────────────
# 归档这件事本身就是退路。文件名带时间戳，按名字排序就是按时间排序 —— 不依赖 mtime：
# 回滚会把老包复制回现役位置，mtime 跟着变，靠它排序会把历史顺序弄乱。
archive_current_jar() {
  # `test -f` 的退出码要**分得清"没有这个文件"和"没连上"**。一次 SSH 超时（ssh 自己退
  # 255）曾被当成"生产上还没有 jar"，于是静默跳过归档 —— 而归档是回滚唯一的退路：
  # 那一版换上去之后就退不回来了，日志上只留一行看起来无害的「跳过归档」。
  # 所以让远端自己回话，拿回话内容判断，连不上就中止整次发布。
  local probe
  probe="$(rprobe "$APP_DIR/$JAR_NAME" 2>/dev/null || true)"
  case "$probe" in
    *HAVE*) ;;
    *NONE*) say "生产上还没有现役 jar，跳过归档"; return 0 ;;
    *) die "连不上生产、问不出有没有现役 jar（收到：${probe:-空}）。
     归档是回滚唯一的退路，问不清就不换 jar —— 重试或先查网络。" ;;
  esac
  say "归档现役 jar"
  rsh "mkdir -p $ARCHIVE \
       && cp -f $APP_DIR/$JAR_NAME $ARCHIVE/$APP-\$(date +%Y%m%d-%H%M%S).jar \
       && ls -1 $ARCHIVE/$APP-*.jar | sort | head -n -$JAR_KEEP | xargs -r rm -f"
  ok "已归档（只留最近 $JAR_KEEP 版）"
}

list_archive() {
  if [ "$DRY" = 1 ]; then echo "  ${C_DIM}[dry-run]${C_N} ssh \$ ls -1 $ARCHIVE/$APP-*.jar | sort -r" >&2
    # dry-run 也答"有归档可退"，与 rprobe 同一取向：让整条命令序列走得完、看得见
    echo "$ARCHIVE/$APP-<时间戳>.jar"; return 0; fi
  rsh "ls -1 $ARCHIVE/$APP-*.jar 2>/dev/null | sort -r" || true
}

do_rollback_jar() {
  local pick="${1:-}" list n
  list="$(list_archive)"
  [ -z "$list" ] && die "归档里一个包都没有（$ARCHIVE）—— 没得可退"

  if [ -z "$pick" ]; then
    echo "可回滚的版本（1 = 最近一版）："
    echo "$list" | nl -w2 -s'. '
    echo
    echo "用法：bash deploy/deploy.sh --rollback-jar 1"
    return 0
  fi

  n="$(echo "$list" | sed -n "${pick}p")"
  [ -z "$n" ] && die "没有第 $pick 版"

  say "回滚到 $(basename "$n")"
  # 退回去之前先把现役那版也归档：不然回滚一次就把"现在这版"弄丢了，
  # 而排查问题往往还要拿它来比
  archive_current_jar
  rsh "cp -f $n $APP_DIR/$JAR_NAME && sudo systemctl restart $SERVICE"
  health_ok || die "回滚后健康检查仍未通过，请立刻上机查看（schema 问题见 docs/deploy.md）"
  ok "已回滚到 $(basename "$n")，探针正常"
  echo "  ${C_DIM}提醒${C_N}：jar 回滚不带动数据库。若这一版之后跑过新的 Flyway 迁移，"
  echo "        旧 jar 只是不认识新列，不会把它们改回来 —— 先确认迁移是向后兼容的。"
}

# ── 切换 ────────────────────────────────────────────────────────
do_cutover() {
  local probe
  probe="$(rprobe "$APP_DIR/$JAR_NAME.new")"
  case "$probe" in
    *HAVE*) ;;
    *NONE*) die "生产上没有待启用的 jar，先跑 --stage" ;;
    *) die "问不清生产上有没有待启用的 jar（收到：${probe:-空}）—— 重试或先查网络" ;;
  esac

  # 切换前把现役那版归档 —— 回滚靠的是这个包，不是"记得当时是什么样"
  archive_current_jar

  say "启用 jar 并换单元"
  rsh "mv $APP_DIR/$JAR_NAME.new $APP_DIR/$JAR_NAME \
       && sudo cp /tmp/$SERVICE.service /etc/systemd/system/$SERVICE.service \
       && sudo systemctl daemon-reload \
       && sudo systemctl restart $SERVICE"

  say "健康检查"
  if health_ok; then
    ok "新版本已接管，端口 $PORT 探针正常"
  else
    echo "  ${C_ERR}✗ 健康检查未通过，自动退回上一版 jar${C_N}" >&2
    local prev; prev="$(list_archive | head -1)"
    if [ -n "$prev" ]; then
      rsh "cp -f $prev $APP_DIR/$JAR_NAME && sudo systemctl restart $SERVICE" || true
      health_ok && echo "  已退回 $(basename "$prev")，服务恢复" >&2
    else
      echo "  归档里没有可退的包 —— 必须上机处理" >&2
    fi
    exit 1
  fi

  say "回读实际生效的 JVM 参数（systemd 静默丢参数只有看这一眼才发现）"
  rsh "PID=\$(systemctl show $SERVICE -p MainPID --value); \
       sudo tr '\0' '\n' < /proc/\$PID/environ | grep '^JAVA_OPTS='" || true

  echo
  echo "下一步（上线不等于发布完成）："
  echo "  bash deploy/deploy.sh --status"
  echo "  照 docs/deploy.md「切换后验收」跑登录 → bootstrap → 一域写 → 回读"
  echo "  回滚：bash deploy/deploy.sh --rollback-jar 1"
}

# ── 只更新 systemd 单元 ─────────────────────────────────────────
# 改的是启动参数、日志路径这类东西时用它：几十 MB 的包一个字节都不用重传，
# 为了改一行配置等它上传没有道理。
do_reload_unit() {
  say "上传单元文件"
  rcp "$HERE/deploy/$SERVICE.service" "$REMOTE:/tmp/$SERVICE.service" >/dev/null || die "上传失败"
  say "替换并重启"
  rsh "sudo cp /tmp/$SERVICE.service /etc/systemd/system/$SERVICE.service \
       && sudo systemctl daemon-reload && sudo systemctl restart $SERVICE"
  health_ok || die "重启后健康检查未通过，请立刻上机查看"
  ok "单元已更新，探针正常"
  # systemd 对 Environment= 的解析问题不会让启动失败，只会静默丢参数，所以主动回读
  say "回读实际生效的 JVM 参数"
  rsh "PID=\$(systemctl show $SERVICE -p MainPID --value); \
       sudo tr '\0' '\n' < /proc/\$PID/environ | grep '^JAVA_OPTS='" || true
}

do_status() {
  echo "远端 ExecStart：$(rsh "grep -h '^ExecStart' /etc/systemd/system/$SERVICE.service")"
  echo "服务状态：      $(rsh "systemctl is-active $SERVICE")"
  echo "探针：          $(rsh "curl -s -m 3 http://127.0.0.1:$PORT$HEALTH_PATH || echo '(无响应)'")"
  echo "归档（可回滚）：$(list_archive | wc -l | tr -d ' ') 版，最近：$(list_archive | head -1)"
}

ACTION="${1:-}"
[ -n "$ACTION" ] || { sed -n '3,11p' "$0" | sed -E 's/^# ?//'; exit 1; }

case "$ACTION" in
  --provision)     require_remote; do_provision ;;
  --build)         do_build ;;
  --stage)         require_remote; do_build; do_stage ;;
  --cutover)       require_remote; do_cutover ;;
  --reload-unit)   require_remote; do_reload_unit ;;
  --rollback-jar)  require_remote; do_rollback_jar "${2:-}" ;;
  --status)        require_remote; do_status ;;
  *)               die "未知参数：$ACTION" ;;
esac
