// 组织域共享开关 (刀D1 拆分下沉 2026-11-09): org.ts hub 与各 orgXxx 子模块单向引这里,
// 防 data 层值依赖环 —— 子模块禁回 import 父文件 (arch-guard 值依赖零环硬闸), 共享口径下沉到不成环一侧。
import { domainOn } from '@/utils/apiDomains'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓 C7 口径一致) */
export const ORG_API_ON: boolean = domainOn('org')
