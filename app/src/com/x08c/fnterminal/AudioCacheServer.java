package com.x08c.fnterminal;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 本地音频缓存代理：给 MediaPlayer 一个 http://127.0.0.1:port/audio?guid=... 地址，
 * 下载线程一边从 NAS 拉取完整音频写入缓存文件，一边由本服务按 MediaPlayer 的读取速度
 * 把已下载的字节发出去。这样既不用等整首下载完就能在 1 秒内开播，又不会因为 NAS
 * 对长时间网络流提前断开而中途卡顿。
 */
public class AudioCacheServer {
    public static class Task {
        public final String guid;
        public volatile String contentType = "audio/flac";
        public volatile long total = -1;
        public volatile long downloaded = 0;
        public volatile boolean done = false;
        public volatile String error = null;
        public volatile File file = null;
        public volatile boolean cancelled = false;

        public Task(String guid) { this.guid = guid; }
    }

    private final Context ctx;
    private final Map<String, Task> tasks = new ConcurrentHashMap<String, Task>();
    private ServerSocket server;
    private int port;
    private volatile boolean running = false;

    public AudioCacheServer(Context context) {
        this.ctx = context.getApplicationContext();
    }

    public synchronized void start() throws Exception {
        if (running) return;
        server = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        port = server.getLocalPort();
        running = true;
        Thread t = new Thread(new Runnable() {
            @Override public void run() { acceptLoop(); }
        }, "FnAudioCache");
        t.setDaemon(true);
        t.start();
    }

    public int getPort() { return port; }

