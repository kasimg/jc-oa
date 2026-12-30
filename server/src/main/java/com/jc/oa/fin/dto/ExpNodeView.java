package com.jc.oa.fin.dto;

/** expTree 行出参 (id/pid 给 E 编码形态, sys/enabled 恒出布尔)。 */
public record ExpNodeView(String id, String pid, String name, boolean sys, boolean enabled) {
}
