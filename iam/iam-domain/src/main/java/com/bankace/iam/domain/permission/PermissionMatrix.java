package com.bankace.iam.domain.permission;

import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 权限矩阵计算（纯函数）。模块与等级以枚举类型参数给出（等级按声明顺序递增），
 * 领域层因此不依赖 {@code com.bankace.common.security}；应用层以 {@code Module}/{@code PermissionLevel} 实例化。
 *
 * @param <M> 模块枚举
 * @param <L> 等级枚举（ordinal 越大等级越高）
 */
public final class PermissionMatrix<M extends Enum<M>, L extends Enum<L>> {
    private final Class<M> moduleType;
    private final L none;

    /**
     * @param moduleType 模块枚举类型（决定完整行的模块全集与顺序）
     * @param none       最低等级（“无权限”）
     */
    public PermissionMatrix(Class<M> moduleType, L none) {
        this.moduleType = moduleType;
        this.none = none;
    }

    /** 多角色合并：同一模块取最高等级；只返回高于 none 的模块（未列出 = none）。 */
    public Map<M, L> effective(Collection<PermissionGrant<M, L>> grants) {
        Map<M, L> result = new EnumMap<>(moduleType);
        for (PermissionGrant<M, L> g : grants) {
            if (g.level() != none) {
                result.merge(g.module(), g.level(), (a, b) -> a.compareTo(b) >= 0 ? a : b);
            }
        }
        return result;
    }

    /** 完整行：全部模块按声明顺序列出，缺省 none，再以 {@code granted} 覆盖。 */
    public Map<M, L> fullRow(Map<M, L> granted) {
        Map<M, L> row = new EnumMap<>(moduleType);
        for (M m : moduleType.getEnumConstants()) {
            row.put(m, none);
        }
        row.putAll(granted);
        return row;
    }

    /** 全部角色的完整矩阵：保持 {@code roles} 顺序；不属于这些角色的授权忽略。 */
    public List<RoleMatrixRow<M, L>> roleMatrix(List<Role> roles, Collection<PermissionGrant<M, L>> grants) {
        Map<String, RoleMatrixRow<M, L>> out = new LinkedHashMap<>();
        for (Role r : roles) {
            out.put(r.code(), new RoleMatrixRow<>(r.code(), r.name(), fullRow(Map.of())));
        }
        for (PermissionGrant<M, L> g : grants) {
            RoleMatrixRow<M, L> row = out.get(g.role());
            if (row != null) {
                row.permissions().put(g.module(), g.level());
            }
        }
        return List.copyOf(out.values());
    }
}
