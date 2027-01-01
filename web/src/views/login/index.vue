<script setup lang="ts">
// 登录页 — 对照原站 .login-shell 体系与截图 (docs/shots/ref-login.png)
// 双轨 (契约 docs/api-contracts/auth.md §3-6): C7 退役后缺省(未设置 VITE_API_DOMAINS)走真 /api/auth/login,
// 首登强制改密 (mustChangePassword) 就地切出改密卡; mock 轨 ('mock' 显式) 行为与接线前逐键不变。
import { ref } from 'vue'
import { AUTH_API_ON, apiChangePassword } from '@/data/auth'
import { useAuthStore } from '@/stores/auth'
import { REDIRECT_KEY, safeRedirect } from '@/utils/redirect'

const auth = useAuthStore()

const user = ref('')
const password = ref('')
const err = ref('')
const busy = ref(false)

// API 轨: 首登强制改密卡 (POST /api/auth/password 只认已建会话, 故先登录再改)
const pwdMode = ref(false)
const newPw = ref('')
const confirmPw = ref('')

/** 登录回跳目标 (2026-11-07 B6b): 守卫 / 401 出口带来的 ?redirect=, 只认合格站内地址, 不合格为空串照旧落点。
 *  强制改密卡不换页, 地址栏的 redirect 原样留着, 改密重登后同一出口回跳 */
const backTo = safeRedirect(new URLSearchParams(window.location.search).get(REDIRECT_KEY))

/**
 * 登录成功唯一出口 = 整页重载不 SPA 跳转 (冒烟发现 E 跨账号残影, 修刀 2026-10-30):
 * data 层模块级台账与 makeBoot 成功备忘是进程级单例, 路由内跳转会把上一账号灌过的
 * 台账原样带进新会话 —— 登录即重启整页, 与 http.ts 401 出口硬跳同款边界惯例。
 * 有回跳目标先回原页; 工作台退役 (2026-11-15 员工中心优化) 后全员落员工中心, 不再按角色二分。
 */
function enterHome(): void {
  if (backTo) {
    window.location.href = backTo
    return
  }
  window.location.href = '/mine'
}

/** 两轨共用的提交流: mock 查本地表, API 建 Cookie 会话 + 拉 /sysadmin/me 取中文角色名 */
async function submit(): Promise<void> {
  if (busy.value) return
  busy.value = true
  err.value = ''
  try {
    if (!AUTH_API_ON) {
      const hit = auth.login(user.value.trim(), password.value)
      if (!hit) {
        err.value = '账号或密码不正确，连续 5 次错误将锁定 10 分钟'
        return
      }
      enterHome()
      return
    }
    const out = await auth.loginApi(user.value.trim(), password.value)
    if (out.mustChangePassword) {
      // 后端 MustChangePasswordFilter 会 403 掉除 /api/auth/** 外的一切, 故此处只切卡不进页
      pwdMode.value = true
      newPw.value = ''
      confirmPw.value = ''
      return
    }
    enterHome()
  } catch (e) {
    // envelope message 原样上屏 (SYS-0001 凭证错 / SYS-0002 停用 / SYS-0003 锁定中)
    err.value = e instanceof Error ? e.message : String(e)
  } finally {
    busy.value = false
  }
}

/** 改密成功后用新口令重登一次: 重建成会话 + 回灌身份, 再进首页 */
async function submitPassword(): Promise<void> {
  if (busy.value) return
  err.value = ''
  if (newPw.value !== confirmPw.value) {
    err.value = '两次输入的新密码不一致'
    return
  }
  busy.value = true
  try {
    await apiChangePassword(password.value, newPw.value)
    const out = await auth.loginApi(user.value.trim(), newPw.value)
    if (out.mustChangePassword) {
      err.value = '改密后仍被要求修改初始密码，请联系管理员'
      return
    }
    pwdMode.value = false
    password.value = ''
    enterHome()
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
  } finally {
    busy.value = false
  }
}

function backToLogin(): void {
  pwdMode.value = false
  password.value = ''
  err.value = ''
}
</script>

