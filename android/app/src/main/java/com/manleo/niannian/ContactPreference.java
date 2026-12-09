package com.manleo.niannian;

record ContactPreference(String id, String personId, Kind kind, String label) {
    enum Kind {
        LIKES("喜欢"), DISLIKES("不喜欢");

        final String label;

        Kind(String label) { this.label = label; }
    }

    ContactPreference {
        label = label.trim();
        if (id.isBlank() || personId.isBlank() || kind == null || label.isEmpty() || label.length() > 40) {
            throw new IllegalArgumentException("喜好标签需为 1 到 40 个字符");
        }
    }
}
