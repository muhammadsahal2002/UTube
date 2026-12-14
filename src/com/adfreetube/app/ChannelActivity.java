package com.adfreetube.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

public class ChannelActivity extends Activity implements VideoAdapter.Listener {

    private Store store;
    private String id;
    private String name;
    private String avatar;
    private ListView list;
    private VideoAdapter adapter;
    private ProgressBar progress;
    private FrameLayout avView;
    private TextView nameView;
    private TextView subsView;
    private TextView btnSub;
    private String moreToken;
    private boolean loadingMore = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.bars(this);
        store = new Store(this);
        id = getIntent().getStringExtra("id");
        name = getIntent().getStringExtra("name");
        avatar = getIntent().getStringExtra("avatar");
        if (id == null || id.isEmpty()) {
            finish();
            return;
        }
        if (name == null) name = "";
        if (avatar == null) avatar = "";

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);

        // top bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = Ui.icon(this, R.drawable.ic_back, 48, Ui.FG);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 56)));
        root.addView(bar, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 56)));

        FrameLayout area = new FrameLayout(this);
        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setBackgroundColor(Ui.BG);
        list.addHeaderView(buildHeader(), null, false);
        adapter = new VideoAdapter(this, this);
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }
            @Override public void onScroll(AbsListView v, int first, int visible, int total) {
                if (total > 0 && first + visible >= total - 3) loadMore();
            }
        });
        area.addView(list, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        progress = new ProgressBar(this);
        progress.setIndeterminateTintList(ColorStateList.valueOf(Ui.RED));
        area.addView(progress, new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM));
        root.addView(area, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));

        load();
    }

    private View buildHeader() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 16));

        avView = Ui.avatar(this, 80);
        Ui.setAvatar(avView, name, avatar);
        c.addView(avView, new LinearLayout.LayoutParams(Ui.dp(this, 80), Ui.dp(this, 80)));

        nameView = Ui.text(this, name, 22, Ui.FG, true);
        nameView.setGravity(Gravity.CENTER);
        nameView.setPadding(0, Ui.dp(this, 10), 0, 0);
        c.addView(nameView);

        subsView = Ui.text(this, "", 13, Ui.FG2, false);
        subsView.setGravity(Gravity.CENTER);
        c.addView(subsView);

        btnSub = Ui.pill(this, "Subscribe");
        btnSub.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                store.toggleSub(new Channel(id, name, avatar));
                refreshSub();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.dp(this, 36));
        lp.topMargin = Ui.dp(this, 12);
        c.addView(btnSub, lp);
        refreshSub();
        return c;
    }

    private void refreshSub() {
        boolean s = store.isSubscribed(id);
        Ui.stylePill(btnSub, s, s ? "Subscribed" : "Subscribe");
    }

    private void load() {
        progress.setVisibility(View.VISIBLE);
        Net.async(new Callable<Object[]>() {
            @Override public Object[] call() throws Exception {
                Innertube.Page p = null;
                try { p = Innertube.channel(id); } catch (Exception e) { /* use RSS below */ }
                List<Video> items = p == null ? new ArrayList<Video>() : p.items;
                if (items.isEmpty()) items = Innertube.feed(id); // fallback: last ~15 uploads
                return new Object[] { p, items };
            }
        }, new Net.Callback<Object[]>() {
            @Override public void done(Object[] r, Exception e) {
                if (isFinishing()) return;
                progress.setVisibility(View.GONE);
                if (e != null || r == null) {
                    Ui.toast(ChannelActivity.this, "Couldn't load channel");
                    return;
                }
                Innertube.Page p = (Innertube.Page) r[0];
                @SuppressWarnings("unchecked")
                List<Video> items = (List<Video>) r[1];
                if (p != null) {
                    Channel meta = Innertube.channelMeta(p.raw, id);
                    if (!meta.name.isEmpty()) name = meta.name;
                    if (!meta.avatar.isEmpty()) avatar = meta.avatar;
                    subsView.setText(meta.subs);
                    nameView.setText(name);
                    Ui.setAvatar(avView, name, avatar);
                    moreToken = p.token;
                }
                for (Video v : items) {
                    if (v.channelId.isEmpty()) v.channelId = id;
                    if (v.channel.isEmpty()) v.channel = name;
                    v.avatar = avatar;
                }
                adapter.setItems(items);
                refreshSub();
            }
        });
    }

    private void loadMore() {
        if (moreToken == null || loadingMore) return;
        loadingMore = true;
        final String tok = moreToken;
        Net.async(new Callable<Innertube.Page>() {
            @Override public Innertube.Page call() throws Exception { return Innertube.more("browse", tok); }
        }, new Net.Callback<Innertube.Page>() {
            @Override public void done(Innertube.Page p, Exception e) {
                loadingMore = false;
                if (isFinishing()) return;
                if (e != null || p == null || p.items.isEmpty()) { moreToken = null; return; }
                for (Video v : p.items) {
                    v.channelId = id;
                    v.channel = name;
                    v.avatar = avatar;
                }
                adapter.addItems(p.items);
                moreToken = (p.token != null && p.token.equals(tok)) ? null : p.token;
            }
        });
    }

    @Override
    public void onVideo(Video v) {
        Intent i = new Intent(this, WatchActivity.class);
        i.putExtra("video", v.toJson().toString());
        startActivity(i);
    }

    @Override
    public void onChannel(Video v) { }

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
                            Ui.toast(ChannelActivity.this, "Link copied");
                        }
                    }
                })
                .show();
    }
}
