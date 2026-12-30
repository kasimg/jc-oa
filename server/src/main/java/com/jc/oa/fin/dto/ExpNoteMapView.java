package com.jc.oa.fin.dto;

/** expMap 行出参 (id 给 M+主键 形态, node 给 E 编码)。 */
public record ExpNoteMapView(String id, String note, String node) {
}
