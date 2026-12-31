<script setup lang="ts">
// 部门/岗位 Excel 导入弹窗 — 两步协议 (上传落盘拿 filePath → 选新增/更新再落库)
// 结果展示 success/errorCount; 有错误行才给「下载错误明细」, 错误 Excel 由服务端生成
import { computed, ref, watch } from 'vue'
import { Upload, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  downloadOrgErrorExcel, runOrgImport, uploadOrgImport, type OrgImportResult,
} from '@/data/org'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ kind: 'department' | 'position' }>()
const emit = defineEmits<{ imported: [] }>()
const open = defineModel<boolean>('open', { default: false })
const file = ref<File | null>(null)
const mode = ref<'add' | 'update'>('add')
const busy = ref(false)
const result = ref<OrgImportResult | null>(null)
const filePath = ref('')
const input = ref<HTMLInputElement | null>(null)
const { isDirty } = useFormDirty(() => ({
  file: file.value
    ? { name: file.value.name, size: file.value.size, lastModified: file.value.lastModified }
    : null,
  mode: mode.value,
}), open)

const label = computed(() => (props.kind === 'department' ? '部门' : '岗位'))

watch(open, (isOpen) => {
  if (!isOpen) return
  file.value = null
  filePath.value = ''
  mode.value = 'add'
  result.value = null
})

function pick(event: Event): void {
  const target = event.target as HTMLInputElement
  file.value = target.files?.[0] ?? null
  filePath.value = ''
  result.value = null
}

function clearFile(): void {
  file.value = null
  filePath.value = ''
  result.value = null
  if (input.value) input.value.value = ''
}

async function save(): Promise<void> {
  const picked = file.value
  if (!picked || busy.value) return
  busy.value = true
  const ok = await submitWithToast(async () => {
    const path = filePath.value || await uploadOrgImport(picked)
    filePath.value = path
    result.value = await runOrgImport(props.kind, mode.value === 'update', path)
  }, '导入完成')
  if (ok) emit('imported')
  busy.value = false
}

async function downloadErrors(): Promise<void> {
  const url = result.value?.errorExcelUrl
  if (!url) return
  await submitWithToast(() => downloadOrgErrorExcel(url), '')
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="hr"
    :title="`导入${label}`"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      只收 .xlsx / .xls，单个文件不超过 10MB。
    </template>
    <OaModalCard title="导入配置">
      <div class="space-y-3">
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
      </div>
    </OaModalCard>

    <OaModalCard
      v-if="result"
      :tone="result.errorCount ? 'section' : 'accent'"
      :body-class="result.errorCount ? 'px-3.5 py-2.5 rounded-[10px] bg-warn-soft text-[12.5px] leading-[1.8] text-warn' : 'px-3.5 py-2.5 text-[12.5px] leading-[1.8] text-ink-2'"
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
