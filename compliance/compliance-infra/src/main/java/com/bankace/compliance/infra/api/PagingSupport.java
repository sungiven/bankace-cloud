package com.bankace.compliance.infra.api;

import com.bankace.common.error.BusinessException;
import com.bankace.common.error.CommonErrorCode;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

final class PagingSupport {
    static final int MAX_SIZE = 200;
    static final int DEFAULT_SIZE = 50;

    private PagingSupport() {}

    static Pageable page(Integer page, Integer size, Sort sort) {
        int p = page == null ? 0 : page;
        int s = size == null ? DEFAULT_SIZE : size;
        if (p < 0) throw new BusinessException(CommonErrorCode.VALIDATION, "page 不能为负数");
        if (s < 1 || s > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION, "size 必须在 1.." + MAX_SIZE + " 之间");
        }
        return PageRequest.of(p, s, sort);
    }
}
