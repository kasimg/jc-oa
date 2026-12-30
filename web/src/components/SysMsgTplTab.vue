<script setup lang="ts">
// 系统管理·消息模板页签 — 2026-10-20 起接真实后端 (GET /msg/templates + template-save/restore)
// 正文落 sys_msg_template, 发送时逐条按路由 (模板 × 受众 × 渠道) 投递;
// 变量契约由后端 NotifyCatalog 登记: 前端可改文案, 但不能改变量集合, 保存时后端校验。
import { onMounted, ref } from 'vue'
import { Pencil } from 'lucide-vue-next'
import { MSG_BADGE } from '@/biz/messages'
import SysMsgTplModal from '@/components/SysMsgTplModal.vue'
import { fetchMsgTplRows, restoreMsgTplRow, type MsgTplApiLog, type MsgTplRow } from '@/data/system'
import { toast } from '@/stores/toast'

interface TplCard {
  t: MsgTplRow
  logs: MsgTplApiLog[]
}
const tplCards = ref<TplCard[]>([])
const tplEdit = ref<MsgTplRow | null>(null)
const tplMsg = ref('')
const tplErr = ref('')
const loading = ref(false)
const resetting = ref('')

function toCards(rows: MsgTplRow[]): TplCard[] {
  return rows.map((t) => ({ t, logs: [...t.apiLogs].reverse() }))
}

async function loadTpls(): Promise<void> {
  loading.value = true
  tplErr.value = ''
  try {
    tplCards.value = toCards(await fetchMsgTplRows())
  } catch (e) {
    tplErr.value = e instanceof Error ? e.message : String(e)
  } finally {
    loading.value = false
  }
}

onMounted(() => { void loadTpls() })

/** 分类 badge 配色: 公告 teal / 催促 warn / 其余 info (原站同映射; 映射单源 MSG_BADGE) */
function tplBadge(type: string): string {
  return MSG_BADGE[type] ?? 'info'
}
/** 变量占位写法 {变量名} — 抽成函数避免模板插值里的花括号撞 vue 解析 */
function varToken(v: string): string {
  return `{${v}}`
}
function logWhat(action: string): string {
  return action === 'restore' ? '恢复系统默认' : '修改模板'
}
function onTplSaved(msg: string): void {
  tplEdit.value = null
  tplMsg.value = msg
  tplErr.value = ''
  void loadTpls()
}
async function onTplReset(t: MsgTplRow): Promise<void> {
  if (resetting.value) return
  resetting.value = t.k
  tplMsg.value = ''
  tplErr.value = ''
  try {
    await restoreMsgTplRow(t.k)
    toast('模板文案已恢复默认')
    tplMsg.value = `${t.name}：已恢复系统默认文案`
    await loadTpls()
  } catch (e) {
    const text = e instanceof Error ? e.message : String(e)
    tplErr.value = text
    toast(text, 'err')
  } finally {
    resetting.value = ''
  }
}
</script>

