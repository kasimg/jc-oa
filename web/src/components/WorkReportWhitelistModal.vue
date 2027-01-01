<script setup lang="ts">
// 工作汇报白名单管理抽屉 (2026-12-24): 仅持 act:report.whitelist (人力资源总监/admin) 入口可见;
// 白名单员工免每日提醒、月度结算重算时整行不出现在结算名单, 仍可自愿提交。
// 2026-12-25 按考勤组挂入成员模式调整选人: 打开不预拉/不罗列全部员工, 输入关键字后才搜候选,
// 命中行可多选成 chip, 「加入白名单」按已选逐个提交; 读面 readWithToast, 写动作 submitWithToast。
import { onUnmounted, shallowRef, watch } from 'vue'
import { Check, UserMinus, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSearch from '@/components/OaSearch.vue'
import {
  WHITELIST_CANDIDATES, WHITELIST_ROWS, addWhitelistEmployee, loadWhitelistRows,
  removeWhitelistEmployee, searchWhitelistCandidates, type WhitelistCandidate,
} from '@/data/report'
import { reqSeq } from '@/utils/reqSeq'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const keyword = shallowRef('')
const reason = shallowRef('')
const busyId = shallowRef('')
const adding = shallowRef(false)
const picked = shallowRef<WhitelistCandidate[]>([])
const readSeq = reqSeq()

const hasKeyword = (): boolean => keyword.value.trim() !== ''

/** 仅拉白名单成员列表; 候选只在输入关键字后按需搜索 (空关键字不请求、不列全量员工) */
async function reloadAll(): Promise<void> {
  const my = readSeq.next()
  await readWithToast(() => Promise.all([
    loadWhitelistRows(),
    hasKeyword()
      ? searchWhitelistCandidates(keyword.value)
      : Promise.resolve().then(() => { WHITELIST_CANDIDATES.splice(0) }),
  ]), '读取工作汇报白名单失败，请重试')
  if (!readSeq.isLatest(my)) return
}

async function doSearch(): Promise<void> {
  const my = readSeq.next()
  if (!hasKeyword()) {
    WHITELIST_CANDIDATES.splice(0)
    return
  }
  await readWithToast(() => searchWhitelistCandidates(keyword.value), '搜索员工失败，请重试')
  if (!readSeq.isLatest(my)) return
}

watch(keyword, () => {
  if (open.value) void doSearch()
})

function isPicked(employeeId: string): boolean {
  return picked.value.some((p) => p.employeeId === employeeId)
}

/** 命中行点选/取消 (多选 chip 保留在框内, 跨关键字搜索不丢已选) */
function togglePick(c: WhitelistCandidate): void {
  if (isPicked(c.employeeId)) {
    picked.value = picked.value.filter((p) => p.employeeId !== c.employeeId)
  } else {
    picked.value = [...picked.value, { ...c }]
  }
}

function dropPick(employeeId: string): void {
  picked.value = picked.value.filter((p) => p.employeeId !== employeeId)
}

/** 逐个提交已选员工; 中途失败即停 (后端原句已由 submitWithToast 提示), 只保留未成功项 */
async function addPicked(): Promise<void> {
  if (adding.value || !picked.value.length) return
  adding.value = true
  const targets = [...picked.value]
  const done: string[] = []
  let allOk = true
  for (const c of targets) {
    const ok = await submitWithToast(
      () => addWhitelistEmployee(c.employeeId, reason.value), '')
    if (!ok) {
      allOk = false
      break
    }
    done.push(c.employeeId)
  }
  if (done.length) {
    const doneSet = new Set(done)
    picked.value = picked.value.filter((p) => !doneSet.has(p.employeeId))
    if (allOk) {
      reason.value = ''
      toast(`已加入白名单（${done.length} 人）`, 'ok')
    } else {
      toast(`已加入 ${done.length} 人，其余未加入`, 'err')
    }
    await reloadAll()
  }
  adding.value = false
}

async function remove(employeeId: string): Promise<void> {
  if (busyId.value || adding.value) return
  busyId.value = employeeId
  if (await submitWithToast(() => removeWhitelistEmployee(employeeId), '已移出白名单')) {
    await reloadAll()
  }
  busyId.value = ''
}

watch(open, (v) => {
  if (!v) {
    keyword.value = ''
    reason.value = ''
    picked.value = []
    WHITELIST_CANDIDATES.splice(0)
    return
  }
  keyword.value = ''
  reason.value = ''
  picked.value = []
  WHITELIST_CANDIDATES.splice(0)
  void reloadAll()
})
onUnmounted(() => { busyId.value = ''; adding.value = false })
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="personal"
    title="工作汇报白名单管理"
    @close="open = false"
  >
    <div class="space-y-5 pt-2">
      <p class="rounded-[8px] bg-panel px-3 py-2 text-[12.5px] leading-[1.7] text-ink-2">
        白名单内员工无需提交工作汇报：不发每日未交提醒，月度结算重算时整行不出现在结算名单；仍可自愿提交，照常进入列表与通知。
      </p>

      <OaModalCard>
        <div class="mb-2 text-[13px] font-semibold text-ink">
          加入白名单
        </div>
        <OaSearch
          v-model="keyword"
          :size="36"
          placeholder="输入姓名 / 工号 / 手机搜索在职员工"
        />
        <template v-if="hasKeyword()">
          <div
            v-if="picked.length"
            class="mt-2 flex flex-wrap gap-1.5"
          >
            <span
              v-for="p in picked"
              :key="p.employeeId"
              class="tag-chip inline-flex items-center gap-1"
            >
              {{ p.empName }} {{ p.empNo }}
              <button
                type="button"
                class="text-ink-3 hover:text-ink"
                aria-label="移除已选员工"
                @click="dropPick(p.employeeId)"
              >
                <X class="h-3 w-3" />
              </button>
            </span>
          </div>
          <div class="mt-2 max-h-[220px] overflow-y-auto rounded-[9px] border border-line">
            <div
              v-if="!WHITELIST_CANDIDATES.length"
              class="px-3 py-4 text-center text-[12.5px] text-ink-3"
            >
              没有匹配的在职员工
            </div>
            <button
              v-for="c in WHITELIST_CANDIDATES"
              :key="c.employeeId"
              type="button"
              class="flex w-full items-center justify-between gap-3 border-b border-line px-3 py-2 text-left last:border-b-0 hover:bg-panel-2"
              data-test="report-whitelist-candidate"
              @click="togglePick(c)"
            >
              <span class="min-w-0">
                <span class="block truncate text-[13px] text-ink">
                  {{ c.empName }} <span class="text-[12px] text-ink-3">{{ c.empNo }}</span>
                </span>
                <span class="block truncate text-[12px] text-ink-3">
                  {{ c.deptName || '未挂部门' }}
                </span>
              </span>
              <span
                class="grid h-5 w-5 shrink-0 place-items-center rounded-[5px] border"
                :class="isPicked(c.employeeId)
                  ? 'border-accent bg-accent text-white'
                  : 'border-line text-transparent'"
              >
                <Check class="h-3 w-3" />
              </span>
            </button>
          </div>
        </template>
        <p
          v-else
          class="mt-2 text-[12px] text-ink-3"
        >
          输入关键字搜索在职员工，命中的员工可多选后统一加入白名单
        </p>
        <OaFormField
          label="加入原因（可选）"
          hint="随加入操作留痕"
          class="mt-2"
        >
          <input
            v-model="reason"
            class="inp h-9 w-full text-[13px]"
            placeholder="填写加入原因"
          >
        </OaFormField>
        <div class="mt-2 flex justify-end">
          <button
            class="btn primary sm"
            type="button"
            :disabled="adding || busyId !== '' || !picked.length"
            @click="addPicked"
          >
            {{ adding ? '加入中…' : `加入白名单（${picked.length}）` }}
          </button>
        </div>
      </OaModalCard>

      <OaModalCard>
        <div class="mb-2 text-[13px] font-semibold text-ink">
          白名单成员（{{ WHITELIST_ROWS.length }}）
        </div>
        <div class="overflow-hidden rounded-[9px] border border-line">
          <div
            v-if="!WHITELIST_ROWS.length"
            class="px-3 py-4 text-center text-[12.5px] text-ink-3"
          >
            暂无白名单成员
          </div>
          <div
            v-for="r in WHITELIST_ROWS"
            :key="r.employeeId"
            class="flex items-center justify-between gap-3 border-b border-line px-3 py-2 last:border-b-0"
          >
            <div class="min-w-0">
              <div class="truncate text-[13px] text-ink">
                {{ r.employeeName }}
              </div>
              <div class="truncate text-[12px] text-ink-3">
                <span v-if="r.reason">{{ r.reason }} · </span>{{ r.operatorName }} · {{ r.createdAt }}
              </div>
            </div>
            <button
              class="btn sm shrink-0"
              type="button"
              :disabled="busyId !== '' || adding"
              @click="remove(r.employeeId)"
            >
              <UserMinus class="h-3.5 w-3.5" />移出
            </button>
          </div>
        </div>
      </OaModalCard>
    </div>
    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          type="button"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" />关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>