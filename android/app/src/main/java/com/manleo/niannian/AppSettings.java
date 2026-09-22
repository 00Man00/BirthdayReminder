package com.manleo.niannian;

import org.json.JSONException;
import org.json.JSONObject;

final class AppSettings {
    String displayName = "我";
    String recipientEmail = "";
    int reminderHour = 9;
    boolean notificationsEnabled = true;
    boolean emailEnabled = false;
    String smtpProvider = "qq";
    String smtpHost = "smtp.qq.com";
    int smtpPort = 465;
    String smtpUsername = "";
    String senderName = "念念";

    void validate() {
        displayName = trim(displayName);
        recipientEmail = trim(recipientEmail);
        smtpHost = trim(smtpHost);
        smtpUsername = trim(smtpUsername);
        senderName = trim(senderName);
        if (displayName.isEmpty()) displayName = "我";
        if (reminderHour < 0 || reminderHour > 23) throw new IllegalArgumentException("提醒时间需为 0 到 23 点");
        if (smtpPort < 1 || smtpPort > 65535) throw new IllegalArgumentException("SMTP 端口无效");
        if (emailEnabled) {
            if (!looksLikeEmail(recipientEmail)) throw new IllegalArgumentException("收件邮箱格式无效");
            if (!looksLikeEmail(smtpUsername)) throw new IllegalArgumentException("发件邮箱格式无效");
            if (smtpHost.isEmpty()) throw new IllegalArgumentException("请填写 SMTP 服务器");
        }
    }

    void applyProviderDefaults() {
        if (smtpProvider.equals("qq")) {
            smtpHost = "smtp.qq.com";
            smtpPort = 465;
        } else if (smtpProvider.equals("163")) {
            smtpHost = "smtp.163.com";
            smtpPort = 465;
        }
    }

    JSONObject toBackupJson() throws JSONException {
        JSONObject value = new JSONObject();
        value.put("email", recipientEmail);
        value.put("displayName", displayName);
        value.put("timezone", "Asia/Shanghai");
        value.put("reminderHour", reminderHour);
        value.put("enabled", notificationsEnabled || emailEnabled);
        return value;
    }

    void applyBackup(JSONObject value) {
        if (value == null) return;
        recipientEmail = value.optString("email", recipientEmail);
        displayName = value.optString("displayName", value.optString("display_name", displayName));
        reminderHour = value.optInt("reminderHour", value.optInt("reminder_hour", reminderHour));
        notificationsEnabled = value.optBoolean("enabled", notificationsEnabled);
    }

    static boolean looksLikeEmail(String value) {
        return value != null && value.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    }

    private static String trim(String value) { return value == null ? "" : value.trim(); }
}
