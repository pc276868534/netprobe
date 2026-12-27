package com.hutch.netprobe;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/** 极简 SMTP 客户端：支持 465 直连 SSL、587 STARTTLS、AUTH LOGIN */
public class SmtpMailer {

    public static final int MODE_SSL = 0;
    public static final int MODE_STARTTLS = 1;
    public static final int MODE_NONE = 2;

    public static void send(String host, int port, int mode, String user, String pass,
                            String from, String to, String subject,
                            String htmlBody, String attachName, byte[] attach) throws Exception {
        boolean ssl = mode == MODE_SSL;

        Socket raw = new Socket();
        raw.connect(new InetSocketAddress(host, port), 20000);
        raw.setSoTimeout(30000);

        Socket sock = raw;
        try {
            if (ssl) {
                SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
                SSLSocket s = (SSLSocket) f.createSocket(raw, host, port, true);
                s.startHandshake();
                sock = s;
            }

            Conn c = new Conn(sock);
            expect(c.readResp(), "220");

            String ehlo = c.ehlo();
            expect(ehlo, "250");

            if (!ssl && mode == MODE_STARTTLS) {
                c.cmd("STARTTLS");
                expect(c.readResp(), "220");
                SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
                SSLSocket s = (SSLSocket) f.createSocket(sock, host, port, true);
                s.startHandshake();
                c = new Conn(s);
                expect(c.ehlo(), "250");
            }

            // 认证
            if (user != null && user.length() > 0) {
                c.cmd("AUTH LOGIN");
                expect(c.readResp(), "334");
                c.cmd(android.util.Base64.encodeToString(user.getBytes("UTF-8"), android.util.Base64.NO_WRAP));
                expect(c.readResp(), "334");
                c.cmd(android.util.Base64.encodeToString(pass.getBytes("UTF-8"), android.util.Base64.NO_WRAP));
                expect(c.readResp(), "235");
            }

            c.cmd("MAIL FROM:<" + from + ">");
            expect(c.readResp(), "250");
            c.cmd("RCPT TO:<" + to + ">");
            expect(c.readResp(), "250");
            c.cmd("DATA");
            expect(c.readResp(), "354");

            String msg = buildMessage(host, from, to, subject, htmlBody, attachName, attach);
            c.writeRaw(msg);
            c.cmd(".");
            expect(c.readResp(), "250");

            try { c.cmd("QUIT"); } catch (Throwable ignored) { }
        } finally {
            try { sock.close(); } catch (Throwable ignored) { }
            if (sock != raw) {
                try { raw.close(); } catch (Throwable ignored) { }
            }
        }
    }

    private static String buildMessage(String host, String from, String to, String subject,
                                       String htmlBody, String attachName, byte[] attach) throws Exception {
        String boundary = "==NetProbe_" + System.currentTimeMillis() + "_==";
        String date = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).format(new Date());
        String subj = "=?UTF-8?B?" + android.util.Base64.encodeToString(
                subject.getBytes("UTF-8"), android.util.Base64.NO_WRAP) + "?=";

        StringBuilder sb = new StringBuilder();
        sb.append("From: ").append(from).append("\r\n");
        sb.append("To: ").append(to).append("\r\n");
        sb.append("Subject: ").append(subj).append("\r\n");
        sb.append("Date: ").append(date).append("\r\n");
        sb.append("Message-ID: <").append(System.currentTimeMillis()).append("@").append(host).append(">\r\n");
        sb.append("MIME-Version: 1.0\r\n");
        sb.append("Content-Type: multipart/mixed; boundary=\"").append(boundary).append("\"\r\n");
        sb.append("\r\n");
        sb.append("--").append(boundary).append("\r\n");
        sb.append("Content-Type: text/html; charset=UTF-8\r\n");
        sb.append("Content-Transfer-Encoding: base64\r\n");
        sb.append("\r\n");
        sb.append(b64(htmlBody.getBytes("UTF-8")));
        sb.append("\r\n");

        if (attach != null && attach.length > 0) {
            sb.append("--").append(boundary).append("\r\n");
            sb.append("Content-Type: ").append(mimeOf(attachName)).append("; name=\"").append(attachName).append("\"\r\n");
            sb.append("Content-Transfer-Encoding: base64\r\n");
            sb.append("Content-Disposition: attachment; filename=\"").append(attachName).append("\"\r\n");
            sb.append("\r\n");
            sb.append(b64(attach));
            sb.append("\r\n");
        }

        sb.append("--").append(boundary).append("--\r\n");
        return sb.toString();
    }

    private static String mimeOf(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.US);
        if (n.endsWith(".xlsx")) return Export.MIME;
        if (n.endsWith(".xls")) return "application/vnd.ms-excel";
        if (n.endsWith(".pdf")) return "application/pdf";
        if (n.endsWith(".csv")) return "text/csv; charset=UTF-8";
        return "application/octet-stream";
    }

    private static String b64(byte[] data) {
        String e = android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP);
        StringBuilder sb = new StringBuilder(e.length() + e.length() / 76 * 2 + 4);
        for (int i = 0; i < e.length(); i += 76) {
            sb.append(e, i, Math.min(i + 76, e.length())).append("\r\n");
        }
        return sb.toString();
    }

    private static void expect(String resp, String code) throws IOException {
        if (resp == null || !resp.startsWith(code)) {
            throw new IOException("SMTP 期望 " + code + " 实际: " + oneLine(resp));
        }
    }

    private static String oneLine(String s) {
        if (s == null) return "null";
        int i = s.indexOf('\n');
        return i > 0 ? s.substring(0, i) : s;
    }

    private static class Conn {
        final Socket s;
        final BufferedReader in;
        final OutputStream out;

        Conn(Socket s) throws IOException {
            this.s = s;
            this.in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            this.out = s.getOutputStream();
        }

        String readResp() throws IOException {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = in.readLine()) != null) {
                sb.append(line).append('\n');
                if (line.length() < 4) break;
                if (line.charAt(3) == ' ') break;
            }
            return sb.toString();
        }

        String ehlo() throws IOException {
            cmd("EHLO netprobe.local");
            return readResp();
        }

        void cmd(String c) throws IOException {
            out.write((c + "\r\n").getBytes("UTF-8"));
            out.flush();
        }

        void writeRaw(String data) throws IOException {
            out.write(data.getBytes("UTF-8"));
            out.flush();
        }
    }
}
