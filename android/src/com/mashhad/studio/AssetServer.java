package com.mashhad.studio;

import android.content.res.AssetManager;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;

/** يقدّم ملفات assets على 127.0.0.1 حتى تعمل الواجهة بأصل http (تخزين محلي كامل). */
public class AssetServer implements Runnable {

    private final AssetManager assets;
    private final Map<String, String> mime = new HashMap<String, String>();
    private ServerSocket socket;
    private volatile boolean running = true;
    public int port = -1;

    public AssetServer(AssetManager a) {
        assets = a;
        mime.put("html", "text/html; charset=utf-8");
        mime.put("js", "application/javascript; charset=utf-8");
        mime.put("css", "text/css; charset=utf-8");
        mime.put("json", "application/json; charset=utf-8");
        mime.put("svg", "image/svg+xml");
        mime.put("png", "image/png");
        mime.put("jpg", "image/jpeg");
        mime.put("jpeg", "image/jpeg");
        mime.put("woff2", "font/woff2");
        mime.put("ttf", "font/ttf");
        mime.put("wav", "audio/wav");
        mime.put("txt", "text/plain; charset=utf-8");
    }

    public boolean start() {
        try {
            socket = new ServerSocket(0, 60, InetAddress.getByName("127.0.0.1"));
            port = socket.getLocalPort();
            Thread t = new Thread(this, "mashhad-assets");
            t.setDaemon(true);
            t.start();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public void stop() {
        running = false;
        try { if (socket != null) socket.close(); } catch (Exception ignored) { }
    }

    @Override
    public void run() {
        while (running) {
            Socket c = null;
            try {
                c = socket.accept();
                handle(c);
            } catch (Exception e) {
                if (running) e.printStackTrace();
                try { if (c != null) c.close(); } catch (Exception ignored) { }
            }
        }
    }

    private void handle(Socket c) {
        try {
            BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            String line = in.readLine();
            if (line == null) { c.close(); return; }
            String path = "/";
            String[] parts = line.split(" ");
            if (parts.length > 1) path = parts[1];
            int q = path.indexOf('?');
            if (q >= 0) path = path.substring(0, q);
            if (path.equals("/")) path = "/index.html";
            // استهلاك الترويسات
            String h;
            while ((h = in.readLine()) != null && h.length() > 0) { /* skip */ }

            String name = path.startsWith("/") ? path.substring(1) : path;
            byte[] data = null;
            try { data = readAsset(name); } catch (Exception e) { data = null; }

            OutputStream os = c.getOutputStream();
            if (data == null) {
                byte[] body = "404".getBytes("UTF-8");
                String head = "HTTP/1.1 404 Not Found\r\nContent-Type: text/plain\r\nContent-Length: "
                        + body.length + "\r\nConnection: close\r\n\r\n";
                os.write(head.getBytes("UTF-8"));
                os.write(body);
            } else {
                String ext = name.lastIndexOf('.') > 0 ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
                String m = mime.containsKey(ext) ? mime.get(ext) : "application/octet-stream";
                String head = "HTTP/1.1 200 OK\r\nContent-Type: " + m + "\r\nContent-Length: " + data.length
                        + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
                os.write(head.getBytes("UTF-8"));
                os.write(data);
            }
            os.flush();
            os.close();
            c.close();
        } catch (Exception e) {
            try { c.close(); } catch (Exception ignored) { }
        }
    }

    private byte[] readAsset(String name) throws IOException {
        InputStream is = assets.open(name);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        is.close();
        return bos.toByteArray();
    }
}