<template>
  <div>
    <div
      v-if="tplMsg"
      class="mt-4 rounded-[9px] bg-info-soft px-4 py-2.5 text-[12.5px] font-semibold text-accent"
    >
      {{ tplMsg }}
    </div>
    <div
      v-if="tplErr"
      class="mt-4 rounded-[9px] bg-down-soft px-4 py-2.5 text-[12.5px] font-semibold text-down"
    >
      {{ tplErr }}
    </div>

    <div
      v-if="loading && !tplCards.length"
      class="mt-4 text-[12.5px] text-ink-3"
    >
      正在加载消息模板…
    </div>

    <div class="mt-4 space-y-4">
      <div
        v-for="c in tplCards"
        :key="c.t.k"
        class="card px-[18px] py-4"
      >
        <div class="flex flex-wrap items-center gap-1.5">
          <b class="text-[13px] font-bold text-ink">{{ c.t.name }}</b>
          <span
            class="badge plain ml-1.5"
            :class="tplBadge(c.t.type)"
          >{{ c.t.type }}</span>
          <span
            v-if="!c.t.editable"
            class="badge plain ml-1.5 text-ink-3"
          >只读 · 代码未登记契约</span>
          <span
            v-else-if="c.t.custom"
            class="badge warn plain ml-1.5"
          >已自定义</span>
          <span
            v-else
            class="badge plain ml-1.5 text-ink-3"
          >系统默认</span>
          <span class="ml-auto whitespace-nowrap text-[12.5px] text-ink-3">{{ c.t.k }}</span>
          <button
            v-if="c.t.editable"
            class="ml-2.5 inline-flex h-[28px] cursor-pointer items-center gap-[5px] rounded-[8px] px-[10px] text-[12.5px] font-semibold text-accent transition-colors hover:bg-panel-2"
            @click="tplEdit = c.t"
          >
            <Pencil class="h-3.5 w-3.5" /> 编辑
          </button>
          <button
            v-if="c.t.editable && c.t.custom"
            class="inline-flex h-[28px] cursor-pointer items-center gap-[5px] rounded-[8px] px-[10px] text-[12.5px] font-semibold text-accent transition-colors hover:bg-panel-2 disabled:opacity-50"
            :disabled="resetting === c.t.k"
            @click="onTplReset(c.t)"
          >
            {{ resetting === c.t.k ? '恢复中…' : '恢复默认' }}
          </button>
        </div>

        <div class="mt-2.5 rounded-[10px] bg-panel-2 px-4 py-[11px]">
          <div class="flex items-baseline gap-4">
            <span class="min-w-[88px] shrink-0 text-[11.5px] text-ink-3">标题</span>
            <span class="ml-auto text-right text-[13.5px] font-semibold break-all text-ink">{{ c.t.title }}</span>
          </div>
        </div>
        <div class="mt-2 rounded-[10px] bg-panel-2 px-4 py-[11px]">
          <div class="flex items-baseline gap-4">
            <span class="min-w-[88px] shrink-0 text-[11.5px] text-ink-3">正文</span>
            <span class="ml-auto text-right text-[13.5px] font-semibold break-all text-ink">{{ c.t.content }}</span>
          </div>
        </div>

        <div class="mt-2.5 flex flex-wrap items-center gap-1.5">
          <span class="text-[12.5px] text-ink-3">可用变量：</span>
          <span
            v-for="v in c.t.varContracts"
            :key="v.name"
            class="tag-chip"
            :title="`${v.label} · ${v.type}`"
          >{{ varToken(v.name) }}</span>
        </div>

        <div
          v-if="c.logs.length"
          class="mt-3 border-t border-line pt-3"
        >
          <div class="mb-1.5 text-[12.5px] text-ink-3">
            变更留痕
          </div>
          <div class="relative pl-[22px]">
            <span class="absolute bottom-1.5 left-[5px] top-1.5 w-[1.5px] bg-line-2" />
            <div
              v-for="(l, i) in c.logs"
              :key="`${l.at}-${i}`"
              class="relative pb-3.5 last:pb-0"
            >
              <span
                class="absolute -left-[21px] top-[4px] h-[11px] w-[11px] rounded-full border-[2.5px] bg-bg"
                :class="i === 0 ? 'border-accent shadow-[0_0_0_3px_var(--color-accent-soft)]' : 'border-up'"
              />
              <div class="text-[13px] font-semibold text-ink">
                {{ logWhat(l.action) }}
              </div>
              <div class="mt-px text-[12px] text-ink-3">
                {{ l.who }} · {{ l.at }}
              </div>
              <div class="text-[12.5px] text-ink-3">
                原：{{ l.from }}
              </div>
              <div class="text-[12.5px] text-ink-3">
                新：{{ l.to }}
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <SysMsgTplModal
      :tpl="tplEdit"
      @close="tplEdit = null"
      @saved="onTplSaved"
    />
  </div>
</template>
