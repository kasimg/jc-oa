// 系统域共享开关 (刀D3 拆分下沉 2026-11-09): system.ts hub 与 systemMsgTpl 子模块单向引这里,
// 防 data 层值依赖环 —— 子模块禁回 import 父文件 (arch-guard 值依赖零环硬闸)。
import { domainOn } from '@/utils/apiDomains'

/** 开关状态导出给页面判断是否要等同步 Promise (页面本身不直接发请求) */
export const SYSTEM_API_ON: boolean = domainOn('system')
