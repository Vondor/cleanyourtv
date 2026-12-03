package com.gathin.tvhome;

import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.view.Surface;
import android.view.TextureView;
import android.widget.FrameLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Fork: a screensaver that plays the theme's .mp4 wallpapers (the "window views") one after another, each as a
 * silent loop for {@link #SLOT_MS} before the next. Falls back to nothing (black) when the theme has no video.
 * Pick it in Settings, or `settings put secure screensaver_components com.gathin.tvhome/.VideoDream`.
 */
public class VideoDream extends DreamService {

    private static final long SLOT_MS = 3 * 60_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<File> videos = new ArrayList<>();
    private TextureView view;
    private Surface surface;
    private MediaPlayer player;
    private int index;

    private final Runnable advance = new Runnable() {
        @Override public void run() {
            if (videos.size() > 1) { index = (index + 1) % videos.size(); play(); }
            handler.postDelayed(this, SLOT_MS);
        }
    };

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(true);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        view = new TextureView(this);
        root.addView(view, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        File dir = Config.dir(this);
        if (dir != null) {
            for (File f : WallpaperRotation.images(new File(dir, ThemeFiles.WALLPAPERS))) {
                if (WallpaperRotation.isVideo(f)) videos.add(f);
            }
        }
        view.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int w, int h) {
                surface = new Surface(texture);
                play();
            }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int w, int h) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
                release();
                if (surface != null) { surface.release(); surface = null; }
                return true;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) { }
        });
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        handler.postDelayed(advance, SLOT_MS);
    }

    @Override
    public void onDreamingStopped() {
        handler.removeCallbacks(advance);
        release();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        handler.removeCallbacks(advance);
        release();
        super.onDetachedFromWindow();
    }

    private void play() {
        release();
        if (surface == null || videos.isEmpty()) return;
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(videos.get(index).getAbsolutePath());
            mp.setSurface(surface);
            mp.setLooping(true);
            mp.setVolume(0f, 0f);
            mp.setOnPreparedListener(MediaPlayer::start);
            mp.setOnErrorListener((p, what, extra) -> { release(); return true; });
            mp.prepareAsync();
            player = mp;
        } catch (Exception e) {
            release();
        }
    }

    private void release() {
        if (player != null) {
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
    }
}
