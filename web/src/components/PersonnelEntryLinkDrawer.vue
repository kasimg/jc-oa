<script setup lang="ts">
// 入职登记链接抽屉 — 待入职行「登记链接」入口 (写 POST /intent/entry-link, 读 /intent/entry-submission)
// 打开即取链接 (有效未提交复用, 过期换新, 已提交照回); 有效未提交链接并排展示二维码供扫码填报,
// 同时保留链接与复制; 已提交/过期不展示二维码。本抽屉只展示与复制, 不改档案。
import { computed, ref, shallowRef, watch } from 'vue'
import { Download } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import KvGrid from '@/components/KvGrid.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { COPY_FAIL_MSG, copyText } from '@/utils/clipboard'
import { qrPngDataUrl } from '@/utils/qrcode'
import {
  createOrReuseEntryLink,
  entryLinkUrl,
  entryQrFileName,
  loadEntrySubmission,
  type EntryLink,
  type EntrySubmission,
} from '@/data/personnelEntryLink'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const props = defineProps<{ employeeId: string; employeeName: string }>()

const busy = ref(false)
const err = ref('')
const link = ref<EntryLink | null>(null)
const submission = ref<EntrySubmission | null>(null)

const url = computed(() => (link.value ? entryLinkUrl(link.value) : ''))
const submitted = computed(() => Boolean(link.value?.submittedAt))
const expired = computed(() => {
  if (!link.value || submitted.value) return false
  const at = Date.parse(link.value.expiresAt)
  return Number.isFinite(at) && at <= Date.now()
})
const showQr = computed(() => Boolean(url.value) && !submitted.value && !expired.value)
const qrFileName = computed(() => entryQrFileName(props.employeeName, props.employeeId))

const qrDataUrl = shallowRef('')
const qrErr = shallowRef('')
let qrSeq = 0

/** 生成当前链接二维码; 序号丢弃晚到结果, 失效/已提交态不生成 */
async function generateQr(target: string, active: boolean): Promise<void> {
  const seq = ++qrSeq
  qrDataUrl.value = ''
  qrErr.value = ''
  if (!active || !target) return
  try {
    const dataUrl = await qrPngDataUrl(target)
    if (seq === qrSeq) qrDataUrl.value = dataUrl
  } catch {
    if (seq === qrSeq) qrErr.value = '二维码生成失败，链接仍可复制'
  }
}

watch([link, submitted, expired], ([nextLink, isSubmitted, isExpired]) => {
  const nextUrl = nextLink ? entryLinkUrl(nextLink) : ''
  void generateQr(nextUrl, Boolean(nextUrl) && !isSubmitted && !isExpired)
}, { immediate: true })

const stateText = computed(() => {
  if (submitted.value) return '已提交'
  return expired.value ? '已过期' : '待填写'
})

const stateClass = computed(() => {
  if (submitted.value) return 'ok'
  return expired.value ? 'err' : 'warn'
})

function minuteText(v: string): string {
  return v ? v.replace('T', ' ').slice(0, 16) : '—'
}

const expiresText = computed(() => minuteText(link.value?.expiresAt ?? ''))
const submittedText = computed(() => minuteText(submission.value?.submittedAt ?? link.value?.submittedAt ?? ''))

const educationText = computed(() => {
  const row = submission.value?.blockRows['5']?.[0]
  if (!row) return '—'
  return [row.school, row.profession].filter(Boolean).join(' / ') || '—'
})

const workText = computed(() => {
  const row = submission.value?.blockRows['6']?.[0]
  if (!row) return '—'
  return [row.workName, row.workDuty].filter(Boolean).join(' / ') || '—'
})

function fieldText(key: string): string {
  return submission.value?.fields[key] || '—'
}

async function load(): Promise<void> {
  if (!props.employeeId) return
  busy.value = true
  err.value = ''
  const box: { link: EntryLink | null } = { link: null }
  const okd = await submitWithToast(async () => {
    box.link = await createOrReuseEntryLink(props.employeeId)
  }, '')
  if (okd && box.link) {
    const created = box.link
    link.value = created
    submission.value = null
    if (created.submittedAt) {
      await readWithToast(async () => {
        submission.value = await loadEntrySubmission(props.employeeId)
      }, '读取登记表提交内容失败')
    }
  } else {
    link.value = null
    err.value = '登记链接生成失败，请点「刷新状态」重试'
  }
  busy.value = false
}

