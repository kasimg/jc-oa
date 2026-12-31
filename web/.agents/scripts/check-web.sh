#!/usr/bin/env bash
# check-web.sh — 前端 diff 快门禁: 扫共同祖先..工作区的 web 新增行 (含已提交/暂存/未暂存; 红线总纲 C 章; 存量违规不在此拦):
#   ④ v-html 禁                                                                  〔红线 C4〕
#   ⑥ localStorage 直读 = 文件级登记制: 用到 localStorage 的新增行, 所在文件必须在
#      下方 LS_EXEMPT 豁免清单里; 新键先登记再用 (UI 偏好键 rail/board 族已登记)  〔红线 C6〕
#   ⑨ 遮罩关闭收口: @click.self 禁; 消费方遮罩层挂 @click (fixed inset-0 / bg-ink/35) 禁;
#      统一走 Drawer 壳 :dirty/:busy 判脏协议 (无改动直接关 / 有改动 ConfirmBox / 提交中拦住);
#      唯一无条件例外 closeOnBackdrop = FlowNodeDrawer。〔红线 C9/F1; 2026-12-22 翻 0923-3#3 旧契约〕
#   ⑩ 依赖白名单: web/package.json 的 dependencies+devDependencies 对照 DEP_BASELINE,
#      新增依赖未登记即红 (删依赖合法, 白名单只减不增; node 未装 fail-closed)     〔红线 B1/B2〕
# 范围: web/src + web/portal/src 的 .ts/.vue; tests/ tools/ docs/ 豁免 (走查/脚本输出通道)。
# 命中 → 明细 + exit 2; web/src、portal/src 无改动时秒退。
# 密钥扫描已合并到 root.secrets.gitleaks（全仓 diff 单源）。
set -uo pipefail

# hook 在 linked worktree 会注入 GIT_DIR; 取根时不剥离会把 web/ 子目录当成 worktree 根 (路径双拼)
REPO="$(unset GIT_DIR GIT_WORK_TREE; git -C "$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)" rev-parse --show-toplevel 2>/dev/null)" || {
  echo "✘ check-web: 不在 git 仓库内, 无法取 diff"
  exit 2
}

# ⑩ 依赖白名单 (新增依赖须登记, 白名单只减不增; 删依赖顺手删行)
DEP_BASELINE="
@tailwindcss/vite
lucide-vue-next
pinia
qrcode
tailwindcss
vue
vue-router
@types/node
@types/qrcode
@vitejs/plugin-vue
@vue/eslint-config-typescript
eslint
eslint-plugin-vue
jsdom
typescript
vite
vitest
vue-tsc
"

if command -v node >/dev/null 2>&1; then
  LIVE_DEPS="$(node -e 'const p=require(process.argv[1]); console.log([...Object.keys(p.dependencies||{}),...Object.keys(p.devDependencies||{})].join("\n"))' "$REPO/web/package.json" | LC_ALL=C sort)"
  NEW_DEPS="$(comm -23 <(printf '%s\n' "$LIVE_DEPS") <(printf '%s\n' "$DEP_BASELINE" | LC_ALL=C sort))"
  if [ -n "$NEW_DEPS" ]; then
    echo "✘ check-web⑩ 新依赖未登记 (装包先评审, 加入 DEP_BASELINE 才算登记):"
    printf '%s\n' "$NEW_DEPS"
    exit 2
  fi
else
  echo "✘ check-web⑩: node 未安装 (fail-closed, 不跳过)"
  exit 2
fi

# 统一比较起点：基线 ref（HARNESS_BASE 或 main）与 HEAD 的共同祖先 commit，diff 到工作区
get_merge_base() {
  local ref="${HARNESS_BASE:-main}" rev mb
  rev="$(git -C "$REPO" rev-parse --verify "${ref}^{commit}" 2>/dev/null)" || return 1
  mb="$(git -C "$REPO" merge-base "$rev" HEAD 2>/dev/null)" || return 1
  [ -n "$mb" ] || return 1
  printf '%s\n' "$mb"
}
BASE="$(get_merge_base)" || { echo "✘ check-web: 无法解析比较基线 ${HARNESS_BASE:-main} 或共同祖先" >&2; exit 2; }
DIFF="$(git -C "$REPO" -c core.quotepath=false diff "$BASE" -U0 -- web/src web/portal/src)"

if [ -z "$DIFF" ]; then
  echo "check-web: web 前端无改动, 秒退"
  exit 0
fi

# ⑥ localStorage 豁免清单 (会话键单源 + UI 偏好键各主; 新文件用 localStorage 先加进来)
LS_EXEMPT="
web/src/data/auth.ts
web/src/data/suppliers.ts
web/src/router/index.ts
web/src/stores/auth.ts
web/src/utils/format.ts
web/src/router/index.ts
web/src/main.ts
web/src/layouts/railCollapse.ts
web/src/layouts/MainLayout.vue
web/src/biz/board.ts
web/src/views/board/index.vue
web/src/views/boardfin/index.vue
web/src/composables/useTableColWidths.ts
web/portal/src/session.ts
"

HITS="$(printf '%s\n' "$DIFF" | LS_EXEMPT="$LS_EXEMPT" awk '
function flag(rule) { hits++; printf "%s:%d: [%s] %s\n", file, lineno, rule, substr($0, 2, 120) }
/^--- / { next }
/^\+\+\+ b\// {
  file = substr($0, 7)   # +++ b/ 共 6 字符, 路径从第 7 起 —— 曾写成 6 致前导斜杠混入, 豁免清单从未匹配成功(丙4 线与本线先后同修, 归一为取位到位)
  ext = file; sub(/^.*\./, "", ext)
  ok = (ext == "ts" || ext == "vue")
  lsok = (index(ENVIRON["LS_EXEMPT"], file "\n") > 0)
  next
}
/^@@ / {
  split(substr($3, 2), a, ","); lineno = a[1] - 1; next
}
/^\+/ {
  if (!ok) next
  lineno++
  line = substr($0, 2)
  code = line; sub(/\/\/.*/, "", code)         # 行注释段不参与判定
  trim = code; sub(/^[ \t]+/, "", trim)
  if (trim ~ /^[*\/]/) next                   # 块注释行不参与判定
  if (code ~ /v-html/) flag("v-html 禁")
  if (!lsok && code ~ /localStorage/) flag("localStorage 未登记 — 文件加入 check-web.sh LS_EXEMPT 再用")
  if (code ~ /@click\.self/) flag("遮罩 @click.self 折中禁 — 统一走 Drawer 壳 dirty/busy 判脏协议")
  if (file != "web/src/components/Drawer.vue") {
    if (code ~ /fixed[ \t]+inset-0/ && code ~ /@click/) flag("遮罩层挂 @click 禁 — 消费方统一走 Drawer 壳 dirty/busy")
    if (code ~ /bg-ink\/35/ && code ~ /@click/) flag("遮罩层挂 @click 禁 — 消费方统一走 Drawer 壳 dirty/busy")
  }
  if (code ~ /closeOnBackdrop|close-on-backdrop/ && file != "web/src/components/Drawer.vue" && file != "web/src/components/FlowNodeDrawer.vue") flag("closeOnBackdrop 仅 FlowNodeDrawer 例外 — 其它抽屉接 useFormDirty + :dirty")
}
END { exit (hits > 0) }')"
RC=$?

if [ "$RC" -ne 0 ]; then
  echo "✘ check-web 命中 (只看新增行; 存量不在此拦):"
  printf '%s\n' "$HITS"
  exit 2
fi

echo "✔ check-web 通过"
