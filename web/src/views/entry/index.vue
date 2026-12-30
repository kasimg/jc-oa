<script setup lang="ts">
// 入职登记表自助填报 — 匿名 token 链接页 (meta.public, 无会话; 2026-11-05 员工门户并入刀,
// 自仓根 portal/src/views/EntryFormView.vue 平移, 落 web 顶层公开路由 /entry/:token)。
// 三态: valid 可填可交 / submitted 只读出回看 / expired|invalid 只显示原因;
// 状态与校验全在服务端 (PER-1084~1087), 本页只做控件渲染与提交一次。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Send } from 'lucide-vue-next'
import EntryFormFieldControl from '@/components/EntryFormFieldControl.vue'
import ToastHost from '@/components/ToastHost.vue'
import {
  fetchEntryForm,
  submitEntryForm,
  type EntryFieldBlock,
  type EntryForm,
  type EntryOption,
  type EntrySubmitPayload,
} from '@/data/entryForm'
import { submitWithToast } from '@/stores/toast'

const route = useRoute()
const token = computed(() => String(route.params.token ?? ''))

const loading = shallowRef(true)
const loadErr = shallowRef('')
const form = ref<EntryForm | null>(null)
const submitting = shallowRef(false)

/** 单值字段 (键 = fieldKey) */
const values = reactive<Record<string, string>>({})
/** 多行段 (键 = 段号, 值 = 行数组) */
const rows = reactive<Record<string, Record<string, string>[]>>({})

const blocks = computed<EntryFieldBlock[]>(() => form.value?.blocks ?? [])
const isReadonly = computed(() => form.value?.state !== 'valid')

function optionsOf(key: string): EntryOption[] {
  return form.value?.options[key] ?? []
}

function rowsOf(sort: number): Record<string, string>[] {
  return rows[String(sort)] ?? []
}

function minuteText(v: string): string {
  return v ? v.replace('T', ' ').slice(0, 16) : '—'
}

const submittedText = computed(() => minuteText(form.value?.submittedAt ?? ''))
const expiresText = computed(() => minuteText(form.value?.expiresAt ?? ''))

function fullRow(block: EntryFieldBlock, source?: Record<string, string>): Record<string, string> {
  const row: Record<string, string> = {}
  for (const item of block.items) row[item.fieldKey] = source?.[item.fieldKey] ?? ''
  return row
}

/** 用服务端回面重置本地可编辑副本 (预填 = 主档现值; 已提交 = 提交快照) */
function resetFrom(data: EntryForm): void {
  for (const key of Object.keys(values)) delete values[key]
  for (const key of Object.keys(rows)) delete rows[key]
  for (const block of data.blocks) {
    if (block.multiple) {
      const prefilled = (data.blockRows[String(block.sort)] ?? []).map((r) => fullRow(block, r))
      rows[String(block.sort)] = prefilled.length
        ? prefilled
        : data.state === 'valid' ? [fullRow(block)] : []
    } else {
      for (const item of block.items) {
        values[item.fieldKey] = data.fields[item.fieldKey] ?? ''
        if (item.fieldType === 11 && !values[item.fieldKey] && data.state === 'valid') {
          values[item.fieldKey] = data.options[item.fieldKey]?.[0]?.value ?? ''
        }
      }
    }
  }
}

async function load(): Promise<void> {
  loading.value = true
  loadErr.value = ''
  try {
    const data = await fetchEntryForm(token.value)
    form.value = data
    resetFrom(data)
  } catch (e) {
    form.value = null
    loadErr.value = e instanceof Error && e.message ? e.message : '读取入职登记表失败'
  } finally {
    loading.value = false
  }
}

function addRow(block: EntryFieldBlock): void {
  const key = String(block.sort)
  rows[key] = [...(rows[key] ?? []), fullRow(block)]
}

function removeRow(sort: number, index: number): void {
  const key = String(sort)
  rows[key] = (rows[key] ?? []).filter((_, i) => i !== index)
}