async function onCopy(): Promise<void> {
  if (!url.value) return
  const okd = await copyText(url.value)
  toast(okd ? '链接已复制，可直接发给候选人' : COPY_FAIL_MSG, okd ? 'ok' : 'err')
}

async function onRefresh(): Promise<void> {
  await load()
  if (!err.value) toast('链接状态已刷新')
}

watch(open, (v) => {
  if (!v) return
  link.value = null
  submission.value = null
  void load()
})
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    title="入职登记链接"
    @close="open = false"
  >
    <template #subtitle>
      链接 7 天内有效，提交后只读。
    </template>

    <div
      v-if="busy"
      class="mt-5 rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
    >
      正在获取链接…
    </div>

    <div
      v-else-if="err"
      class="mt-5 rounded-[10px] border border-down/40 bg-down/5 px-4 py-6 text-center text-[12.5px] text-down"
    >
      {{ err }}
    </div>

    <template v-else-if="link">
      <OaModalCard class="mt-5">
        <div class="flex items-center gap-2">
          <span class="text-[13px] font-semibold text-ink">{{ employeeName || link.employeeId }}</span>
          <span
            class="badge"
            :class="stateClass"
          >{{ stateText }}</span>
          <span class="ml-auto text-[11.5px] text-ink-3">有效至 {{ expiresText }}</span>
        </div>

        <template v-if="submitted">
          <div
            v-if="submission"
            class="mt-4 border-t border-line pt-3"
            data-test="entry-submission-summary"
          >
            <div class="mb-3 text-[13px] font-semibold text-ink">
              提交摘要
            </div>
            <KvGrid
              :sections="[{
                items: [
                  { k: '手机', v: fieldText('mobile') },
                  { k: '邮箱', v: fieldText('email') },
                  { k: '现居住地', v: fieldText('residentialAddress'), wide: true },
                  { k: '教育经历', v: educationText },
                  { k: '工作经历', v: workText },
                ],
              }]"
            />
          </div>
          <p
            v-else
            class="mt-3 text-[12.5px] text-ink-3"
          >
            候选人已提交登记表，但提交内容读取失败。
          </p>
        </template>

        <div
          v-else-if="showQr"
          class="mt-4 flex flex-col items-center gap-2.5"
        >
          <img
            v-if="qrDataUrl"
            class="h-[200px] w-[200px] rounded-[8px] border border-line bg-panel p-1.5"
            :src="qrDataUrl"
            alt="入职登记二维码"
            data-test="entry-qr-img"
          >
          <div
            v-else-if="qrErr"
            class="flex h-[200px] w-[200px] items-center justify-center rounded-[8px] border border-dashed border-line px-3 text-center text-[12.5px] text-ink-3"
            data-test="entry-qr-err"
          >
            {{ qrErr }}
          </div>
          <div
            v-else
            class="flex h-[200px] w-[200px] items-center justify-center rounded-[8px] border border-dashed border-line text-[12.5px] text-ink-3"
            data-test="entry-qr-loading"
          >
            二维码生成中…
          </div>
          <a
            v-if="qrDataUrl"
            class="btn"
            :href="qrDataUrl"
            :download="qrFileName"
            data-test="entry-qr-download"
          >
            <Download class="h-[15px] w-[15px]" /> 保存二维码
          </a>
        </div>

        <OaFormField
          label="登记链接"
          class="mt-3"
        >
          <div class="flex items-center gap-2">
            <input
              class="inp h-9 w-full min-w-0 flex-1 text-[13px]"
              readonly
              :value="url"
              aria-label="入职登记链接"
            >
            <button
              class="btn sm"
              @click="onCopy"
            >
              复制
            </button>
          </div>
        </OaFormField>
        <p class="mt-2 text-[11.5px] text-ink-3">
          <template v-if="submitted">
            候选人已于 {{ submittedText }} 提交。
          </template>
          <template v-else-if="expired">
            链接已过期。
          </template>
          <template v-else>
            重新打开本人档案前链接一直有效。
          </template>
        </p>
      </OaModalCard>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn sm"
          :disabled="busy"
          @click="onRefresh"
        >
          刷新状态
        </button>
        <button
          class="btn sm primary"
          @click="open = false"
        >
          关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
