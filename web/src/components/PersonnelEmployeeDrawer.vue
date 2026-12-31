<script setup lang="ts">
// 员工详情抽屉 — 基本信息 + 离职记录 + 在途异动 (含「确认调岗生效」写入口)
// 只吃详情端点实有字段 (EmployeeDetailView: employee/latestLeave/transferPending/pendingTransferId),
// 异动一期只有「有无在途单 + 单 id」口径 —— 无轨迹列表端点就不造轨迹 UI (红线 G YAGNI)。
// pendingTransferId 非空时出「确认调岗生效」钮: 走 POST /personnel/transfer/confirm,
// PER-1xxx 拒因原句经 data 层折 Error 上屏 (submitWithToast 钦定收口)。
import { computed, ref, watch } from 'vue'
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import KvGrid, { type KvRow } from '@/components/KvGrid.vue'
import {
  confirmTransferForEmployee, fetchPersonnelDetail,
  type PersonnelDetail, type PersonnelRow,
} from '@/data/personnel'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 目标员工行 (列表「详情」传入, 只吃 id 再拉详情); null = 未选中 */
  row?: PersonnelRow | null
}>()
const open = defineModel<boolean>('open', { default: false })

const detail = ref<PersonnelDetail | null>(null)
const loading = ref(false)
const busy = ref(false)
const detailSeq = reqSeq()

async function loadDetail(): Promise<void> {
  const id = props.row?.id
  if (!id) {
    detail.value = null
    return
  }
  const my = detailSeq.next()
  loading.value = true
  try {
    const d = await fetchPersonnelDetail(id)
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中员工
    detail.value = d
  } catch (e) {
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到失败不再弹错
    // 读面失败提示 (写反馈仍收口 submitWithToast, 门面不吃读调用故这里手写 toast)
    toast(e instanceof Error && e.message ? e.message : '读取员工详情失败，请重试', 'err')
    detail.value = null
  } finally {
    if (detailSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
  }
}

watch(() => [open.value, props.row?.id] as const, ([isOpen]) => {
  if (isOpen) void loadDetail()
}, { immediate: true })

const employee = computed(() => detail.value?.employee ?? props.row ?? null)

const baseRows = computed<KvRow[]>(() => {
  const e = employee.value
  if (!e) return []
  return [
    { k: '工号', v: e.empNo || '—' },
    { k: '姓名', v: e.empName },
    { k: '性别', v: e.sexText || '—' },
    { k: '手机号', v: e.mobile || '—' },
    { k: '邮箱', v: e.email || '—', wide: true },
    { k: '在职状态', v: e.workStatusText },
    { k: '部门', v: e.departmentName || '—' },
    { k: '岗位', v: e.positionName || '—' },
    { k: '试用期月数', v: e.probationMonths === null ? '—' : `${e.probationMonths} 个月` },
    { k: '入职日期', v: e.hireDate || '—' },
    { k: '转正日期', v: e.formalDate || '—' },
    { k: '备注', v: e.remark || '—', wide: true },
  ]
})

const leaveRows = computed<KvRow[]>(() => {
  const l = detail.value?.leave
  if (!l) return []
  return [
    { k: '离职类型', v: l.leaveTypeText || '—' },
    { k: '确认状态', v: l.confirmStatusText || '—' },
    { k: '离职原因', v: l.leaveReasonText || l.leaveReasonDesc || '—' },
    { k: '申请日期', v: l.applyDate || '—' },
    { k: '最后工作日', v: l.leaveDate || '—' },
    { k: '原因说明', v: l.leaveReasonDesc || '—', wide: true },
    { k: '备注', v: l.remark || '—', wide: true },
  ]
})

/** 确认待生效调岗: 成功后原地重拉详情 (标记应回落 false), 列表与统计由 data 层写后重拉刷新 */
async function confirmTransfer(): Promise<void> {
  const id = props.row?.id
  if (!id || busy.value) return
  busy.value = true
  if (await submitWithToast(() => confirmTransferForEmployee(id), '调岗已生效')) {
    await loadDetail()
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="`员工详情 · ${employee?.empName ?? ''}`"
    @close="open = false"
  >
    <div class="mt-4 space-y-4">
      <p
        v-if="loading"
        class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
      >
        加载中…
      </p>
      <template v-else-if="employee">
        <!-- 基本信息 -->
        <section>
          <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
            基本信息
          </div>
          <KvGrid :rows="baseRows" />
        </section>

        <!-- 离职记录 -->
        <section>
          <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
            离职记录
          </div>
          <KvGrid
            v-if="detail?.leave"
            :rows="leaveRows"
          />
          <p
            v-else
            class="rounded-[10px] border border-dashed border-line px-4 py-4 text-center text-[12.5px] text-ink-3"
          >
            该员工从未办过离职，没有离职单
          </p>
        </section>

        <!-- 在途异动 (详情 DTO 只回标记与待生效单 id, 无轨迹列表 —— 按实有字段渲染) -->
        <section>
          <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
            异动轨迹
          </div>
          <div
            v-if="detail?.transferPending && detail.pendingTransferId"
            class="rounded-[10px] border border-line bg-panel-2 p-3"
          >
            <div class="flex flex-wrap items-center gap-2 text-[12.5px]">
              <span class="badge warn">
                待生效
              </span>
              <span class="text-ink">存在一张待生效的异动单（单号 {{ detail.pendingTransferId }}）</span>
            </div>
            <p class="mt-1.5 text-[11.5px] leading-[1.7] text-ink-3">
              确认后新部门/岗位立即写回主档。
            </p>
            <button
              class="btn primary sm mt-2"
              :disabled="busy"
              @click="confirmTransfer"
            >
              {{ busy ? '处理中…' : '确认调岗生效' }}
            </button>
          </div>
          <p
            v-else
            class="rounded-[10px] border border-dashed border-line px-4 py-4 text-center text-[12.5px] text-ink-3"
          >
            没有在途异动单
          </p>
        </section>
      </template>
      <p
        v-else
        class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
      >
        详情读取失败或该员工已被删除，可关闭后重试
      </p>
    </div>
    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
