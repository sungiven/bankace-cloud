package com.bankace.treasury.application.deal;

import com.bankace.common.security.CurrentUser;
import com.bankace.treasury.domain.deal.DealActor;

/** 登录用户 → 领域操作人（姓名原样取 name；无主角色记 UNKNOWN）。 */
public final class DealActors {
    private DealActors() {}

    public static DealActor of(CurrentUser user) {
        String role = user.primaryRole();
        return new DealActor(user.userId(), user.name(), role == null ? DealActor.UNKNOWN_ROLE : role);
    }
}
