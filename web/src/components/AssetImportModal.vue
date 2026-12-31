<script setup lang="ts">
// 批量导入弹窗 (2026-10-14 自 views/assets/index.vue 抽出, A4 巨页拆分):
// 双轨分流 —— 真轨 (ASSET_API_ON) csv/txt/xlsx/xls 一律交后端文件端点 (预览 /asset/import/preview,
// 落库 /asset/import/file, 前端不读 xlsx); mock 轨仍本地解析 CSV, 选到 xlsx/xls 显式提示「需真后端」。
// 两轨都折算成同一个 ImportPreviewVM, 一套渲染吃两轨。AS6 只建不覆盖 + 编号人工化 (2026-10-20):
// 编号列必读必判重 (缺号/超长/重号行整行跳过), 判重只用编号 (2026-10-22 编码化, SN/组合判重退役),
// 有问题的行不计入将新建数, 其余照常。2026-10-21 铁律改口径: 持有人+起提日期可导 (补记领用),
// 只剩「状态」只导出不导入; 文件自相矛盾 (持有人+状态「闲置」) 走 warns 警示块, 行照常导。
import { computed, ref, shallowRef, watch } from 'vue'
import { Upload } from 'lucide-vue-next'
import { Download, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTable from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import type { OaCol } from '@/components/OaTable.vue'
import {
  applyImport, assetImportFile, assetImportPreview, ASSET_API_ON, downloadAssetTemplate,
  parseImportCsv, previewVm,
  type AssetImportParsed, type ImportPreviewVM,
} from '@/data/assets'
import { toast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })

const preview = ref<ImportPreviewVM | null>(null)
const importErr = ref('')
const parsing = ref(false)
const importing = ref(false)
let parsedLocal: AssetImportParsed | null = null // mock 轨本地解析结果 (确认落库吃它)
let pickedFile: File | null = null // 真轨待上传文件 (预览与落库同一份)
const { isDirty } = useFormDirty(() => ({
  preview: preview.value,
  file: pickedFile
    ? { name: pickedFile.name, size: pickedFile.size, lastModified: pickedFile.lastModified }
    : null,
}), open)

const isSpreadsheet = (name: string): boolean => /\.(xlsx|xls)$/i.test(name)

// ──── 预览「要建档的内容」表 (OaTable 刀4): maxHeight 模式原样 —— 原 max-h-[260px] overflow-auto
// 容器内滚动保留 (OaTable 在容器内自然高度, 表头吸顶随容器滚动同原形态); 原「首 100 行」切片进
// rows, 分页条切片展示, 超 100 行的「另有 N 行」提示照原留在表下; 换文件预览回第一页 ────
type ChangedRow = ImportPreviewVM['changed'][number]
const chgPage = shallowRef(1)
const chgPageSize = shallowRef(20)
watch(() => preview.value, () => { chgPage.value = 1 })
const chgRows = computed<ChangedRow[]>(() => preview.value?.changed.slice(0, 100) ?? [])
const chgCols: OaCol<ChangedRow>[] = [
  { key: 'lineNo', title: '行', width: 'w-[52px]', text: (r) => String(r.lineNo) },
  { key: 'op', title: '操作', width: 'w-[76px]', type: 'badge', text: () => '新增', tone: () => 'up' },
  { key: 'code', title: '编号', width: 'w-[150px]', tdClass: 'font-mono text-[11.5px]', text: (r) => r.code },
  { key: 'name', title: '名称', width: 'w-[130px]', strong: true, tdClass: 'text-[12.5px]', text: (r) => r.name },
  { key: 'detail', title: '要建档的内容', tdClass: 'text-[11.5px] leading-[1.7]', text: (r) => r.detail },
]

function reset(): void {
  preview.value = null
  importErr.value = ''
  parsedLocal = null
  pickedFile = null
}

function fail(e: unknown): void {
  importErr.value = e instanceof Error && e.message ? e.message : String(e)
}

function onImportFile(ev: Event): void {
  const input = ev.target as HTMLInputElement
  const f = input.files?.[0]
  input.value = ''
  if (!f) return
  reset()
  if (ASSET_API_ON) {
    pickedFile = f
    parsing.value = true
    assetImportPreview(f)
      .then((vm) => { preview.value = vm })
      .catch((e) => { fail(e); pickedFile = null })
      .finally(() => { parsing.value = false })
    return
  }
  if (isSpreadsheet(f.name)) {
    importErr.value = '本地 (mock) 轨不解析 xlsx/xls —— 请改用 CSV，或开启真接口 (VITE_API_DOMAINS 含 asset)'
    return
  }
  parsing.value = true
  const r = new FileReader()
  r.onload = () => {
    // 解析器会抛「没找到名称列」这类整表级错误, 照 SRC 显示在框内而不是弹窗外
    try {
      parsedLocal = parseImportCsv(String(r.result ?? ''))
      preview.value = previewVm(parsedLocal)
    } catch (e) {
      fail(e)
      parsedLocal = null
    } finally {
      parsing.value = false
    }
  }
  r.readAsText(f)
}

async function onDownloadTemplate(): Promise<void> {
  try {
    await downloadAssetTemplate()
  } catch (e) {
    fail(e)
  }
}

