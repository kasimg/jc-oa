<script setup lang="ts">
// 花名册 Excel 导入弹窗 — 一步 multipart (file + mode), 照 OrgExcelImportModal 收口模板。
// mode 1 新增落待入职 / 2 按工号更新 (空白单元格保留原值); 有坏行时给错误明细下载。
import { ref, watch } from 'vue'
import { Upload, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  downloadRosterFile, importRosterWorkbook, type RosterImportResult,
} from '@/data/personnelRoster'
import { submitWithToast } from '@/stores/toast'

const emit = defineEmits<{ imported: [] }>()
const open = defineModel<boolean>('open', { default: false })
const file = ref<File | null>(null)
const mode = ref<'add' | 'update'>('add')
const busy = ref(false)
const result = ref<RosterImportResult | null>(null)
const input = ref<HTMLInputElement | null>(null)
const { isDirty } = useFormDirty(() => ({ file: file.value, mode: mode.value }), open)

watch(open, (isOpen) => {
  if (!isOpen) return
  file.value = null
  mode.value = 'add'
  result.value = null
})

function pick(event: Event): void {
  const target = event.target as HTMLInputElement
  file.value = target.files?.[0] ?? null
  result.value = null
}

function clearFile(): void {
  file.value = null
  result.value = null
  if (input.value) input.value.value = ''
}

async function save(): Promise<void> {
  const picked = file.value
  if (!picked || busy.value) return
  busy.value = true
  const ok = await submitWithToast(
    async () => {
      result.value = await importRosterWorkbook(picked, mode.value === 'update' ? 2 : 1)
    },
    '导入完成',
  )
  if (ok) emit('imported')
  busy.value = false
}

async function downloadErrors(): Promise<void> {
  const url = result.value?.errorExcelUrl
  if (!url) return
  await submitWithToast(() => downloadRosterFile(url), '')
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="hr"
    title="导入花名册"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      按「导出花名册」得到的表格作为模板填写（列头同名即可，顺序不限）；一行一人。
      只收 .xlsx / .xls；新增模式表头须含「姓名」，更新模式须含「工号」。
    </template>
    <OaModalCard>
      <div class="space-y-4">
        <OaFormField
          label="选择文件"
          required
        >
          <div class="flex flex-wrap items-center gap-2">
            <input
              ref="input"
              class="hidden"
              type="file"
              accept=".xlsx,.xls"
              @change="pick"
            >
            <button
              class="btn sm"
              type="button"
              @click="input?.click()"
            >
              选择 xlsx 文件
            </button>
            <span class="text-[12.5px] text-ink-2">{{ file?.name || '未选择文件' }}</span>
            <button
              v-if="file"
              class="btn xs"
              type="button"
              @click="clearFile"
            >
              重选
            </button>
          </div>
        </OaFormField>

        <OaFormField
          label="导入方式"
          required
        >
          <div class="flex gap-2">
            <label
              class="flex flex-1 cursor-pointer items-start gap-2 rounded-[10px] border px-3 py-2.5 text-[12.5px]"
              :class="mode === 'add' ? 'border-accent bg-accent-soft' : 'border-line'"
            >
              <input
                v-model="mode"
                class="mt-0.5 h-4 w-4 accent-accent"
                type="radio"
                value="add"
              >
              <span>
                <span class="block font-semibold text-ink">新增</span>
              </span>
            </label>
            <label
              class="flex flex-1 cursor-pointer items-start gap-2 rounded-[10px] border px-3 py-2.5 text-[12.5px]"
              :class="mode === 'update' ? 'border-accent bg-accent-soft' : 'border-line'"
            >
              <input
                v-model="mode"
                class="mt-0.5 h-4 w-4 accent-accent"
                type="radio"
                value="update"
              >
              <span>
                <span class="block font-semibold text-ink">更新</span>
              </span>
            </label>
          </div>
        </OaFormField>

        <div
          v-if="result"
          class="rounded-[10px] border px-3.5 py-3 text-[12.5px] leading-[1.8]"
          :class="result.errorCount ? 'border-warn/40 bg-warn-soft text-warn' : 'border-line bg-panel-2/60 text-ink-2'"
        >
          <div>成功 {{ result.success }} 行，失败 {{ result.errorCount }} 行。</div>
          <div
            v-if="result.errorCount"
            class="mt-1 flex items-center gap-2"
          >
            <span>失败原因逐行列在错误明细里：</span>
            <button
              class="btn xs"
              type="button"
              @click="downloadErrors"
            >
              下载错误明细
            </button>
          </div>
        </div>
      </div>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
        <button
          class="btn primary"
          :disabled="busy || !file"
          @click="save"
        >
          <Upload class="h-3.5 w-3.5" /> {{ busy ? '导入中…' : '开始导入' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
