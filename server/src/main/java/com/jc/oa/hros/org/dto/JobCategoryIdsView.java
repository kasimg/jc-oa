package com.jc.oa.hros.org.dto;

import java.util.List;

/** POST /api/org/job-category/save 回执 (原站 job_title_group/add 回 {ids[]}, 与请求同序)。 */
public record JobCategoryIdsView(List<Long> ids) {
}