    /** 注册当前任务的 guid；为保证只服务当前曲目，注册时清理旧任务。 */
    public synchronized void putTask(Task task) {
        for (Task old : tasks.values()) old.cancelled = true;
        tasks.clear();
        tasks.put(task.guid, task);
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket s = server.accept();
                Thread th = new Thread(new Runnable() {
                    @Override public void run() { handle(s); }
                }, "FnAudioHttp");
                th.setDaemon(true);
                th.start();
            } catch (Exception e) {
                if (!running) break;
                try { Thread.sleep(50); } catch (InterruptedException ie) { break; }
            }
        }
    }

    private void handle(Socket s) {
        try {
            s.setSoTimeout(20000);
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();

            // 读取 HTTP 请求头（到空行为止）
            ByteArrayOutputStream hb = new ByteArrayOutputStream();
            int b;
            while ((b = in.read()) != -1) {
                hb.write(b);
                int n = hb.size();
                if (n >= 4) {
                    byte[] a = hb.toByteArray();
                    if (a[n - 4] == '\r' && a[n - 3] == '\n' && a[n - 2] == '\r' && a[n - 1] == '\n') break;
                }
                if (n > 8192) break;
            }
            String head = new String(hb.toByteArray(), "UTF-8");
            String[] lines = head.split("\r\n");
            if (lines.length == 0) { s.close(); return; }
            String[] req = lines[0].split(" ");
            if (req.length < 2) { s.close(); return; }
            String method = req[0], path = req[1];
            String guid = null;
            int qi = path.indexOf("guid=");
            if (qi >= 0) {
                guid = path.substring(qi + 5);
                int amp = guid.indexOf('&');
                if (amp >= 0) guid = guid.substring(0, amp);
                guid = URLDecoder.decode(guid, "UTF-8");
            }
            Task task = guid == null ? null : tasks.get(guid);
            if (task == null) {
                send(out, "HTTP/1.1 404 Not Found\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n");
                s.close();
                return;
            }

            // 等下载线程拿到响应头（文件创建 / 总长度 / 类型）；实时转码流没有 Content-Length 也继续
            long deadline = System.currentTimeMillis() + 9000;
            synchronized (task) {
                while (task.file == null && task.error == null && !task.done && System.currentTimeMillis() < deadline) {
                    try { task.wait(100); } catch (InterruptedException ie) { break; }
                }
            }
            if (task.error != null && task.downloaded <= 0) {
                send(out, "HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n");
                s.close();
                return;
            }
            long total = task.total;
            long start = 0, end = (total > 0 ? total - 1 : Long.MAX_VALUE);
            boolean range = total > 0;
            for (int i = 1; i < lines.length; i++) {
                if (lines[i].toLowerCase(Locale.US).startsWith("range:")) {
                    String r = lines[i].substring(6).trim();
                    if (r.startsWith("bytes=")) {
                        String spec = r.substring(6).split(",")[0];
                        String[] se = spec.split("-");
                        try {
                            if (se.length > 0 && !se[0].isEmpty()) {
                                start = Long.parseLong(se[0]);
                                range = true;
                            }
                            if (se.length > 1 && !se[1].isEmpty()) end = Long.parseLong(se[1]);
                        } catch (Exception ignored) {}
                    }
                }
            }
            if (total > 0) {
                if (end >= total) end = total - 1;
                if (start > end || start >= total) {
                    send(out, "HTTP/1.1 416 Range Not Satisfiable\r\nConnection: close\r\n\r\n");
                    s.close();
                    return;
                }
            }
            StringBuilder resp = new StringBuilder();
            if (total > 0) {
                if (range) {
                    resp.append("HTTP/1.1 206 Partial Content\r\n");
                    resp.append("Content-Range: bytes ").append(start).append("-").append(end).append("/").append(total).append("\r\n");
                } else {
                    resp.append("HTTP/1.1 200 OK\r\n");
                }
                resp.append("Content-Type: ").append(task.contentType).append("\r\n");
                resp.append("Content-Length: ").append(end - start + 1).append("\r\n");
                resp.append("Accept-Ranges: bytes\r\n");
            } else {
                // 未知长度（实时转码流）：使用 HTTP/1.1 chunked，Android MediaPlayer 可正常边收边播
                resp.append("HTTP/1.1 200 OK\r\n");
                resp.append("Content-Type: ").append(task.contentType).append("\r\n");
                resp.append("Transfer-Encoding: chunked\r\n");
            }
            resp.append("Connection: close\r\n");
            resp.append("Cache-Control: no-store\r\n\r\n");
            out.write(resp.toString().getBytes("UTF-8"));
            out.flush();
            if ("HEAD".equals(method)) { s.close(); return; }

            // 等缓存文件创建
            File f = task.file;
            deadline = System.currentTimeMillis() + 9000;
            while (f == null && task.error == null && System.currentTimeMillis() < deadline) {
                synchronized (task) {
                    try { task.wait(50); } catch (InterruptedException ie) { break; }
                }
                f = task.file;
            }
            if (f == null) { s.close(); return; }
            RandomAccessFile raf;
            try { raf = new RandomAccessFile(f, "r"); } catch (Exception e) { s.close(); return; }
            boolean chunked = (total <= 0);
            try {
                raf.seek(start);
                long pos = start;
                byte[] buf = new byte[32768];
                while (pos <= end) {
                    File curFile = task.file;
                    if (curFile != null && curFile != f) {
                        // 下载完成，.part 被重命名为最终文件；重新打开
                        try { raf.close(); } catch (Exception ignored) {}
                        f = curFile;
                        try { raf = new RandomAccessFile(f, "r"); raf.seek(pos); } catch (Exception e) { break; }
                        continue;
                    }
                    long avail = task.downloaded;
                    if (pos < avail) {
                        int want = (int) Math.min(buf.length, Math.min(end - pos + 1, avail - pos));
                        int n = raf.read(buf, 0, want);
                        if (n <= 0) {
                            try { Thread.sleep(20); } catch (InterruptedException ie) { break; }
                            continue;
                        }
                        if (chunked) {
                            out.write((Integer.toHexString(n) + "\r\n").getBytes("UTF-8"));
                            out.write(buf, 0, n);
                            out.write("\r\n".getBytes("UTF-8"));
                        } else {
                            out.write(buf, 0, n);
                        }
                        pos += n;
                    } else if (task.done) {
                        break;
                    } else if (task.error != null) {
                        break;
                    } else {
                        try { Thread.sleep(25); } catch (InterruptedException ie) { break; }
                    }
                }
                if (chunked && pos > end) {
                    out.write("0\r\n\r\n".getBytes("UTF-8"));
                } else if (chunked) {
                    out.write("0\r\n\r\n".getBytes("UTF-8"));
                }
                out.flush();
            } finally {
                try { raf.close(); } catch (Exception ignored) {}
                try { s.close(); } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private void send(OutputStream out, String s) throws Exception {
        out.write(s.getBytes("UTF-8"));
        out.flush();
    }
}
