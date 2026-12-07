package com.bankace.compliance.application;

import com.bankace.common.error.BusinessException;
import com.bankace.common.error.CommonErrorCode;

/** 分页请求（页码从 0 起）。排序由各查询端口自行固定。 */
public record PageQuery(int page, int size) {
    public static final int MAX_SIZE = 200;
    public static final int DEFAULT_SIZE = 50;

    /** 缺省 page=0、size=50；page &lt; 0 或 size ∉ [1, 200] → COM-4000。 */
    public static PageQuery of(Integer page, Integer size) {
        int p = page == null ? 0 : page;
        int s = size == null ? DEFAULT_SIZE : size;
        if (p < 0) throw new BusinessException(CommonErrorCode.VALIDATION, "page 不能为负数");
        if (s < 1 || s > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION, "size 必须在 1.." + MAX_SIZE + " 之间");
        }
        return new PageQuery(p, s);
    }
}