function buildPayload(): EntrySubmitPayload {
  const fields: Record<string, string> = {}
  for (const [key, value] of Object.entries(values)) fields[key] = value.trim()
  const blockRows: Record<string, Record<string, string>[]> = {}
  for (const [sort, list] of Object.entries(rows)) {
    blockRows[sort] = list.map((row) => {
      const cell: Record<string, string> = {}
      for (const [key, value] of Object.entries(row)) cell[key] = value.trim()
      return cell
    })
  }
  return { fields, blockRows }
}

async function onSubmit(): Promise<void> {
  if (!form.value || isReadonly.value || submitting.value) return
  submitting.value = true
  const okd = await submitWithToast(
    () => submitEntryForm(token.value, buildPayload()),
    '登记表已提交，感谢填写',
  )
  submitting.value = false
  if (okd) await load()
}

watch(token, () => { void load() }, { immediate: true })
</script>

<template>
  <div class="entry-wrap">
    <div class="entry-brand">
      嘉创科技 OA
    </div>

    <div
      v-if="loading"
      class="card py-16 text-center text-[13px] text-ink-3"
    >
      加载中…
    </div>
    <div
      v-else-if="loadErr"
      class="card py-16 text-center text-[13px] text-ink-3"
      data-test="entry-load-err"
    >
      {{ loadErr }}
    </div>
    <template v-else-if="form">
      <header class="card entry-head">
        <h2 class="entry-title">
          入职登记表
        </h2>
        <p
          v-if="form.employeeName"
          class="mt-0 text-[12.5px] text-ink-3"
        >
          填写人：{{ form.employeeName }}
        </p>
        <div
          v-if="form.state === 'submitted'"
          class="entry-state ok"
          data-test="state-submitted"
        >
          已于 {{ submittedText }} 提交，以下为提交内容（只读）。
        </div>
        <div
          v-else-if="form.state === 'expired'"
          class="entry-state err"
          data-test="state-expired"
        >
          链接已于 {{ expiresText }} 过期。
        </div>
        <div
          v-else-if="form.state === 'invalid'"
          class="entry-state err"
          data-test="state-invalid"
        >
          链接无效。
        </div>
        <div
          v-else
          class="entry-state info"
          data-test="state-valid"
        >
          链接有效至 {{ expiresText }}；提交后不可再修改，请核对无误后提交。
        </div>
      </header>

      <form
        v-if="form.state === 'valid' || form.state === 'submitted'"
        @submit.prevent="onSubmit"
      >
        <section
          v-for="block in blocks"
          :key="block.sort"
          class="card entry-block"
        >
          <h2>
            {{ block.title }}
            <span
              v-if="block.multiple"
              class="badge info"
            >可多行</span>
          </h2>
          <template v-if="block.multiple">
            <p
              v-if="!rowsOf(block.sort).length"
              class="text-[12.5px] text-ink-3"
            >
              尚未填写。
            </p>
            <div
              v-for="(row, index) in rowsOf(block.sort)"
              :key="index"
              class="entry-row"
            >
              <div class="entry-row-head">
                <span>第 {{ index + 1 }} 条</span>
                <button
                  v-if="!isReadonly"
                  type="button"
                  class="btn sm danger"
                  @click="removeRow(block.sort, index)"
                >
                  删除
                </button>
              </div>
              <div class="entry-grid">
                <EntryFormFieldControl
                  v-for="item in block.items"
                  :key="item.fieldKey"
                  v-model="row[item.fieldKey]"
                  :item="item"
                  :options="optionsOf(item.fieldKey)"
                  :readonly="isReadonly"
                />
              </div>
            </div>
            <button
              v-if="!isReadonly"
              type="button"
              class="btn sm"
              data-test="entry-add-row"
              @click="addRow(block)"
            >
              + 添加一条
            </button>
          </template>
          <div
            v-else
            class="entry-grid"
          >
            <EntryFormFieldControl
              v-for="item in block.items"
              :key="item.fieldKey"
              v-model="values[item.fieldKey]"
              :item="item"
              :options="optionsOf(item.fieldKey)"
              :readonly="isReadonly"
            />
          </div>
        </section>

        <div class="card entry-submit">
          <span
            v-if="!isReadonly"
            class="text-[12.5px] text-ink-3"
          >带 <span class="req">*</span> 为必填；提交后 HR 将收到你的登记信息。</span>
          <span
            v-else
            class="text-[12.5px] text-ink-3"
          >该登记表已提交，内容不可修改。</span>
          <button
            v-if="!isReadonly"
            class="btn primary"
            type="submit"
            data-test="entry-submit"
            :disabled="submitting"
          >
            <Send class="h-[15px] w-[15px]" /> {{ submitting ? '提交中…' : '提交登记表' }}
          </button>
        </div>
      </form>
    </template>
    <!-- 匿名页在 MainLayout 之外, 需自带 ToastHost 才能显示 submitWithToast 的成败回执 -->
    <ToastHost />
  </div>
