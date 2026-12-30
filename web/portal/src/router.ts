import { createRouter, createWebHistory } from 'vue-router'
import { portalPathOff, portalState } from '@/biz/portal'
import { SUPPLIERS } from '@/data/suppliers'
import { loginRoute } from '@/utils/redirect'
import { PORTAL_API_ON, sessionAlive } from './data'
import { clearSession, loadSession } from './session'

// 门户路由 path 照原站 /portal/*; 登录与邀请落地页公开, 其余需 session
export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: () => import('./views/login/index.vue'), meta: { title: '登录', public: true } },
    { path: '/invite/:token', component: () => import('./views/invite/index.vue'), meta: { title: '入驻邀请', public: true } },
    {
      path: '/portal',
      component: () => import('./PortalLayout.vue'),
      children: [
        { path: '', component: () => import('./views/home/index.vue'), meta: { title: '首页' } },
        { path: 'messages', component: () => import('./views/messages/index.vue'), meta: { title: '消息通知' } },
        { path: 'projects', component: () => import('./views/projects/index.vue'), meta: { title: '我的项目' } },
        // 项目详情只读页 (F140, SRC /portal/projects/:id → PortalProject.vue)
        { path: 'projects/:id', component: () => import('./views/projects/detail.vue'), meta: { title: '项目详情' } },
        { path: 'settle', component: () => import('./views/settle/index.vue'), meta: { title: '结算与对账' } },
        { path: 'profile', component: () => import('./views/profile/index.vue'), meta: { title: '我的资料' } },
      ],
    },
    { path: '/', redirect: '/portal' },
    { path: '/:pathMatch(.*)*', redirect: '/portal' },
  ],
})

// 可见性守卫 (F141, SRC router/index.js:255-271) —— 钉住的是导航不是接口, 只管别让他走到
// 还不该他去的地方; 侧边栏灰项与这里是同一份口径 (biz/portal 的 portalPathOff):
// ① 待完善: 主档是空的, 点进项目/结算全是空页面 —— 守卫不再单独硬钉 (甲2, 与菜单口径合一):
//    pending 只开 首页/消息/资料, 项目/结算(含详情动态段)敲地址进来也送回资料页 (档案没取回=不拦);
// ② blocked 档本仓无 work 区, portalPathOff 恒放行 —— 函数仍落, 保口径单源。
// ③ F8: 直敲 URL 全页刷新时 mock 档案不在, 会话活性向服务端探一次 (每页加载一次, 401 踢登录)。
// (待改密锁页分支已删: 强制改密改在登录页就地切卡, 待改密会话根本不落地, 守卫无可锁)
// ④ 登录回跳 (2026-11-07 B6b, 与主站同口径同单源 utils/redirect): 踢登录时把要去的站内地址带进
//    ?redirect=, 登录成功回到原页 —— 回跳目标照样再过本守卫, 待完善档仍被①送回资料页。
let sessionVerified = false
router.beforeEach(async (to) => {
  if (to.meta.public) return true
  const sess = loadSession()
  if (!sess) return loginRoute(to.fullPath)
  if (!sessionVerified) {
    sessionVerified = true
    if (PORTAL_API_ON && !(await sessionAlive())) {
      clearSession()
      return loginRoute(to.fullPath)
    }
  }
  const sup = SUPPLIERS.find((s) => s.id === sess.sid) ?? null
  if (portalPathOff(to.path, portalState(sup))) return '/portal/profile'
  return true
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} · 供应商门户` : '供应商门户'
})