<template>
  <div class="relative grid min-h-screen place-items-center overflow-hidden bg-page px-5 py-8">
    <div
      class="login-glow-a pointer-events-none absolute -left-[180px] -top-[260px] h-[620px] w-[620px] rounded-full blur-[60px]"
    />
    <div
      class="login-glow-b pointer-events-none absolute -bottom-[240px] -right-[160px] h-[560px] w-[560px] rounded-full blur-[60px]"
    />

    <div class="relative w-full max-w-[392px]">
      <div class="mb-[22px] grid justify-items-center text-center">
        <img
          src="/logo-lockup.png"
          alt="嘉创科技 GATRON DATA"
          class="max-w-[188px]"
        >
        <div class="mt-[18px] text-[17px] font-semibold tracking-[-.02em] text-ink">
          项目交付与财务中台
        </div>
        <div class="mt-[5px] text-[13px] text-ink-3">
          {{ pwdMode ? '首次登录须设置本人密码' : '登录后进入员工中心' }}
        </div>
      </div>

      <!-- 首登强制改密卡 (仅 API 轨会出现: 后端 must_change_password=true) -->
      <form
        v-if="pwdMode"
        class="card px-6 pb-[22px] pt-[26px] shadow-md"
        @submit.prevent="submitPassword"
      >
        <div class="mb-[14px] rounded-[9px] bg-panel-2 px-3 py-2.5 text-[12.5px] leading-[1.7] text-ink-2">
          账号 <b class="text-ink">{{ user }}</b> 仍是初始密码，须先改为本人密码才能进入系统。
          密码规则：至少 8 位，且同时包含字母与数字。
        </div>
        <div class="mb-[14px] flex flex-col gap-[6px]">
          <label
            class="text-[12.5px] font-semibold text-ink-2"
            for="login-new"
          >新密码</label>
          <input
            id="login-new"
            v-model="newPw"
            type="password"
            class="h-[42px] rounded-[10px] border border-line bg-panel-2 px-3 text-[13.5px] outline-none transition-colors placeholder:text-ink-3 focus:border-accent focus:bg-bg focus:ring-[3px] focus:ring-accent-soft"
            placeholder="请输入新密码"
            autocomplete="new-password"
          >
        </div>
        <div class="mb-1 flex flex-col gap-[6px]">
          <label
            class="text-[12.5px] font-semibold text-ink-2"
            for="login-confirm"
          >确认新密码</label>
          <input
            id="login-confirm"
            v-model="confirmPw"
            type="password"
            class="h-[42px] rounded-[10px] border border-line bg-panel-2 px-3 text-[13.5px] outline-none transition-colors placeholder:text-ink-3 focus:border-accent focus:bg-bg focus:ring-[3px] focus:ring-accent-soft"
            placeholder="请再次输入新密码"
            autocomplete="new-password"
          >
        </div>
        <div
          class="mb-[10px] ml-0.5 min-h-[17px] pt-1 text-[12.5px] text-down"
          :class="{ invisible: !err }"
        >
          {{ err || '占位' }}
        </div>
        <button
          type="submit"
          class="btn primary h-[46px] w-full text-[15px]"
        >
          修改并进入
        </button>
        <button
          type="button"
          class="mt-3 w-full text-[12.5px] text-ink-3 hover:text-ink-2"
          @click="backToLogin"
        >
          返回登录
        </button>
      </form>

      <form
        v-else
        class="card px-6 pb-[22px] pt-[26px] shadow-md"
        @submit.prevent="submit"
      >
        <div class="mb-[14px] flex flex-col gap-[6px]">
          <label
            class="text-[12.5px] font-semibold text-ink-2"
            for="login-user"
          >账号</label>
          <input
            id="login-user"
            v-model="user"
            class="h-[42px] rounded-[10px] border border-line bg-panel-2 px-3 text-[13.5px] outline-none transition-colors placeholder:text-ink-3 focus:border-accent focus:bg-bg focus:ring-[3px] focus:ring-accent-soft"
            placeholder="请输入账号"
            autocomplete="username"
          >
        </div>
        <div class="mb-1 flex flex-col gap-[6px]">
          <label
            class="text-[12.5px] font-semibold text-ink-2"
            for="login-password"
          >密码</label>
          <input
            id="login-password"
            v-model="password"
            type="password"
            class="h-[42px] rounded-[10px] border border-line bg-panel-2 px-3 text-[13.5px] outline-none transition-colors placeholder:text-ink-3 focus:border-accent focus:bg-bg focus:ring-[3px] focus:ring-accent-soft"
            placeholder="请输入密码"
            autocomplete="current-password"
          >
        </div>
        <div
          class="mb-[10px] ml-0.5 min-h-[17px] pt-1 text-[12.5px] text-down"
          :class="{ invisible: !err }"
        >
          {{ err || '占位' }}
        </div>
        <button
          type="submit"
          class="btn primary h-[46px] w-full text-[15px]"
        >
          登录
        </button>
      </form>

      <div class="mt-[18px] text-center text-[11.5px] leading-[1.7] text-ink-3">
        <div>© 2026 镇江嘉创网络科技有限公司</div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.login-glow-a {
  background: radial-gradient(circle, color-mix(in srgb, var(--color-accent) 16%, transparent) 0%, transparent 70%);
}
.login-glow-b {
  background: radial-gradient(circle, color-mix(in srgb, var(--color-accent-2) 13%, transparent) 0%, transparent 70%);
}
</style>
