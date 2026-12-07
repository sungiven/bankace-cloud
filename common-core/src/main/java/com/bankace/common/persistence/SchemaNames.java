package com.bankace.common.persistence;

import java.util.regex.Pattern;

/** schema 名校验：只允许 {@code [a-z_]+}，因为 schema 名会被拼进 SQL 文本（无法用绑定参数）。 */
public final class SchemaNames {
    private static final Pattern VALID = Pattern.compile("[a-z_]+");

    private SchemaNames() {}

    /** @return 原样返回合法的 schema 名；非法则抛 {@link IllegalArgumentException}。 */
    public static String require(String schema, String what) {
        if (schema == null || !VALID.matcher(schema).matches()) {
            throw new IllegalArgumentException(what + " 的 schema 名非法（须匹配 [a-z_]+）: " + schema);
        }
        return schema;
    }
}
