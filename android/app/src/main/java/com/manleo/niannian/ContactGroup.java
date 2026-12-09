package com.manleo.niannian;

import java.util.List;

record ContactGroup(String id, String name, boolean builtIn) {
    static final String FRIENDS_ID = "builtin:朋友";
    static final List<String> DEFAULT_NAMES = List.of("家人", "伴侣", "好朋友", "朋友", "同学", "同事", "客户", "其他");

    ContactGroup {
        name = name.trim();
        if (id.isBlank() || name.isEmpty() || name.length() > 80) {
            throw new IllegalArgumentException("分组名称需为 1 到 80 个字符");
        }
    }
}
