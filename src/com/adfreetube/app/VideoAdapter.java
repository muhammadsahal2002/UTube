package com.adfreetube.app;

import android.content.Context;
import android.graphics.Color;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** YouTube-style video card: full-width 16:9 thumbnail, avatar, 2-line title, details. */
public class VideoAdapter extends BaseAdapter {

    public interface Listener {
        void onVideo(Video v);
        void onChannel(Video v);
        void onMenu(Video v);
    }

    private static class H {
        RatioImageView thumb;
        TextView dur;
        FrameLayout avatar;
        TextView title;
        TextView sub;
        View menu;
    }

    private final Context ctx;
    private final Listener listener;
    private final List<Video> items = new ArrayList<Video>();
    private final int thumbW;

    public VideoAdapter(Context ctx, Listener l) {
        this.ctx = ctx;
        this.listener = l;
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        this.thumbW = Math.min(dm.widthPixels, dm.heightPixels);
    }

    public void setItems(List<Video> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    public void addItems(List<Video> list) {
        items.addAll(list);
        notifyDataSetChanged();
    }

    public void clear() {
        items.clear();
        notifyDataSetChanged();
    }

    public List<Video> getItems() { return items; }

    @Override public int getCount() { return items.size(); }
    @Override public Object getItem(int i) { return items.get(i); }
    @Override public long getItemId(int i) { return i; }

    private View build() {
        H h = new H();
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, Ui.dp(ctx, 18));

        FrameLayout box = new FrameLayout(ctx);
        h.thumb = new RatioImageView(ctx);
        h.thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        h.thumb.setBackgroundColor(Ui.SURFACE);
        box.addView(h.thumb, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        h.dur = new TextView(ctx);
        h.dur.setTextColor(Color.WHITE);
        h.dur.setTextSize(12);
        h.dur.setTypeface(Ui.medium());
        h.dur.setPadding(Ui.dp(ctx, 5), Ui.dp(ctx, 2), Ui.dp(ctx, 5), Ui.dp(ctx, 2));
        h.dur.setBackground(Ui.rounded(ctx, 0xCC000000, 4));
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM | Gravity.END);
        dlp.setMargins(0, 0, Ui.dp(ctx, 8), Ui.dp(ctx, 8));
        box.addView(h.dur, dlp);
        root.addView(box, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));

        LinearLayout info = new LinearLayout(ctx);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 12), Ui.dp(ctx, 4), 0);

        h.avatar = Ui.avatar(ctx, 36);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(ctx, 36), Ui.dp(ctx, 36));
        alp.setMargins(0, 0, Ui.dp(ctx, 12), 0);
        info.addView(h.avatar, alp);

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        h.title = Ui.text(ctx, "", 15, Ui.FG, true);
        h.title.setMaxLines(2);
        h.title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        h.sub = Ui.text(ctx, "", 12, Ui.FG2, false);
        h.sub.setMaxLines(2);
        h.sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        h.sub.setPadding(0, Ui.dp(ctx, 3), 0, 0);
        col.addView(h.title);
        col.addView(h.sub);
        info.addView(col, new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));

        ImageView more = Ui.icon(ctx, R.drawable.ic_more, 40, Ui.FG);
        more.setPadding(Ui.dp(ctx, 8), 0, Ui.dp(ctx, 8), Ui.dp(ctx, 8));
        h.menu = more;
        info.addView(more, new LinearLayout.LayoutParams(Ui.dp(ctx, 40), Ui.dp(ctx, 40)));

        root.addView(info, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        root.setTag(h);
        return root;
    }

    @Override
    public View getView(int pos, View cv, ViewGroup parent) {
        if (cv == null) cv = build();
        H h = (H) cv.getTag();
        final Video v = items.get(pos);

        h.title.setText(v.title);
        h.sub.setText(v.sub());
        h.dur.setText(v.duration);
        h.dur.setVisibility(v.duration.isEmpty() ? View.GONE : View.VISIBLE);
        Net.loadImage(h.thumb, v.thumbUrl(), thumbW);
        Ui.setAvatar(h.avatar, v.channel, v.avatar);

        cv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { listener.onVideo(v); }
        });
        h.avatar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { listener.onChannel(v); }
        });
        h.menu.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { listener.onMenu(v); }
        });
        return cv;
    }
}
