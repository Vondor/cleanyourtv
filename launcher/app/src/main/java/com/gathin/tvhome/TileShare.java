package com.gathin.tvhome;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Fork: shares the Home tiles with the owner's phone remote (tv-remote app) on the home network.
 * Theme key "share_apps": true. Read-only: GET /apps lists the tiles in Home order, GET /tile?pkg=...
 * returns one tile as a 320x180 PNG. The phone opens an app through the Android TV Remote service
 * (market://launch?id=..., served by AppLaunchActivity), never through this server.
 */
final class TileShare {
    static final int PORT = 6470;
    private static final int TILE_W = 320, TILE_H = 180, ICON_SIDE = 104;

    private static final class Item {
        final String pkg, label;
        final Drawable banner, icon;

        Item(String pkg, String label, Drawable banner, Drawable icon) {
            this.pkg = pkg;
            this.label = label;
            this.banner = banner;
            this.icon = icon;
        }
    }

    private static volatile List<Item> items = Collections.emptyList();
    private static Resources resources;
    private static final Map<String, byte[]> pngs = new HashMap<>();
    private static Thread server;

    private TileShare() {}

    /** Starts the server once per process; later calls do nothing. */
    static synchronized void start(Resources res) {
        resources = res;
        if (server != null) return;
        server = new Thread(TileShare::serve, "tile-share");
        server.setDaemon(true);
        server.setPriority(Thread.MIN_PRIORITY);
        server.start();
    }

    /** Called by AppAdapter.reload with the tiles as Home shows them. Cheap: art is drawn on request. */
    static void publish(List<AppAdapter.Entry> entries) {
        List<Item> fresh = new ArrayList<>();
        for (AppAdapter.Entry e : entries) {
            if (e.kind != AppAdapter.Entry.APP && e.kind != AppAdapter.Entry.CARD) continue;
            fresh.add(new Item(e.pkg, e.label, e.banner, e.icon));
        }
        synchronized (pngs) {
            pngs.clear();
        }
        items = Collections.unmodifiableList(fresh);
    }

    private static void serve() {
        try (ServerSocket ss = new ServerSocket(PORT)) {
            while (true) {
                try (Socket s = ss.accept()) {
                    s.setSoTimeout(5000);
                    handle(s);
                } catch (IOException | RuntimeException ignored) {
                    // one bad request never stops the server
                }
            }
        } catch (IOException ignored) {
            // port taken: no sharing on this TV
        }
    }

    private static void handle(Socket s) throws IOException {
        String line = readRequestLine(s.getInputStream());
        OutputStream out = s.getOutputStream();
        String[] parts = line == null ? new String[0] : line.split(" ");
        if (parts.length < 2 || !"GET".equals(parts[0])) {
            respond(out, 400, "text/plain", "bad request".getBytes(StandardCharsets.US_ASCII));
            return;
        }
        Uri uri = Uri.parse("http://tv" + parts[1]);
        String path = uri.getPath();
        if ("/apps".equals(path)) {
            respond(out, 200, "application/json", appsJson().getBytes(StandardCharsets.UTF_8));
        } else if ("/tile".equals(path)) {
            byte[] png = tile(uri.getQueryParameter("pkg"));
            if (png == null) respond(out, 404, "text/plain", "no such tile".getBytes(StandardCharsets.US_ASCII));
            else respond(out, 200, "image/png", png);
        } else {
            respond(out, 404, "text/plain", "not found".getBytes(StandardCharsets.US_ASCII));
        }
    }

    /** The first line of the request; the headers are read and dropped (at most 8 KB in all). */
    private static String readRequestLine(InputStream in) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int prev3 = 0, c;
        while ((c = in.read()) >= 0 && head.size() < 8192) {
            head.write(c);
            prev3 = (prev3 << 8 | c) & 0xFFFFFFFF;
            if (prev3 == 0x0D0A0D0A || (prev3 & 0xFFFF) == 0x0A0A) break;
        }
        String all = head.toString("ISO-8859-1");
        int end = all.indexOf('\n');
        return (end < 0 ? all : all.substring(0, end)).trim();
    }

    private static void respond(OutputStream out, int code, String type, byte[] body) throws IOException {
        String status = code == 200 ? "OK" : code == 404 ? "Not Found" : "Bad Request";
        String head = String.format(Locale.ROOT, "HTTP/1.1 %d %s\r\nContent-Type: %s\r\nContent-Length: %d\r\n"
                + "Cache-Control: no-cache\r\nConnection: close\r\n\r\n", code, status, type, body.length);
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    private static String appsJson() {
        try {
            JSONArray apps = new JSONArray();
            for (Item i : items) apps.put(new JSONObject().put("pkg", i.pkg).put("label", i.label));
            return new JSONObject().put("version", 1).put("apps", apps).toString();
        } catch (JSONException e) {
            return "{\"version\":1,\"apps\":[]}";
        }
    }

    private static byte[] tile(String pkg) {
        if (pkg == null) return null;
        synchronized (pngs) {
            byte[] cached = pngs.get(pkg);
            if (cached != null) return cached;
        }
        Item item = null;
        for (Item i : items) {
            if (i.pkg.equals(pkg)) {
                item = i;
                break;
            }
        }
        if (item == null) return null;
        byte[] png = render(item);
        if (png != null) {
            synchronized (pngs) {
                pngs.put(pkg, png);
            }
        }
        return png;
    }

    /** Draws a copy of the tile's art, so the Home screen's own drawables are never touched off the UI thread. */
    private static byte[] render(Item item) {
        Bitmap bmp = Bitmap.createBitmap(TILE_W, TILE_H, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(bmp);
            Drawable d = copy(item.banner);
            if (d != null) {
                d.setBounds(0, 0, TILE_W, TILE_H);
                d.draw(canvas);
            } else {
                canvas.drawColor(0xFF15202B);
                d = copy(item.icon);
                if (d != null) {
                    d.setBounds((TILE_W - ICON_SIDE) / 2, (TILE_H - ICON_SIDE) / 2,
                            (TILE_W + ICON_SIDE) / 2, (TILE_H + ICON_SIDE) / 2);
                    d.draw(canvas);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            return out.toByteArray();
        } catch (RuntimeException e) {
            return null;
        } finally {
            bmp.recycle();
        }
    }

    private static Drawable copy(Drawable d) {
        if (d == null) return null;
        Drawable.ConstantState cs = d.getConstantState();
        return cs == null ? null : cs.newDrawable(resources).mutate();
    }
}
