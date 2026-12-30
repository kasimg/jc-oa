<script setup lang="ts">
// 审批流时间轴 —— 各单据的审批节点统一由这一份渲染 (SRC components/ApprovalFlow.vue 同位, diff-R13 §3 22)
//
// 只**展示**不判定：卡在谁手上、能不能批，由 biz 层算好喂进来 (`flow` = applyFlow / billFlow /
// instFlow / reimFlow 的产物)，组件里不写状态机 —— 判定散进展示组件，
// 就有了「消息发给了 A、流程上写着待 B 审批」那类分叉。
// 样式在 main.css 的 `.afl` 一节 (照抄 SRC design-system.css)。
// F149（甲方 0923-2#5「流程阶段流转展示统一放最下方，节点展示方式照原 UI 还原」）起，
// 报销查看抽屉与通用流程待办抽屉也走这一份 —— 输入放宽为三链共用的结构子集
// `ApprovalFlowNode`（定义在 biz/flowView.ts）：settle 的 ApplyFlowNode /
// flowView 的 FlowNodeRow / reim 的 reimFlow 都满足。
import type { ApprovalFlowNode, SupConfirmMark, SupRejectMark } from '@/biz/flowView'
import { approverText } from '@/utils/format'

const props = defineProps<{ flow: ApprovalFlowNode[] }>()

/** 四态的动作文字。本仓多一个 `read` = 只读镜像节点（付款），它没有「通过/待审批」可言 */
const ACT: Record<string, string> = { done: '通过', cur: '审批中', wait: '待审批', no: '已驳回' }
/** 供应商确认已确认的标记（计划档钦定字面；放 script 不进模板 —— 守卫 `ctrl.icon-vocab` 禁模板字符图标） */
const OK_MARK = ' ✓'

/** 姓名（账号）：重名靠账号区分，账号与姓名同名时不重复一遍 */
function fmt(p: { name: string, acct?: string }): string {
  return p.acct && p.acct !== p.name ? `${p.name}（${p.acct}）` : p.name
}
/** 已经过那一格的人：姓名（账号）—— 0924-2 第 4 条要的就是「实际审批人 姓名+账号」。
 *  拼法收敛到 `approverText` 单源 (U09 起报销等各链共用，两处各写一遍迟早漂移)；
 *  跳过格的经办人是「系统」，不是真人不挂账号括号。 */
function whoText(nd: ApprovalFlowNode): string {
  if (nd.skip) return nd.who || '系统'
  return approverText(nd.who ?? '', nd.acct ?? '')
}
/** 还没到的节点写「该由谁处理」：候选人由 biz 层给，一个都说不出来时说明为什么说不出 */
function candText(nd: ApprovalFlowNode): string {
  const list = nd.cands ?? []
  if (!list.length) return nd.candsNote || ''
  const shown = list.slice(0, 6).map((p) => fmt(p)).join('、')
  return list.length > 6 ? `${shown} 等 ${list.length} 人` : shown
}
/** 只有「说不出人、给了原因」那一支不加「审批人：」前缀 —— 「审批人：项目未指定商务负责人」读不通 */
function candPrefix(nd: ApprovalFlowNode): string {
  return !(nd.cands ?? []).length && nd.candsNote ? '' : '审批人：'
}
/** 供应商确认逐家标记：供应商名 · 确认人姓名（账号）+ ✓/灰字 */
function supText(s: SupConfirmMark): string {
  const who = s.who ? ` · ${approverText(s.who, s.acct ?? '')}` : ''
  return `${s.name}${who}${s.ok ? OK_MARK : ''}`
}
function actText(nd: ApprovalFlowNode): string {
  if (nd.skip) return '跳过'
  // 节点自带动作说明（报销链 REIM_FLOW_NODES.act）就替代四态文字（SRC `nd.act || ACT[nd.st]`）
  if (nd.st === 'read') return nd.note || '只读'
  return nd.act || ACT[nd.st] || '待审批'
}
/** 供应商确认节点已回退: 驳回方 (供应商 · 操作人账号) + 时间 */
function supRejectText(r: SupRejectMark): string {
  const actor = approverText(r.who, r.acct)
  const part = [r.supplier, actor].filter(Boolean).join(' · ') || '未知操作人'
  return `驳回：${part}${r.at ? ` · ${r.at}` : ''}`
}
</script>

<template>
  <div
    v-if="props.flow.length"
    class="afl"
  >
    <div
      v-for="(nd, i) in props.flow"
      :key="i"
      class="afl-item"
      :class="[nd.st, { mirror: nd.mirror }]"
    >
      <span
        v-if="i < props.flow.length - 1"
        class="afl-line"
      />
      <span
        class="afl-dot"
        aria-hidden="true"
      />
      <div class="afl-body">
        <div class="afl-head">
          <span
            class="afl-kind"
            :class="nd.kind === '财务' ? 'k-fin' : 'k-biz'"
          >{{ nd.kind }}</span>
          <span class="afl-name">{{ nd.n }}</span>
          <span
            v-if="nd.at"
            class="afl-at"
          >{{ nd.at }}</span>
        </div>
        <div class="afl-sub">
          <!-- 供应商确认节点的逐家标记：有 sups 就只列各家名字+确认人 + ✓/灰字，不再渲染 role/who/cands 行；
               供应商驳回另在下方 .afl-sup-reject 显示实际驳回人，不被 sups 盖住 -->
          <span
            v-if="nd.sups?.length"
            class="afl-sups"
          >
            <span
              v-for="(s, j) in nd.sups"
              :key="j"
              class="afl-sup"
              :class="s.ok ? 'ok' : 'wait'"
            >{{ supText(s) }}</span>
          </span>
          <template v-else>
            {{ nd.role }}
            <template v-if="nd.who || nd.acct">
              · <span class="afl-who">{{ whoText(nd) }}</span>
            </template>
            <template v-else-if="nd.st !== 'done' && candText(nd)">
              · <span
                class="afl-cand"
                :class="{ bad: !(nd.cands ?? []).length && !!nd.candsNote }"
              >{{ candPrefix(nd) }}{{ candText(nd) }}</span>
            </template>
          </template>
          <div
            v-if="nd.supReject"
            class="afl-sup-reject"
          >
            {{ supRejectText(nd.supReject) }}
          </div>
        </div>
        <div class="afl-act">
          {{ actText(nd) }}<span
            v-if="nd.note && nd.st !== 'read'"
            class="afl-note"
          >（{{ nd.note }}）</span>
        </div>
      </div>
    </div>
  </div>
  <div
    v-else
    class="text-[12.5px] text-ink-3"
  >
    这张单没有审批流
  </div>
</template>
