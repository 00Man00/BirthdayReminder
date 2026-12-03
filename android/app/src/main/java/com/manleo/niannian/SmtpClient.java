package com.manleo.niannian;

import android.util.Base64;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

final class SmtpClient {
    private SmtpClient() { }

    static void send(AppSettings settings, String authorizationCode, String subject, String body) throws IOException {
        if (authorizationCode == null || authorizationCode.isBlank()) throw new IOException("未配置 SMTP 授权码");
        settings.validate();
        SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
        try (SSLSocket socket = (SSLSocket) factory.createSocket()) {
            socket.connect(new InetSocketAddress(settings.smtpHost, settings.smtpPort), 15_000);
            socket.setSoTimeout(20_000);
            socket.startHandshake();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                 BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.US_ASCII))) {
                expect(reader, 220);
                command(writer, "EHLO niannian.local");
                expect(reader, 250);
                command(writer, "AUTH LOGIN");
                expect(reader, 334);
                command(writer, base64(settings.smtpUsername));
                expect(reader, 334);
                command(writer, base64(authorizationCode));
                expect(reader, 235);
                command(writer, "MAIL FROM:<" + settings.smtpUsername + ">");
                expect(reader, 250);
                command(writer, "RCPT TO:<" + settings.recipientEmail + ">");
                expectEither(reader, 250, 251);
                command(writer, "DATA");
                expect(reader, 354);
                writer.write("Date: " + DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now()) + "\r\n");
                writer.write("From: " + encodedWord(settings.senderName) + " <" + settings.smtpUsername + ">\r\n");
                writer.write("To: <" + settings.recipientEmail + ">\r\n");
                writer.write("Subject: " + encodedWord(subject) + "\r\n");
                writer.write("MIME-Version: 1.0\r\n");
                writer.write("Content-Type: text/plain; charset=UTF-8\r\n");
                writer.write("Content-Transfer-Encoding: base64\r\n\r\n");
                writer.write(Base64.encodeToString(body.getBytes(StandardCharsets.UTF_8), Base64.CRLF));
                writer.write("\r\n.\r\n");
                writer.flush();
                expect(reader, 250);
                command(writer, "QUIT");
                expect(reader, 221);
            }
        }
    }

    private static String encodedWord(String value) {
        return "=?UTF-8?B?" + base64(value == null || value.isBlank() ? "念念" : value) + "?=";
    }

    private static String base64(String value) {
        return Base64.encodeToString(value.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static void command(BufferedWriter writer, String value) throws IOException {
        writer.write(value + "\r\n");
        writer.flush();
    }

    private static void expect(BufferedReader reader, int code) throws IOException {
        int actual = readResponse(reader);
        if (actual != code) throw new IOException("SMTP 服务返回 " + actual + "，期望 " + code);
    }

    private static void expectEither(BufferedReader reader, int first, int second) throws IOException {
        int actual = readResponse(reader);
        if (actual != first && actual != second) throw new IOException("SMTP 服务返回 " + actual);
    }

    private static int readResponse(BufferedReader reader) throws IOException {
        String line = reader.readLine();
        if (line == null || line.length() < 3) throw new IOException("SMTP 服务未返回有效响应");
        int code;
        try { code = Integer.parseInt(line.substring(0, 3)); }
        catch (NumberFormatException error) { throw new IOException("SMTP 响应格式无效"); }
        while (line.length() > 3 && line.charAt(3) == '-') {
            line = reader.readLine();
            if (line == null) throw new IOException("SMTP 多行响应中断");
        }
        return code;
    }
}