async function doImport(): Promise<void> {
  if (!preview.value) { importErr.value = '请先选择文件'; return }
  importing.value = true
  importErr.value = ''
  let out: { created: number; skipped: number }
  try {
    out = pickedFile ? await assetImportFile(pickedFile) : await applyImport(parsedLocal as AssetImportParsed)
  } catch (e) {
    fail(e) // 服务端 AST-0012 或写闸 403 原句
    importing.value = false
    return
  }
  importing.value = false
  if (!out.created) { importErr.value = '表里没有可导入的行'; return }
  open.value = false
  reset()
  toast(`导入完成：新增 ${out.created} 件`
    + (out.skipped ? `，${out.skipped} 行有问题未导入` : ''))
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="admin"
    title="批量导入固定资产"
    :dirty="isDirty"
    :busy="importing"
    @close="open = false"
  >
    <OaModalCard
      tone="accent"
      body-class="px-4 py-2.5 text-[12px] leading-[1.8] text-ink-2"
    >
      <b>规则</b>：模板 = 导出台账的列名，<b>xlsx / csv 都收</b>。
    </OaModalCard>
    <OaModalCard>
      <div class="flex items-center gap-2">
        <label class="btn cursor-pointer">
          <Upload class="h-4 w-4" /> 选择文件<input
            type="file"
            class="hidden"
            accept=".csv,.txt,.xlsx,.xls"
            @change="onImportFile"
          >
        </label>
        <button
          class="btn"
          @click="onDownloadTemplate"
        >
          <Download class="h-3.5 w-3.5" /> 下载模板
        </button>
      </div>
      <div
        v-if="parsing"
        class="mt-2 text-[11.5px] text-ink-3"
      >
        解析中…
      </div>
      <div
        v-if="importErr"
        class="mt-2 text-[12.5px] text-down"
      >
        {{ importErr }}
      </div>
    </OaModalCard>

    <template v-if="preview">
      <!-- 3 KPI 卡 (SRC Assets.vue:643-652): 解析到 = 将新建 + 有问题 (每条数据行必属其一;
           判重编码化 2026-10-22, 重复卡退役) -->
      <div class="mt-4 grid grid-cols-3 gap-3">
        <div class="rounded-lg bg-panel-2 px-4 py-3">
          <div class="text-[12px] text-ink-3">
            解析到
          </div>
          <div class="num mt-1 text-[17px] font-bold text-ink">
            {{ preview.add + preview.bad }} 行
          </div>
        </div>
        <div class="rounded-lg bg-panel-2 px-4 py-3">
          <div class="text-[12px] text-ink-3">
            将新建
          </div>
          <div class="num mt-1 text-[17px] font-bold text-ink">
            {{ preview.add }} 件
          </div>
        </div>
        <div class="rounded-lg bg-panel-2 px-4 py-3">
          <div class="text-[12px] text-ink-3">
            有问题不导入
          </div>
          <div
            class="num mt-1 text-[17px] font-bold"
            :class="preview.bad ? 'text-down' : 'text-ink'"
          >
            {{ preview.bad }} 行
          </div>
        </div>
      </div>

      <!-- 派生列被忽略: 整表只提示一次 (SRC :654) -->
      <div
        v-if="preview.ignored.length"
        class="mt-3 rounded-md bg-info-soft px-4 py-2.5 text-[12px] leading-[1.7] text-ink-2"
      >
        表里的「{{ preview.ignored.join('」「') }}」列会被忽略。
      </div>

      <!-- 问题行清单 (SRC :657-663) -->
      <div
        v-if="preview.issues.length"
        class="mt-3 rounded-md bg-warn-soft px-4 py-2.5 text-[12px] leading-[1.7] text-warn"
      >
        <b>下列行不会导入</b>，其余行照常导入：
        <div
          v-for="i in preview.issues.slice(0, 12)"
          :key="i.lineNo"
          class="text-ink-2"
        >
          第 {{ i.lineNo }} 行「{{ i.name }}」：{{ i.why }}
        </div>
        <div
          v-if="preview.issues.length > 12"
          class="text-ink-2"
        >
          …另有 {{ preview.issues.length - 12 }} 条
        </div>
      </div>

      <!-- 文件自相矛盾警示 (2026-10-21): 持有人非空 + 状态列「闲置」—— 行照常导, 只提示补记领用后是在用 -->
      <div
        v-if="preview.warns.length"
        class="mt-3 rounded-md bg-warn-soft px-4 py-2.5 text-[12px] leading-[1.7] text-warn"
      >
        <b>下列行的「状态」列与持有人自相矛盾</b>，照常导入（按持有人补记领用，显示为在用）：
        <div
          v-for="w in preview.warns.slice(0, 12)"
          :key="`w${w.lineNo}`"
          class="text-ink-2"
        >
          第 {{ w.lineNo }} 行「{{ w.name }}」：{{ w.why }}
        </div>
        <div
          v-if="preview.warns.length > 12"
          class="text-ink-2"
        >
          …另有 {{ preview.warns.length - 12 }} 条
        </div>
      </div>

      <!-- 要建档的内容表 (每行都是新增, 编号人工化: 用表里自带的编号落库) -->
      <div
        v-if="preview.changed.length"
        class="mt-3 max-h-[260px] overflow-auto rounded-md border border-line"
      >
        <OaTable
          v-model:page="chgPage"
          v-model:page-size="chgPageSize"
          :cap="false"
          :cols="chgCols"
          :rows="chgRows"
          :row-key="(r: ChangedRow) => r.lineNo"
        />
        <div
          v-if="preview.changed.length > 100"
          class="px-4 py-2 text-[11.5px] text-ink-3"
        >
          …另有 {{ preview.changed.length - 100 }} 行，确认后一并导入
        </div>
      </div>
      <div
        v-else-if="!preview.bad"
        class="mt-3 text-[12px] text-ink-3"
      >
        表里没有可导入的行
      </div>
    </template>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="importing || parsing"
          @click="doImport"
        >
          <Upload class="h-3.5 w-3.5" /> {{ importing ? '导入中…' : '确认导入' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
