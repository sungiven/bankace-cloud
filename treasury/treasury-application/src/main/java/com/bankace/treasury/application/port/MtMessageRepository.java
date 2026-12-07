package com.bankace.treasury.application.port;

import com.bankace.treasury.application.PageQuery;
import com.bankace.treasury.domain.clearing.MtMessage;
import java.util.List;

/** 出站端口：SWIFT 报文。 */
public interface MtMessageRepository {
    /** 新增报文（须在调用方事务内）。 */
    void insert(MtMessage message);

    /** 按创建时间倒序、参考号升序分页；dealNo 为空不过滤。 */
    List<MtMessage> search(String dealNo, PageQuery page);
}
