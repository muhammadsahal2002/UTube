package com.adfreetube.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;

public class WatchActivity extends Activity implements VideoAdapter.Listener {

    private static class Quality {
        String label = "";
        int height;
        Innertube.Fmt muxed, video, audio;
        String hls;
    }

    private static final String[] SPEED_LABELS = { "0.5x", "0.75x", "Normal", "1.25x", "1.5x", "2x" };
    private static final float[] SPEEDS = { 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f };

    private final Handler h = new Handler(Looper.getMainLooper());
    private Store store;
    private Video video;
    private Innertube.Stream stream;
    private int clientIndex = 0;
    private int retries = 0;
    private int speedIndex = 2;
    private List<Quality> qualities = new ArrayList<Quality>();
    private int curQ = 0;

    // player
    private ExoPlayer player;
    private SurfaceView surface;
    private FrameLayout playerBox;
    private FrameLayout ctrlGroup;
    private ImageView thumbView;
    private ProgressBar spinner;
    private ImageView btnPlay;
    private ImageView btnFull;
    private TextView tvTime;
    private TextView tvDur;
    private TextView tvFlash;
    private SeekBar seek;
    private LinearLayout errorBox;
    private TextView errorText;
    private boolean userSeeking = false;
    private boolean fullscreen = false;

    // page
    private LinearLayout root;
    private ListView list;
    private VideoAdapter adapter;
    private TextView tvTitle;
    private TextView tvMeta;
    private TextView tvDesc;
    private FrameLayout chAvatar;
    private TextView chName;
    private TextView chSubs;
    private TextView btnSub;
    private TextView btnLike;
    private String ownerAvatar = "";

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            tick();
            h.postDelayed(this, 500);
        }
    };
    private final Runnable hideCtrl = new Runnable() {
        @Override public void run() {
            if (player != null && player.isPlaying()) ctrlGroup.setVisibility(View.GONE);
        }
    };

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.bars(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        store = new Store(this);
        video = parseIntent(getIntent());
        if (video == null) {
            finish();
            return;
        }

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);

        buildPlayerBox();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        root.addView(playerBox, new LinearLayout.LayoutParams(Ui.MATCH, dm.widthPixels * 9 / 16));

        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setBackgroundColor(Ui.BG);
        list.addHeaderView(buildHeader(), null, false);
        adapter = new VideoAdapter(this, this);
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));

        initPlayer();
        h.post(ticker);
        resetUi();
        applyLayout();
        begin(0, 0);
        loadRelated(video.id);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (player != null) player.pause();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        applyLayout();
    }

    @Override
    public void onBackPressed() {
        if (fullscreen) toggleFullscreen();
        else super.onBackPressed();
    }

    private Video parseIntent(Intent in) {
        String j = in.getStringExtra("video");
        if (j != null) {
            try {
                return Video.fromJson(new JSONObject(j));
            } catch (Exception e) {
                // fall through
            }
        }
        Uri u = in.getData();
        if (u != null) {
            String id = null;
            String host = u.getHost() == null ? "" : u.getHost();
            if (host.contains("youtu.be")) {
                id = u.getLastPathSegment();
            } else {
                id = u.getQueryParameter("v");
                if (id == null) {
                    List<String> segs = u.getPathSegments();
                    if (segs.size() >= 2 && segs.get(0).equals("shorts")) id = segs.get(1);
                }
            }
            if (id != null && !id.isEmpty()) {
                Video v = new Video();
                v.id = id;
                return v;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Player view
    // ------------------------------------------------------------------

    private void buildPlayerBox() {
        playerBox = new FrameLayout(this);
        playerBox.setBackgroundColor(Color.BLACK);

        surface = new SurfaceView(this);
        playerBox.addView(surface, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        thumbView = new ImageView(this);
        thumbView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbView.setBackgroundColor(Color.BLACK);
        playerBox.addView(thumbView, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        spinner = new ProgressBar(this);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(Color.WHITE));
        playerBox.addView(spinner, new FrameLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44), Gravity.CENTER));

        // touch overlay (gestures) with a group of controls inside
        FrameLayout overlay = new FrameLayout(this);
        ctrlGroup = new FrameLayout(this);
        ctrlGroup.setBackgroundColor(0x66000000);

        ImageView back = Ui.icon(this, R.drawable.ic_back, 48, Color.WHITE);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onBackPressed(); }
        });
        ctrlGroup.addView(back, new FrameLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48), Gravity.TOP | Gravity.START));

        ImageView menu = Ui.icon(this, R.drawable.ic_more, 48, Color.WHITE);
        menu.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showMenu(); }
        });
        ctrlGroup.addView(menu, new FrameLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48), Gravity.TOP | Gravity.END));

        btnPlay = Ui.icon(this, R.drawable.ic_pause, 64, Color.WHITE);
        btnPlay.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        btnPlay.setBackground(Ui.rounded(this, 0x55000000, 32));
        btnPlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlay(); }
        });
        ctrlGroup.addView(btnPlay, new FrameLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64), Gravity.CENTER));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(Ui.dp(this, 12), 0, 0, 0);
        tvTime = Ui.text(this, "0:00", 12, Color.WHITE, false);
        bottom.addView(tvTime);
        seek = new SeekBar(this);
        seek.setProgressTintList(ColorStateList.valueOf(Ui.RED));
        seek.setThumbTintList(ColorStateList.valueOf(Ui.RED));
        seek.setSecondaryProgressTintList(ColorStateList.valueOf(0x99FFFFFF));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(0x55FFFFFF));
        bottom.addView(seek, new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));
        tvDur = Ui.text(this, "0:00", 12, Color.WHITE, false);
        bottom.addView(tvDur);
        btnFull = Ui.icon(this, R.drawable.ic_fullscreen, 44, Color.WHITE);
        btnFull.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleFullscreen(); }
        });
        bottom.addView(btnFull, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        ctrlGroup.addView(bottom, new FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 44), Gravity.BOTTOM));

        overlay.addView(ctrlGroup, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        tvFlash = Ui.text(this, "", 18, Color.WHITE, true);
        tvFlash.setBackground(Ui.rounded(this, 0x88000000, 20));
        tvFlash.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        tvFlash.setVisibility(View.GONE);
        overlay.addView(tvFlash, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER));

        errorBox = new LinearLayout(this);
        errorBox.setOrientation(LinearLayout.VERTICAL);
        errorBox.setGravity(Gravity.CENTER);
        errorBox.setPadding(Ui.dp(this, 24), 0, Ui.dp(this, 24), 0);
        errorBox.setBackgroundColor(0xDD000000);
        errorText = Ui.text(this, "", 14, Color.WHITE, false);
        errorText.setGravity(Gravity.CENTER);
        errorBox.addView(errorText);
        TextView retryBtn = Ui.pill(this, "Retry");
        retryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                retries = 0;
                long pos = player == null ? 0 : player.getCurrentPosition();
                begin(0, pos);
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        rlp.topMargin = Ui.dp(this, 12);
        errorBox.addView(retryBtn, rlp);
        errorBox.setVisibility(View.GONE);
        overlay.addView(errorBox, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                showControls(ctrlGroup.getVisibility() != View.VISIBLE);
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                float w = playerBox.getWidth();
                if (e.getX() < w / 3f) seekBy(-10000, "-10s");
                else if (e.getX() > w * 2f / 3f) seekBy(10000, "+10s");
                else togglePlay();
                return true;
            }
        });
        overlay.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) { return gd.onTouchEvent(ev); }
        });
        playerBox.addView(overlay, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser) tvTime.setText(Util.duration(p));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {
                userSeeking = true;
                h.removeCallbacks(hideCtrl);
            }
            @Override public void onStopTrackingTouch(SeekBar s) {
                userSeeking = false;
                if (player != null) player.seekTo(s.getProgress() * 1000L);
                scheduleHide();
            }
        });
    }

    private void initPlayer() {
        player = new ExoPlayer.Builder(this).build();
        player.setVideoSurfaceView(surface);
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        player.setHandleAudioBecomingNoisy(true);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                spinner.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                if (state == Player.STATE_READY) errorBox.setVisibility(View.GONE);
                if (state == Player.STATE_ENDED) {
                    btnPlay.setImageResource(R.drawable.ic_replay);
                    showControls(true);
                }
            }
            @Override public void onIsPlayingChanged(boolean playing) {
                btnPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
                if (playing) scheduleHide();
            }
            @Override public void onRenderedFirstFrame() {
                thumbView.setVisibility(View.GONE);
            }
            @Override public void onPlayerError(PlaybackException e) {
                handlePlayerError(e);
            }
        });
    }

    private void tick() {
        if (player == null) return;
        long pos = player.getCurrentPosition();
        long dur = player.getDuration();
        boolean known = dur != C.TIME_UNSET && dur > 0 && !player.isCurrentMediaItemLive();
        if (known) {
            seek.setEnabled(true);
            seek.setMax((int) (dur / 1000));
            if (!userSeeking) {
                seek.setProgress((int) (pos / 1000));
                tvTime.setText(Util.duration(pos / 1000));
            }
            seek.setSecondaryProgress((int) (player.getBufferedPosition() / 1000));
            tvDur.setText(Util.duration(dur / 1000));
        } else {
            seek.setEnabled(false);
            tvTime.setText("");
            tvDur.setText(stream != null && stream.live ? "LIVE" : "");
        }
    }

    private void togglePlay() {
        if (player == null) return;
        if (player.getPlaybackState() == Player.STATE_ENDED) {
            player.seekTo(0);
            player.play();
        } else if (player.isPlaying()) {
            player.pause();
            showControls(true);
        } else {
            player.play();
        }
    }

    private void seekBy(long deltaMs, String label) {
        if (player == null) return;
        long dur = player.getDuration();
        long target = player.getCurrentPosition() + deltaMs;
        if (target < 0) target = 0;
        if (dur != C.TIME_UNSET && target > dur) target = dur;
        player.seekTo(target);
        tvFlash.setText(label);
        tvFlash.setVisibility(View.VISIBLE);
        h.removeCallbacks(flashOff);
        h.postDelayed(flashOff, 600);
    }

    private final Runnable flashOff = new Runnable() {
        @Override public void run() { tvFlash.setVisibility(View.GONE); }
    };

    private void showControls(boolean show) {
        ctrlGroup.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) scheduleHide();
    }

    private void scheduleHide() {
        h.removeCallbacks(hideCtrl);
        h.postDelayed(hideCtrl, 3500);
    }

    // ------------------------------------------------------------------
    // Fullscreen / rotation
    // ------------------------------------------------------------------

    private void toggleFullscreen() {
        if (!fullscreen) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            h.postDelayed(new Runnable() {
                @Override public void run() { setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED); }
            }, 2500);
        }
    }

    private void applyLayout() {
        boolean land = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        setFullscreen(land);
    }

    @SuppressWarnings("deprecation")
    private void setFullscreen(boolean fs) {
        fullscreen = fs;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) playerBox.getLayoutParams();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        View decor = getWindow().getDecorView();
        if (fs) {
            lp.height = Ui.MATCH;
            list.setVisibility(View.GONE);
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        } else {
            lp.height = dm.widthPixels * 9 / 16;
            list.setVisibility(View.VISIBLE);
            int f = View.SYSTEM_UI_FLAG_VISIBLE;
            if (!Ui.dark) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | 0x00000010; // 0x10 = light nav bar (API 26)
            decor.setSystemUiVisibility(f);
        }
        playerBox.setLayoutParams(lp);
        btnFull.setImageResource(fs ? R.drawable.ic_fullscreen_exit : R.drawable.ic_fullscreen);
    }

    // ------------------------------------------------------------------
    // Page header (title, channel, actions, description)
    // ------------------------------------------------------------------

    private View buildHeader() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 8));

        tvTitle = Ui.text(this, "", 18, Ui.FG, true);
        tvTitle.setMaxLines(2);
        tvTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(tvTitle);

        tvMeta = Ui.text(this, "", 12, Ui.FG2, false);
        tvMeta.setPadding(0, Ui.dp(this, 4), 0, 0);
        c.addView(tvMeta);

        // channel row
        LinearLayout ch = new LinearLayout(this);
        ch.setOrientation(LinearLayout.HORIZONTAL);
        ch.setGravity(Gravity.CENTER_VERTICAL);
        ch.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 10));
        chAvatar = Ui.avatar(this, 40);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        alp.rightMargin = Ui.dp(this, 12);
        ch.addView(chAvatar, alp);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        chName = Ui.text(this, "", 15, Ui.FG, true);
        chName.setSingleLine(true);
        chSubs = Ui.text(this, "", 12, Ui.FG2, false);
        col.addView(chName);
        col.addView(chSubs);
        ch.addView(col, new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));
        View.OnClickListener openCh = new View.OnClickListener() {
            @Override public void onClick(View v) { openChannel(video.channelId, video.channel, ownerAvatar); }
        };
        chAvatar.setOnClickListener(openCh);
        col.setOnClickListener(openCh);
        btnSub = Ui.pill(this, "Subscribe");
        btnSub.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (video.channelId.isEmpty()) return;
                store.toggleSub(new Channel(video.channelId, video.channel, ownerAvatar));
                refreshButtons();
            }
        });
        ch.addView(btnSub, new LinearLayout.LayoutParams(Ui.WRAP, Ui.dp(this, 36)));
        c.addView(ch);

        // actions
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        btnLike = Ui.pill(this, "Like");
        btnLike.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                store.toggleLike(video);
                refreshButtons();
            }
        });
        TextView share = Ui.pill(this, "Share");
        share.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { share(); }
        });
        TextView copy = Ui.pill(this, "Copy link");
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { copyLink(); }
        });
        int gap = Ui.dp(this, 8);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(Ui.WRAP, Ui.dp(this, 36));
        p1.rightMargin = gap;
        acts.addView(btnLike, p1);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(Ui.WRAP, Ui.dp(this, 36));
        p2.rightMargin = gap;
        acts.addView(share, p2);
        acts.addView(copy, new LinearLayout.LayoutParams(Ui.WRAP, Ui.dp(this, 36)));
        hs.addView(acts);
        c.addView(hs);

        // description (tap to expand)
        tvDesc = Ui.text(this, "", 13, Ui.FG, false);
        tvDesc.setMaxLines(2);
        tvDesc.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tvDesc.setBackground(Ui.rounded(this, Ui.CHIP, 12));
        tvDesc.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        tvDesc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean open = tvDesc.getMaxLines() > 2;
                tvDesc.setMaxLines(open ? 2 : 1000);
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP);
        dlp.topMargin = Ui.dp(this, 12);
        dlp.bottomMargin = Ui.dp(this, 8);
        c.addView(tvDesc, dlp);
        return c;
    }

    private void resetUi() {
        tvTitle.setText(video.title);
        tvMeta.setText(video.views.isEmpty() ? "" : video.views);
        tvDesc.setText("");
        tvDesc.setVisibility(View.GONE);
        chName.setText(video.channel);
        chSubs.setText("");
        ownerAvatar = video.avatar;
        Ui.setAvatar(chAvatar, video.channel, ownerAvatar);
        thumbView.setVisibility(View.VISIBLE);
        Net.loadImage(thumbView, video.thumbUrl(), 720);
        seek.setProgress(0);
        seek.setSecondaryProgress(0);
        tvTime.setText("0:00");
        tvDur.setText("");
        errorBox.setVisibility(View.GONE);
        showControls(true);
        refreshButtons();
    }

    private void refreshButtons() {
        boolean subbed = store.isSubscribed(video.channelId);
        Ui.stylePill(btnSub, subbed, subbed ? "Subscribed" : "Subscribe");
        boolean liked = store.isLiked(video.id);
        Ui.stylePill(btnLike, !liked, liked ? "Liked" : "Like");
    }

    private void updateHeader(Innertube.Stream s) {
        tvTitle.setText(video.title);
        StringBuilder m = new StringBuilder();
        if (s.live) m.append("Live");
        else if (s.views > 0) m.append(Util.compact(s.views)).append(" views");
        String d = prettyDate(s.publishDate);
        if (!d.isEmpty()) {
            if (m.length() > 0) m.append(" \u00b7 ");
            m.append(d);
        }
        tvMeta.setText(m.toString());
        chName.setText(video.channel);
        Ui.setAvatar(chAvatar, video.channel, ownerAvatar);
        if (!s.description.trim().isEmpty()) {
            tvDesc.setText(s.description);
            tvDesc.setMaxLines(2);
            tvDesc.setVisibility(View.VISIBLE);
        }
        refreshButtons();
    }

    private String prettyDate(String iso) {
        if (iso == null || iso.length() < 10) return "";
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso.substring(0, 10));
            return new SimpleDateFormat("MMM d, yyyy", Locale.US).format(d);
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------------
    // Resolve + play
    // ------------------------------------------------------------------

    private void begin(final int clientStart, final long resumeMs) {
        spinner.setVisibility(View.VISIBLE);
        errorBox.setVisibility(View.GONE);
        final String id = video.id;
        Net.async(new Callable<Innertube.Stream>() {
            @Override public Innertube.Stream call() throws Exception { return Innertube.resolve(id, clientStart); }
        }, new Net.Callback<Innertube.Stream>() {
            @Override public void done(Innertube.Stream s, Exception e) {
                if (isFinishing() || player == null || !id.equals(video.id)) return;
                if (e != null || s == null) {
                    spinner.setVisibility(View.GONE);
                    showError("Can't play this video.\n" + (e == null ? "" : e.getMessage()));
                    return;
                }
                onResolved(s, resumeMs);
            }
        });
    }

    private void onResolved(Innertube.Stream s, long resumeMs) {
        stream = s;
        clientIndex = s.clientIndex;
        video.title = Util.nz(s.title, video.title);
        video.channel = Util.nz(s.author, video.channel);
        video.channelId = Util.nz(s.channelId, video.channelId);
        if (video.duration.isEmpty() && s.lengthSec > 0) video.duration = Util.duration(s.lengthSec);
        updateHeader(s);
        store.addHistory(video);

        qualities = buildQualities(s);
        curQ = pickDefault(store.getInt("quality", 360));
        play(qualities.get(curQ), resumeMs);
    }

    private List<Quality> buildQualities(Innertube.Stream s) {
        List<Quality> out = new ArrayList<Quality>();
        if (s.hls != null) {
            Quality q = new Quality();
            q.label = "Auto";
            q.height = 1;
            q.hls = s.hls;
            out.add(q);
            return out;
        }
        Innertube.Fmt audio = s.bestAudio();
        Innertube.Fmt muxed = s.bestMuxed();
        int mh = muxed == null ? -1 : muxed.height;
        if (muxed != null) {
            Quality q = new Quality();
            q.label = mh + "p";
            q.height = mh;
            q.muxed = muxed;
            out.add(q);
        }
        if (audio != null) {
            for (Innertube.Fmt v : s.videoByHeight()) {
                if (v.height == mh) continue;
                Quality q = new Quality();
                q.label = v.height + "p";
                q.height = v.height;
                q.video = v;
                q.audio = audio;
                out.add(q);
            }
        }
        Collections.sort(out, new Comparator<Quality>() {
            @Override public int compare(Quality a, Quality b) { return b.height - a.height; }
        });
        if (audio != null) {
            Quality q = new Quality();
            q.label = "Audio only";
            q.height = 0;
            q.audio = audio;
            out.add(q);
        }
        return out;
    }

    private int pickDefault(int pref) {
        for (int i = 0; i < qualities.size(); i++) {
            int hh = qualities.get(i).height;
            if (hh > 0 && hh <= pref) return i;
        }
        for (int i = qualities.size() - 1; i >= 0; i--) {
            if (qualities.get(i).height > 0) return i;
        }
        return 0;
    }

    private void play(Quality q, long startMs) {
        DefaultHttpDataSource.Factory f = new DefaultHttpDataSource.Factory()
                .setUserAgent(stream.ua)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(20000)
                .setAllowCrossProtocolRedirects(true);
        MediaSource src;
        if (q.hls != null) {
            src = new HlsMediaSource.Factory(f).createMediaSource(MediaItem.fromUri(q.hls));
        } else if (q.muxed != null) {
            src = new ProgressiveMediaSource.Factory(f).createMediaSource(MediaItem.fromUri(q.muxed.url));
        } else if (q.video != null) {
            ProgressiveMediaSource.Factory pf = new ProgressiveMediaSource.Factory(f);
            MediaSource v = pf.createMediaSource(MediaItem.fromUri(q.video.url));
            MediaSource a = pf.createMediaSource(MediaItem.fromUri(q.audio.url));
            src = new MergingMediaSource(v, a);
        } else {
            src = new ProgressiveMediaSource.Factory(f).createMediaSource(MediaItem.fromUri(q.audio.url));
        }
        player.setMediaSource(src, startMs);
        player.prepare();
        player.setPlaybackSpeed(SPEEDS[speedIndex]);
        player.setPlayWhenReady(true);
    }

    private void handlePlayerError(PlaybackException e) {
        long pos = player == null ? 0 : player.getCurrentPosition();
        if (stream != null && retries < 3 && clientIndex + 1 < Innertube.PLAYERS.length) {
            retries++;
            begin(clientIndex + 1, pos);
            return;
        }
        showError("Playback error\n" + e.getErrorCodeName());
    }

    private void showError(String msg) {
        errorText.setText(msg);
        errorBox.setVisibility(View.VISIBLE);
        spinner.setVisibility(View.GONE);
    }

    // ------------------------------------------------------------------
    // Menus
    // ------------------------------------------------------------------

    private void showMenu() {
        String ql = qualities.isEmpty() ? "-" : qualities.get(curQ).label;
        String[] items = { "Quality: " + ql, "Playback speed: " + SPEED_LABELS[speedIndex] };
        new AlertDialog.Builder(this)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) showQuality(); else showSpeed();
                    }
                })
                .show();
    }

    private void showQuality() {
        if (qualities.isEmpty()) return;
        String[] labels = new String[qualities.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = qualities.get(i).label;
        new AlertDialog.Builder(this)
                .setTitle("Quality")
                .setSingleChoiceItems(labels, curQ, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        if (which == curQ || player == null) return;
                        curQ = which;
                        Quality q = qualities.get(which);
                        if (q.height > 1) store.putInt("quality", q.height);
                        play(q, player.getCurrentPosition());
                    }
                })
                .show();
    }

    private void showSpeed() {
        new AlertDialog.Builder(this)
                .setTitle("Playback speed")
                .setSingleChoiceItems(SPEED_LABELS, speedIndex, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        speedIndex = which;
                        if (player != null) player.setPlaybackSpeed(SPEEDS[which]);
                    }
                })
                .show();
    }

    private void share() {
        Intent s = new Intent(Intent.ACTION_SEND);
        s.setType("text/plain");
        s.putExtra(Intent.EXTRA_TEXT, video.link());
        startActivity(Intent.createChooser(s, "Share"));
    }

    private void copyLink() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("link", video.link()));
        Ui.toast(this, "Link copied");
    }

    private void openChannel(String id, String name, String avatar) {
        if (id == null || id.isEmpty()) return;
        Intent i = new Intent(this, ChannelActivity.class);
        i.putExtra("id", id);
        i.putExtra("name", name);
        i.putExtra("avatar", avatar);
        startActivity(i);
    }

    // ------------------------------------------------------------------
    // Related videos
    // ------------------------------------------------------------------

    private void loadRelated(final String id) {
        adapter.clear();
        Net.async(new Callable<Innertube.Page>() {
            @Override public Innertube.Page call() throws Exception { return Innertube.related(id); }
        }, new Net.Callback<Innertube.Page>() {
            @Override public void done(Innertube.Page p, Exception e) {
                if (isFinishing() || !id.equals(video.id)) return;
                if (e == null && p != null) {
                    String av = Innertube.ownerAvatar(p.raw);
                    if (!av.isEmpty()) {
                        ownerAvatar = av;
                        Ui.setAvatar(chAvatar, video.channel, av);
                    }
                    chSubs.setText(Innertube.ownerSubs(p.raw));
                    if (!p.items.isEmpty()) {
                        adapter.setItems(p.items);
                        return;
                    }
                }
                // fallback: search by title
                final String title = video.title;
                if (title.isEmpty()) return;
                Net.async(new Callable<Innertube.Page>() {
                    @Override public Innertube.Page call() throws Exception { return Innertube.search(title); }
                }, new Net.Callback<Innertube.Page>() {
                    @Override public void done(Innertube.Page sp, Exception se) {
                        if (isFinishing() || !id.equals(video.id) || sp == null) return;
                        List<Video> l = new ArrayList<Video>();
                        for (Video v : sp.items) if (!v.id.equals(id)) l.add(v);
                        adapter.setItems(l);
                    }
                });
            }
        });
    }

    private void openVideo(Video v) {
        video = v;
        retries = 0;
        stream = null;
        qualities = new ArrayList<Quality>();
        if (player != null) player.stop();
        resetUi();
        list.setSelection(0);
        begin(0, 0);
        loadRelated(v.id);
    }

    @Override
    public void onVideo(Video v) {
        openVideo(v);
    }

    @Override
    public void onChannel(Video v) {
        openChannel(v.channelId, v.channel, v.avatar);
    }

    @Override
    public void onMenu(final Video v) {
        new AlertDialog.Builder(this)
                .setItems(new String[] { "Share", "Copy link" }, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            Intent s = new Intent(Intent.ACTION_SEND);
                            s.setType("text/plain");
                            s.putExtra(Intent.EXTRA_TEXT, v.link());
                            startActivity(Intent.createChooser(s, "Share"));
                        } else {
                            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(ClipData.newPlainText("link", v.link()));
                            Ui.toast(WatchActivity.this, "Link copied");
                        }
                    }
                })
                .show();
    }
}
