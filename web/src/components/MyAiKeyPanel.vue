<script setup lang="ts">
// 我的接入密钥 (员工中心 /mine?tab=aikey) — 列表 + 新建两段式抽屉 (明文只显示这一次) + 撤销确认。
// 行钮「撤销」仅 active 态出 (已过期/已撤销不出); 数据层只走真轨, 明文不进 AI_KEYS。
// 新建抽屉照 coding-write-modal 模板 (Drawer + useResetOnOpen + submitWithToast); 明文段照 SupplierResendModal;
// 撤销确认照 PayrollMonthlyPanel (ConfirmBox 必给 consequence + busy + runConfirm)。
import { computed, nextTick, onMounted, reactive, shallowRef } from 'vue'
import { Check, Copy, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import {
  AI_KEYS, AI_KEY_STATE, AI_KEY_STATE_BADGE, AI_KEY_STATE_TEXT, AI_KEY_TTL_DEFAULT, AI_KEY_TTL_OPTIONS,
  aiKeyStateOf, createAiKey, loadAiKeys, revokeAiKey, type AiKey, type AiKeyCreated,
} from '@/data/aiKeys'
import { isReqLen } from '@/biz/validators'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { copyText } from '@/utils/clipboard'
import { shortTimeText } from '@/utils/format'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'

const kw = shallowRef('')
const page = shallowRef(1)
const size = shallowRef(20)

const baseKeys = computed(() => {
  const q = kw.value.trim()
  if (!q) return AI_KEYS
  return AI_KEYS.filter((k) => k.name.includes(q))
})

function rowKeyOf(k: AiKey): string {
  return k.id
}

const cols: OaCol<AiKey>[] = [
  { key: 'name', title: '名称', strong: true, filterType: 'text' },
  { key: 'createdAt', title: '创建时间', filterType: 'date', filterValue: (k) => shortTimeText(k.createdAt), sortValue: (k) => k.createdAt || '', text: (k) => shortTimeText(k.createdAt) },
  { key: 'expiresAt', title: '有效期至', filterType: 'date', filterValue: (k) => shortTimeText(k.expiresAt), sortValue: (k) => k.expiresAt || '', text: (k) => shortTimeText(k.expiresAt) },
  { key: 'lastUsedAt', title: '最近使用', filterType: 'date', filterValue: (k) => shortTimeText(k.lastUsedAt), sortValue: (k) => k.lastUsedAt || '', text: (k) => shortTimeText(k.lastUsedAt) },
  {
    key: 'state',
    title: '状态',
    type: 'badge',
    filterType: 'enum',
    filterValue: (k) => AI_KEY_STATE_TEXT[aiKeyStateOf(k)],
    text: (k) => AI_KEY_STATE_TEXT[aiKeyStateOf(k)],
    tone: (k) => AI_KEY_STATE_BADGE[aiKeyStateOf(k)],
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[88px]',
    type: 'actions',
    acts: (k) => {
      const acts: OaRowAct[] = []
      if (aiKeyStateOf(k) === AI_KEY_STATE.ACTIVE) acts.push({ k: 'revoke', t: '撤销', icon: 'trash', danger: true })
      return acts
    },
  },
]

// ──── 撤销确认 (ConfirmBox: 先确认后调接口, 取消不调) ────
const confirmTarget = shallowRef<AiKey | null>(null)
const confirmBusy = shallowRef(false)

function onAct(row: AiKey, action: string): void {
  if (action === 'revoke') confirmTarget.value = row
}

async function runRevoke(): Promise<void> {
  const target = confirmTarget.value
  if (confirmBusy.value || !target) return
  confirmBusy.value = true
  const ok = await submitWithToast(() => revokeAiKey(target.id), '密钥已撤销')
  if (ok) confirmTarget.value = null
  confirmBusy.value = false
}

// ──── 新建抽屉 (两段式: 表单 → 明文只显示这一次) ────
const createOpen = shallowRef(false)
const step = shallowRef<'form' | 'secret'>('form')
const busy = shallowRef(false)
const formErr = shallowRef('')
const nameInp = shallowRef<HTMLInputElement | null>(null)
const secretBox = shallowRef<HTMLInputElement | null>(null)
const secretKey = shallowRef('')
const secretExpiresAt = shallowRef('')
const copied = shallowRef(false)
const form = reactive({ name: '', ttlDays: AI_KEY_TTL_DEFAULT })
const { isDirty, capture } = useFormDirty(form, createOpen)

const ttlOpts = AI_KEY_TTL_OPTIONS.map((o) => ({ v: String(o.v), t: o.t }))
const ttlModel = computed<string>({
  get: () => String(form.ttlDays),
  set: (v) => { form.ttlDays = Number(v) },
})

// 打开即重置: 二次打开回空表单、明文清空、回到第一段
useResetOnOpen(createOpen, () => {
  Object.assign(form, { name: '', ttlDays: AI_KEY_TTL_DEFAULT })
  formErr.value = ''
  step.value = 'form'
  secretKey.value = ''
  secretExpiresAt.value = ''
  copied.value = false
})

function openCreate(): void {
  createOpen.value = true
}

async function submitCreate(): Promise<void> {
  if (busy.value) return
  formErr.value = isReqLen(form.name) ? '' : 'name'
  if (formErr.value) {
    nextTick(() => nameInp.value?.focus())
    return
  }
  busy.value = true
  const createdRef = shallowRef<AiKeyCreated | null>(null)
  const ok = await submitWithToast(async () => {
    createdRef.value = await createAiKey({ name: form.name.trim(), ttlDays: form.ttlDays })
  }, '接入密钥已创建')
  const created = createdRef.value
  if (ok && created) {
    secretKey.value = created.key
    secretExpiresAt.value = created.expiresAt
    copied.value = false
    step.value = 'secret'
    capture()
  }
  busy.value = false
}

async function copySecret(): Promise<void> {
  if (await copyText(secretKey.value)) {
    copied.value = true
    setTimeout(() => (copied.value = false), 1500)
    return
  }
  secretBox.value?.select()
  toast('复制失败，密钥已选中，请按 Ctrl/⌘+C', 'err')
}

onMounted(() => { void readWithToast(() => loadAiKeys(), '读取接入密钥失败') })

export interface MyAiKeyHandle { openCreate: () => void }
defineExpose<MyAiKeyHandle>({ openCreate })
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:search="kw"
      v-model:page="page"
      v-model:page-size="size"
      header-filter
      search-enabled
      search-placeholder="搜密钥名称…"
      :cols="cols"
      :rows="baseKeys"
      :row-key="rowKeyOf"
      empty-text="暂无接入密钥"
      @reset="kw = ''"
      @act="onAct"
    />

    <Drawer
      :open="createOpen"
      size="sm"
      :title="step === 'form' ? '新建接入密钥' : '接入密钥已创建'"
      :dirty="isDirty"
      :busy="busy"
      @close="createOpen = false"
    >
      <template #subtitle>
        <template v-if="step === 'form'">
          供外部办公 Agent 以你的身份调用 OA 接口使用
        </template>
        <template v-else>
          密钥只显示这一次 —— 关闭后无法再次查看
        </template>
      </template>

      <div
        v-if="step === 'form'"
        class="mt-4 space-y-3.5"
      >
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">名称<span class="text-down">*</span></label>
          <input
            ref="nameInp"
            v-model="form.name"
            data-test="ai-key-name"
            class="inp h-9 w-full text-[13px]"
            maxlength="50"
            placeholder="如：我的办公助手"
          >
          <div
            v-if="formErr === 'name'"
            class="mt-1 text-[12px] text-down"
          >
            名称为必填
          </div>
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">有效期</label>
          <OaChoiceField
            v-model="ttlModel"
            type="radio"
            layout="row"
            name="ai-key-ttl"
            :options="ttlOpts"
          />
        </div>
      </div>

      <div
        v-else
        class="mt-4"
      >
        <div class="text-[12.5px] font-semibold text-ink-2">
          接入密钥
        </div>
        <input
          ref="secretBox"
          :value="secretKey"
          data-test="ai-key-secret"
          readonly
          class="inp mt-1.5 h-9 w-full rounded-[9px] bg-panel-2 px-3 font-mono text-[12px]"
        >
        <div class="mt-2 flex items-center gap-2">
          <button
            class="btn sm"
            @click="copySecret"
          >
            <Copy class="h-[14px] w-[14px]" /> {{ copied ? '已复制' : '复制' }}
          </button>
        </div>
        <div class="mt-1.5 text-[11.5px] text-ink-3">
          密钥只显示这一次 · 有效期至 {{ shortTimeText(secretExpiresAt) }}
        </div>
      </div>

      <template #footer>
        <div class="flex items-center justify-between">
          <span
            v-if="step === 'form'"
            class="text-[12px] text-ink-3"
          >创建后系统只保存摘要，明文不再显示</span>
          <div class="flex gap-2">
            <template v-if="step === 'form'">
              <button
                class="btn"
                @click="createOpen = false"
              >
                <X class="h-[14px] w-[14px]" /> 取消
              </button>
              <button
                class="btn primary"
                :disabled="busy"
                @click="submitCreate"
              >
                <Check class="h-[14px] w-[14px]" /> {{ busy ? '创建中…' : '创建密钥' }}
              </button>
            </template>
            <button
              v-else
              class="btn primary"
              @click="createOpen = false"
            >
              <Check class="h-[14px] w-[14px]" /> 我已复制，关闭
            </button>
          </div>
        </div>
      </template>
    </Drawer>

    <ConfirmBox
      v-if="confirmTarget"
      title="撤销接入密钥"
      :consequence="`将撤销密钥「${confirmTarget.name}」。撤销后该密钥立即失效，使用它的外部 Agent 将无法继续调用；撤销不可恢复。`"
      ok-text="确认撤销"
      :busy="confirmBusy"
      @close="confirmTarget = null"
      @ok="runRevoke"
    />
  </div>
</template>