</template>

<style scoped>
.entry-wrap {
  max-width: 940px;
  margin: 0 auto;
  padding: 26px 18px 64px;
}
.entry-brand {
  font-size: 14px;
  font-weight: 700;
  color: var(--color-ink-2);
  margin: 0 4px 14px;
}
.entry-head {
  padding: 22px 24px;
  margin-bottom: 16px;
}
.entry-head .entry-title {
  margin: 0 0 6px;
  font-size: 20px;
  color: var(--color-ink);
}
.entry-state {
  margin-top: 12px;
  padding: 9px 12px;
  border-radius: 9px;
  font-size: 13px;
  line-height: 1.6;
}
.entry-state.ok {
  background: var(--color-up-soft);
  color: var(--color-up);
}
.entry-state.err {
  background: var(--color-down-soft);
  color: var(--color-down);
}
.entry-state.info {
  background: var(--color-info-soft);
  color: var(--color-info);
}
.entry-block {
  padding: 18px 22px;
  margin-bottom: 14px;
}
.entry-block h2 {
  margin: 0 0 14px;
  font-size: 15px;
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--color-ink);
}
.entry-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px 14px;
}
.entry-row {
  border: 1px dashed var(--color-line-2, var(--color-line));
  border-radius: 9px;
  padding: 12px 14px;
  margin-bottom: 10px;
}
.entry-row-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  font-size: 12.5px;
  color: var(--color-ink-3);
}
.entry-submit {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  padding: 16px 22px;
  margin-top: 4px;
}
.entry-submit .req {
  color: var(--color-down);
  font-weight: 700;
  margin-left: 2px;
}
@media (max-width: 760px) {
  .entry-grid {
    grid-template-columns: 1fr;
  }
  .entry-submit {
    flex-direction: column;
    align-items: stretch;
  }
}
@media (max-width: 640px) {
  .entry-wrap {
    padding: 16px 12px 40px;
  }
  .entry-brand {
    margin: 0 2px 10px;
    font-size: 13px;
  }
  .entry-head {
    padding: 16px 14px;
    margin-bottom: 12px;
  }
  .entry-head .entry-title {
    font-size: 18px;
  }
  .entry-state {
    margin-top: 10px;
    padding: 8px 10px;
    font-size: 12.5px;
  }
  .entry-block {
    padding: 14px;
    margin-bottom: 12px;
  }
  .entry-block h2 {
    margin-bottom: 12px;
    font-size: 14.5px;
  }
  .entry-grid {
    gap: 10px;
  }
  .entry-row {
    padding: 10px 12px;
  }
  .entry-submit {
    padding: 14px;
    gap: 10px;
  }
  .entry-submit .btn {
    width: 100%;
    height: 40px;
    font-size: 14px;
  }
  .entry-block .btn.sm {
    height: 36px;
    padding: 0 12px;
    font-size: 13px;
    min-width: 0;
  }
}
</style>
