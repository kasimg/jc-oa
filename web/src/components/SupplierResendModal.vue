<script setup lang="ts">
// 供应商「重发门户口令」两段式弹窗 — 对照 docs/shots/sync/sync-ref-supplier-resend.png / -resend-done.png (R04/F16)
// 列表页行尾「重发口令」与详情页头部「重发门户口令」共用。
// 本仓邀约为一次性 token 链接 (AGENTS.md「供应商邀约流」有意偏离): 弹窗结构/两段式/按钮照原站,
// 口令生成相关措辞按 token 语义适配 (生成链接、对方打开后自设密码), 不回退明文口令。
// 账号/从未登录为演示口径 (sys_user 无 last_login, S 线): 邀约建号档 1 个账号, 建号后停在「待供应商完善」= 从未登录。
import { computed, ref } from 'vue'
import { AlertTriangle, Check, Copy, Info, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { accountOf, resendInvite, type Supplier } from '@/data/suppliers'
import { inviteMessage } from '@/biz/supplier'
import { COPY_FAIL_MSG, copyText } from '@/utils/clipboard'
import { toast } from '@/stores/toast'
import { SUPPLIER_STATES } from '@/biz/state-texts.gen';

const props = defineProps<{ sup: Supplier }>()
const emit = defineEmits<{ close: [] }>()

const step = ref<1 | 2>(1)
const busy = ref(false)
const err = ref('')
const url = ref('')
const account = ref('')
const copied = ref(false)

/** 演示口径: 建号档 1 个账号; 从未登录 = 建号后仍停在「待供应商完善」 */
const acct = computed(() => (props.sup.createdAt ? accountOf(props.sup.id) : ''))
const neverLoggedIn = computed(() => props.sup.status === SUPPLIER_STATES.pending)

// 原站打开时唯一账号已默认选中 (基准快照 selected), 不停在「请选择」
const picked = ref(acct.value)
// 账号选项换装 OaSelect (2026-11-05 统一刀): 头部空值槽词面照原「请选择」(可选回清空, 生成钮 !picked 禁用判据不动)
const acctOpts = computed(() => [
  { v: '', t: '请选择' },
  { v: acct.value, t: `${acct.value} · ${props.sup.name}${neverLoggedIn.value ? ' · 从未登录' : ''}` },
])

/** 已激活过 = 非「待供应商完善」壳档: 重发对它的实际语义是重置密码通道, 文案按实际行为挑明
 *  (F7: 原口令在新链接完成重设前仍可登录, 不承诺「立即失效」) */
const alreadyActive = computed(() => props.sup.status !== SUPPLIER_STATES.pending)

async function genNew(): Promise<void> {
  if (busy.value) return
  busy.value = true
  err.value = ''
  try {
    const res = await resendInvite(props.sup.id)
    url.value = res.url
    account.value = res.account
    copied.value = false
    step.value = 2
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
  } finally {
    busy.value = false
  }
}

const linkBox = ref<HTMLInputElement | null>(null)

/**
 * 复制失败要说得出话、还要给一条能照着做的路 (F107, SRC SupplierResend.vue:62-69)。
 * 裸 IP + http 打开时 navigator.clipboard 整个是 undefined：原先这一句直接抛 TypeError，
 * 人却看见钮变成「已复制」—— 而这条链接是本弹窗唯一的产物，复制不出来重发就白做一遍。
 */
async function copyLink(): Promise<void> {
  if (await copyText(url.value)) {
    copied.value = true
    setTimeout(() => (copied.value = false), 1500)
    return
  }
  linkBox.value?.select()
  toast(COPY_FAIL_MSG, 'err')
}

/** 整段转发: 与邀约完成弹窗同口径, 链接+账号+自设密码提示一条发走 */
async function copyAll(): Promise<void> {
  if (await copyText(inviteMessage(props.sup.name, account.value, url.value))) {
    toast('已复制整段邀请消息，可直接发给对方', 'ok')
    return
  }
  toast(COPY_FAIL_MSG, 'err')
}
</script>

<template>
  <!-- 壳收编通用 Drawer (Z2f): 宽 632 / z-50 缺省 / 面板级滚动(壳原生); px-7 与 17px 头随壳 px-8/20px 吸收(Z2a/e 口径), role/aria 随壳不设(壳 25 消费方同口径) -->
  <Drawer
    :open="true"
    :title="step === 1 ? '重发门户口令' : '新链接已生成'"
    size="sm"
    @close="emit('close')"
  >
    <template #subtitle>
      <template v-if="step === 1">
        {{ sup.name }} · 生成新的一次性登录链接，上一条立即失效
      </template>
      <template v-else>
        链接只显示这一次 —— 上一条邀请链接已作废
      </template>
    </template>

    <!-- 第一段: 选账号 + 说明 -->
    <div
      v-if="step === 1"
      class="py-2"
    >
      <!-- 一家供应商名下没有门户账号 = 主档与账号没成对落下 (SRC SupplierResend.vue:75-78)。
           这一条不是提示是**警示**：列表给了「重发口令」的钮、点开却没有任何账号可选，
           不说清「它不该出现」，人只会以为自己点错了 —— 而真正要做的动作在另一页。 -->
      <div
        v-if="!acct"
        class="flex items-start gap-2 rounded-[9px] bg-warn-soft px-4 py-3 text-[12.5px] leading-[1.8] text-warn"
      >
        <AlertTriangle class="mt-[3px] h-4 w-4 shrink-0" />
        <span>这家供应商名下没有门户账号。</span>
      </div>
      <template v-else>
        <label class="text-[12.5px] font-semibold text-ink-2">重发给哪个账号 <span class="text-down">*</span></label>
        <OaSelect
          v-model="picked"
          class="mt-1.5 w-full"
          size="md"
          :options="acctOpts"
        />
      </template>
      <div class="mt-3.5 flex items-start gap-2 rounded-[9px] bg-accent-soft px-4 py-3 text-[12.5px] leading-[1.8] text-ink-2">
        <Info class="mt-[3px] h-4 w-4 shrink-0 text-accent" />
        <span>重发之后上一条邀请链接立即失效。<template v-if="alreadyActive">该供应商已设置过登录密码 —— 对方在新链接里完成密码重设后即改用新密码，在此之前原密码仍可登录。</template></span>
      </div>
      <div
        v-if="err"
        class="mt-2 text-[12.5px] font-semibold text-down"
      >
        {{ err }}
      </div>
    </div>

    <!-- 第二段: 链接只显示一次 -->
    <div
      v-else
      class="py-2"
    >
      <div class="mt-4">
        <div class="text-[12.5px] font-semibold text-ink-2">
          登录链接
        </div>
        <input
          ref="linkBox"
          :value="url"
          readonly
          class="inp mt-1.5 h-9 w-full rounded-[9px] bg-panel-2 px-3 font-mono text-[12px]"
        >
        <div class="mt-2 flex items-center gap-2">
          <button
            class="btn sm"
            @click="copyLink"
          >
            <Copy class="h-[14px] w-[14px]" /> {{ copied ? '已复制' : '复制' }}
          </button>
          <button
            class="btn sm primary"
            @click="copyAll"
          >
            <Copy class="h-[14px] w-[14px]" /> 复制整段
          </button>
        </div>
        <div class="mt-1.5 text-[11.5px] text-ink-3">
          一次性链接 · 7 天有效 · 只发给这家供应商的对接人；对方打开后核对账号、自设登录密码
        </div>
      </div>
      <div class="mt-4 iw-l">
        <div class="text-[12.5px] font-semibold text-ink-2">
          登录账号
        </div>
        <input
          :value="account"
          readonly
          class="inp mt-1.5 h-9 w-full rounded-[9px] bg-panel-2 px-3 font-mono text-[12.5px]"
        >
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-between">
        <span class="text-[12px] text-ink-3">
          <template v-if="step === 1">口令由对方打开链接后自设，系统不存档</template>
          <template v-else>关掉窗口后链接不可再查</template>
        </span>
        <div class="flex gap-2">
          <button
            v-if="step === 1"
            class="btn"
            @click="emit('close')"
          >
            <X class="h-[14px] w-[14px]" /> 取消
          </button>
          <button
            v-if="step === 1"
            class="btn primary"
            :class="!picked || busy ? 'cursor-default opacity-50' : ''"
            :disabled="!picked || busy"
            @click="genNew"
          >
            <Check class="h-[14px] w-[14px]" /> {{ busy ? '生成中…' : '生成新链接' }}
          </button>
          <button
            v-else
            class="btn primary"
            @click="emit('close')"
          >
            <Check class="h-[14px] w-[14px]" /> 我已复制，关闭
          </button>
        </div>
      </div>
    </template>
  </Drawer>
</template>
