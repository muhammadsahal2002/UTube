package com.adfreetube.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

public class MainActivity extends Activity implements VideoAdapter.Listener {

    private static final String[] CHIPS = { "All", "Music", "Gaming", "Live", "News", "Bangla", "Cricket", "Movies", "Tech", "Learning", "Podcasts" };
    private static final String[] CHIP_Q = { null, "music", "gaming", "live", "news today", "bangla", "cricket highlights", "movie trailers", "tech reviews", "learning", "podcast" };
    private static final int REQ_VOICE = 77;

    private Store store;
    private int tab = 0;
    private int chip = 0;
    private int libTab = 0;
    private boolean searching = false;
    private int gen = 0;
    private String moreEndpoint;
    private String moreToken;
    private boolean loadingMore = false;
    private Callable<Innertube.Page> lastJob;

    private LinearLayout root;
    private LinearLayout normalBar;
    private LinearLayout searchBar;
    private EditText searchEdit;
    private HorizontalScrollView rowScroll;
    private LinearLayout row;
    private ListView list;
    private ListView suggestList;
    private VideoAdapter adapter;
    private ProgressBar progress;
    private LinearLayout msgBox;
    private TextView msgText;
    private TextView msgRetry;
    private final LinearLayout[] navItems = new LinearLayout[3];

    private final List<String> sug = new ArrayList<String>();
    private BaseAdapter sugAdapter;
    private final Handler h = new Handler(Looper.getMainLooper());
    private Runnable sugTask;

    // ------------------------------------------------------------------
    // Build UI
    // ------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.bars(this);
        store = new Store(this);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);

        // top bar (normal + search variants share the same slot)
        FrameLayout topBar = new FrameLayout(this);
        buildNormalBar();
        buildSearchBar();
        topBar.addView(normalBar, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        topBar.addView(searchBar, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        searchBar.setVisibility(View.GONE);
        root.addView(topBar, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 56)));

        // chip / channel row
        rowScroll = new HorizontalScrollView(this);
        rowScroll.setHorizontalScrollBarEnabled(false);
        row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 10));
        rowScroll.addView(row, new ViewGroup.LayoutParams(Ui.WRAP, Ui.WRAP));
        root.addView(rowScroll, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));

        // list area
        FrameLayout area = new FrameLayout(this);
        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setBackgroundColor(Ui.BG);
        adapter = new VideoAdapter(this, this);
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }
            @Override public void onScroll(AbsListView v, int first, int visible, int total) {
                if (total > 0 && first + visible >= total - 4) loadMore();
            }
        });
        area.addView(list, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        progress = new ProgressBar(this);
        progress.setIndeterminateTintList(ColorStateList.valueOf(Ui.RED));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.CENTER);
        area.addView(progress, plp);
        progress.setVisibility(View.GONE);

        msgBox = new LinearLayout(this);
        msgBox.setOrientation(LinearLayout.VERTICAL);
        msgBox.setGravity(Gravity.CENTER);
        msgBox.setPadding(Ui.dp(this, 32), 0, Ui.dp(this, 32), 0);
        msgText = Ui.text(this, "", 15, Ui.FG2, false);
        msgText.setGravity(Gravity.CENTER);
        msgBox.addView(msgText);
        msgRetry = Ui.pill(this, "Retry");
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        rlp.topMargin = Ui.dp(this, 16);
        msgBox.addView(msgRetry, rlp);
        msgRetry.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { retry(); }
        });
        area.addView(msgBox, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        msgBox.setVisibility(View.GONE);

        suggestList = new ListView(this);
        suggestList.setBackgroundColor(Ui.BG);
        suggestList.setDivider(null);
        sugAdapter = new BaseAdapter() {
            @Override public int getCount() { return sug.size(); }
            @Override public Object getItem(int i) { return sug.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View cv, ViewGroup p) {
                LinearLayout r = new LinearLayout(MainActivity.this);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                ImageView ic = Ui.icon(MainActivity.this, R.drawable.ic_search, 40, Ui.FG2);
                r.addView(ic, new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, 48), Ui.dp(MainActivity.this, 48)));
                TextView t = Ui.text(MainActivity.this, sug.get(i), 16, Ui.FG, false);
                t.setSingleLine(true);
                r.addView(t, new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));
                r.setPadding(Ui.dp(MainActivity.this, 4), 0, Ui.dp(MainActivity.this, 12), 0);
                return r;
            }
        };
        suggestList.setAdapter(sugAdapter);
        suggestList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                submit(sug.get(pos));
            }
        });
        area.addView(suggestList, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        suggestList.setVisibility(View.GONE);

        root.addView(area, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));
        root.addView(Ui.divider(this));
        root.addView(buildNav(), new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 56)));

        showTab(0);
    }

    private void buildNormalBar() {
        normalBar = new LinearLayout(this);
        normalBar.setOrientation(LinearLayout.HORIZONTAL);
        normalBar.setGravity(Gravity.CENTER_VERTICAL);
        normalBar.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 4), 0);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_logo);
        normalBar.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
        TextView name = Ui.text(this, "AdFreeTube", 20, Ui.FG, true);
        name.setPadding(Ui.dp(this, 6), 0, 0, 0);
        normalBar.addView(name, new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));

        ImageView mic = Ui.icon(this, R.drawable.ic_mic, 48, Ui.FG);
        mic.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startVoice(); }
        });
        normalBar.addView(mic, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));

        ImageView search = Ui.icon(this, R.drawable.ic_search, 48, Ui.FG);
        search.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openSearch(); }
        });
        normalBar.addView(search, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
    }

    private void buildSearchBar() {
        searchBar = new LinearLayout(this);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 8), 0);

        ImageView back = Ui.icon(this, R.drawable.ic_back, 48, Ui.FG);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { goBackFromSearch(); }
        });
        searchBar.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));

        searchEdit = new EditText(this);
        searchEdit.setHint("Search");
        searchEdit.setHintTextColor(Ui.FG2);
        searchEdit.setTextColor(Ui.FG);
        searchEdit.setTextSize(16);
        searchEdit.setSingleLine(true);
        searchEdit.setBackground(Ui.rounded(this, Ui.SURFACE, 20));
        searchEdit.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        searchEdit.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f);
        searchBar.addView(searchEdit, elp);

        searchEdit.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                submit(searchEdit.getText().toString());
                return true;
            }
        });
        searchEdit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSuggestions(); }
        });
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) {
                if (suggestList.getVisibility() != View.VISIBLE) return;
                final String q = e.toString().trim();
                if (sugTask != null) h.removeCallbacks(sugTask);
                sugTask = new Runnable() {
                    @Override public void run() { fetchSuggestions(q); }
                };
                h.postDelayed(sugTask, 180);
            }
        });

        ImageView clear = Ui.icon(this, R.drawable.ic_close, 48, Ui.FG);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                searchEdit.setText("");
                showSuggestions();
            }
        });
        searchBar.addView(clear, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 48)));

        ImageView mic = Ui.icon(this, R.drawable.ic_mic, 48, Ui.FG);
        mic.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startVoice(); }
        });
        searchBar.addView(mic, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 48)));
    }

    private View buildNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(Ui.BG);
        int[] icons = { R.drawable.ic_home, R.drawable.ic_subs, R.drawable.ic_library };
        String[] labels = { "Home", "Subscriptions", "Library" };
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout it = new LinearLayout(this);
            it.setOrientation(LinearLayout.VERTICAL);
            it.setGravity(Gravity.CENTER);
            ImageView ic = new ImageView(this);
            ic.setImageResource(icons[i]);
            it.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
            TextView t = Ui.text(this, labels[i], 10, Ui.FG2, false);
            t.setGravity(Gravity.CENTER);
            it.addView(t);
            it.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (tab == idx && !searching) {
                        if (idx == 0) { list.setSelection(0); loadHome(); } // tap again = refresh
                        else showTab(idx);
                    } else {
                        showTab(idx);
                    }
                }
            });
            navItems[i] = it;
            nav.addView(it, new LinearLayout.LayoutParams(0, Ui.MATCH, 1f));
        }
        return nav;
    }

    private void updateNav() {
        for (int i = 0; i < 3; i++) {
            boolean sel = i == tab;
            ImageView ic = (ImageView) navItems[i].getChildAt(0);
            TextView t = (TextView) navItems[i].getChildAt(1);
            ic.setColorFilter(sel ? Ui.FG : Ui.FG2, android.graphics.PorterDuff.Mode.SRC_IN);
            t.setTextColor(sel ? Ui.FG : Ui.FG2);
            t.setTypeface(sel ? Ui.medium() : android.graphics.Typeface.DEFAULT);
        }
    }

    // ------------------------------------------------------------------
    // Tabs
    // ------------------------------------------------------------------

    private void showTab(int t) {
        tab = t;
        searching = false;
        hideSuggestions();
        closeSearchUi();
        updateNav();
        gen++;
        loadingMore = false;
        moreToken = null;
        adapter.clear();
        showMessage(null, false);
        setLoading(false);
        if (t == 0) {
            buildHomeChips();
            loadHome();
        } else if (t == 1) {
            loadSubs();
        } else {
            buildLibraryChips();
            loadLibrary();
        }
    }

    private interface IntCb { void on(int i); }

    private void setChips(String[] labels, int selected, final IntCb cb) {
        row.removeAllViews();
        rowScroll.setVisibility(View.VISIBLE);
        final List<TextView> chips = new ArrayList<TextView>();
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            final TextView c = Ui.chip(this, labels[i], i == selected);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
            lp.rightMargin = Ui.dp(this, 8);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    for (int k = 0; k < chips.size(); k++) Ui.styleChip(chips.get(k), k == idx);
                    cb.on(idx);
                }
            });
            chips.add(c);
            row.addView(c, lp);
        }
    }

    private void buildHomeChips() {
        setChips(CHIPS, chip, new IntCb() {
            @Override public void on(int i) {
                chip = i;
                loadHome();
            }
        });
    }

    private void loadHome() {
        final int c = chip;
        startLoad(new Callable<Innertube.Page>() {
            @Override public Innertube.Page call() throws Exception {
                if (c == 0) return Innertube.home();
                return Innertube.search(CHIP_Q[c]);
            }
        });
    }

    private void buildLibraryChips() {
        setChips(new String[] { "History", "Liked videos", "Clear history" }, libTab, new IntCb() {
            @Override public void on(int i) {
                if (i == 2) {
                    new AlertDialog.Builder(MainActivity.this)
                            .setMessage("Clear watch history?")
                            .setPositiveButton("Clear", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) {
                                    store.clearHistory();
                                    buildLibraryChips();
                                    loadLibrary();
                                }
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                    // restore highlight of the real selection
                    buildLibraryChips();
                    return;
                }
                libTab = i;
                loadLibrary();
            }
        });
    }

    private void loadLibrary() {
        gen++;
        List<Video> l = libTab == 0 ? store.history() : store.liked();
        adapter.setItems(l);
        list.setSelection(0);
        if (l.isEmpty()) {
            showMessage(libTab == 0 ? "Videos you watch will show up here" : "Videos you like will show up here", false);
        } else {
            showMessage(null, false);
        }
    }

    private void loadSubs() {
        final List<Channel> subs = store.subs();
        Store.subsDirty = false;
        row.removeAllViews();
        if (subs.isEmpty()) {
            rowScroll.setVisibility(View.GONE);
            showMessage("No subscriptions yet.\nOpen a video and tap Subscribe.", false);
            return;
        }
        rowScroll.setVisibility(View.VISIBLE);
        for (final Channel ch : subs) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout av = Ui.avatar(this, 56);
            Ui.setAvatar(av, ch.name, ch.avatar);
            col.addView(av, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
            TextView n = Ui.text(this, ch.name, 11, Ui.FG2, false);
            n.setSingleLine(true);
            n.setGravity(Gravity.CENTER);
            n.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(Ui.dp(this, 68), Ui.WRAP);
            nlp.topMargin = Ui.dp(this, 4);
            col.addView(n, nlp);
            col.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openChannel(ch.id, ch.name, ch.avatar); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.WRAP);
            row.addView(col, lp);
        }
        final int g = ++gen;
        setLoading(true);
        showMessage(null, false);
        Net.async(new Callable<List<Video>>() {
            @Override public List<Video> call() throws Exception { return Innertube.feeds(subs); }
        }, new Net.Callback<List<Video>>() {
            @Override public void done(List<Video> res, Exception e) {
                if (g != gen) return;
                setLoading(false);
                if (e != null || res == null || res.isEmpty()) {
                    showMessage("Couldn't load subscription videos.", false);
                    return;
                }
                adapter.setItems(res);
                list.setSelection(0);
            }
        });
    }

    // ------------------------------------------------------------------
    // Loading lists
    // ------------------------------------------------------------------

    private void startLoad(Callable<Innertube.Page> job) {
        lastJob = job;
        final int g = ++gen;
        moreToken = null;
        loadingMore = false;
        adapter.clear();
        showMessage(null, false);
        setLoading(true);
        Net.async(job, new Net.Callback<Innertube.Page>() {
            @Override public void done(Innertube.Page p, Exception e) {
                if (g != gen) return;
                setLoading(false);
                if (e != null || p == null) {
                    showMessage("Couldn't load videos.\n" + (e == null ? "" : e.getMessage()), true);
                    return;
                }
                if (p.items.isEmpty()) {
                    showMessage("No videos found", true);
                    return;
                }
                adapter.setItems(p.items);
                list.setSelection(0);
                moreToken = p.token;
                moreEndpoint = p.endpoint;
            }
        });
    }

    private void loadMore() {
        if (moreToken == null || loadingMore) return;
        loadingMore = true;
        final int g = gen;
        final String tok = moreToken;
        final String ep = moreEndpoint;
        Net.async(new Callable<Innertube.Page>() {
            @Override public Innertube.Page call() throws Exception { return Innertube.more(ep, tok); }
        }, new Net.Callback<Innertube.Page>() {
            @Override public void done(Innertube.Page p, Exception e) {
                if (g != gen) return;
                loadingMore = false;
                if (e != null || p == null) { moreToken = null; return; }
                // skip videos we already show
                List<Video> fresh = new ArrayList<Video>();
                for (Video v : p.items) {
                    boolean dup = false;
                    for (Video o : adapter.getItems()) if (o.id.equals(v.id)) { dup = true; break; }
                    if (!dup) fresh.add(v);
                }
                if (!fresh.isEmpty()) adapter.addItems(fresh);
                moreToken = (fresh.isEmpty() || (p.token != null && p.token.equals(tok))) ? null : p.token;
            }
        });
    }

    private void retry() {
        if (lastJob != null && (tab == 0 || searching)) startLoad(lastJob);
        else showTab(tab);
    }

    private void setLoading(boolean on) {
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void showMessage(String msg, boolean withRetry) {
        if (msg == null) {
            msgBox.setVisibility(View.GONE);
            return;
        }
        msgText.setText(msg);
        msgRetry.setVisibility(withRetry ? View.VISIBLE : View.GONE);
        msgBox.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------
    // Search
    // ------------------------------------------------------------------

    private void openSearch() {
        normalBar.setVisibility(View.GONE);
        searchBar.setVisibility(View.VISIBLE);
        searchEdit.requestFocus();
        showSuggestions();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.showSoftInput(searchEdit, 0);
    }

    private void closeSearchUi() {
        searchBar.setVisibility(View.GONE);
        normalBar.setVisibility(View.VISIBLE);
        searchEdit.setText("");
        hideKeyboard();
    }

    private void showSuggestions() {
        suggestList.setVisibility(View.VISIBLE);
        fetchSuggestions(searchEdit.getText().toString().trim());
    }

    private void hideSuggestions() {
        suggestList.setVisibility(View.GONE);
    }

    private void fetchSuggestions(final String q) {
        if (q.isEmpty()) {
            sug.clear();
            sug.addAll(store.searches());
            sugAdapter.notifyDataSetChanged();
            return;
        }
        Net.async(new Callable<List<String>>() {
            @Override public List<String> call() throws Exception { return Innertube.suggest(q); }
        }, new Net.Callback<List<String>>() {
            @Override public void done(List<String> r, Exception e) {
                if (e != null || r == null) return;
                if (!searchEdit.getText().toString().trim().equals(q)) return;
                sug.clear();
                sug.addAll(r);
                sugAdapter.notifyDataSetChanged();
            }
        });
    }

    private void submit(String text) {
        final String q = text == null ? "" : text.trim();
        if (q.isEmpty()) return;
        store.addSearch(q);
        hideKeyboard();
        hideSuggestions();
        searching = true;
        normalBar.setVisibility(View.GONE);
        searchBar.setVisibility(View.VISIBLE);
        searchEdit.setText(q);
        searchEdit.clearFocus();
        rowScroll.setVisibility(View.GONE);
        startLoad(new Callable<Innertube.Page>() {
            @Override public Innertube.Page call() throws Exception { return Innertube.search(q); }
        });
    }

    private void goBackFromSearch() {
        showTab(tab);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (getCurrentFocus() != null) imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
        else imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    private void startVoice() {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Search AdFreeTube");
            startActivityForResult(i, REQ_VOICE);
        } catch (Exception e) {
            Ui.toast(this, "Voice search is not available on this phone");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VOICE && res == RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) submit(r.get(0));
        }
    }

    // ------------------------------------------------------------------
    // Navigation
    // ------------------------------------------------------------------

    @Override
    public void onBackPressed() {
        if (searching || suggestList.getVisibility() == View.VISIBLE || searchBar.getVisibility() == View.VISIBLE) {
            showTab(tab);
        } else if (tab != 0) {
            showTab(0);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (searching) return;
        if (tab == 2) loadLibrary();
        else if (tab == 1 && Store.subsDirty) loadSubs();
    }

    private void openChannel(String id, String name, String avatar) {
        if (id == null || id.isEmpty()) return;
        Intent i = new Intent(this, ChannelActivity.class);
        i.putExtra("id", id);
        i.putExtra("name", name);
        i.putExtra("avatar", avatar);
        startActivity(i);
    }

    @Override
    public void onVideo(Video v) {
        Intent i = new Intent(this, WatchActivity.class);
        i.putExtra("video", v.toJson().toString());
        startActivity(i);
    }

    @Override
    public void onChannel(Video v) {
        openChannel(v.channelId, v.channel, v.avatar);
    }

    @Override
    public void onMenu(final Video v) {
        final boolean inHistory = tab == 2 && libTab == 0 && !searching;
        String[] items = inHistory
                ? new String[] { "Share", "Copy link", "Remove from history" }
                : new String[] { "Share", "Copy link" };
        new AlertDialog.Builder(this)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            Intent s = new Intent(Intent.ACTION_SEND);
                            s.setType("text/plain");
                            s.putExtra(Intent.EXTRA_TEXT, v.link());
                            startActivity(Intent.createChooser(s, "Share"));
                        } else if (which == 1) {
                            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(ClipData.newPlainText("link", v.link()));
                            Ui.toast(MainActivity.this, "Link copied");
                        } else {
                            store.removeHistory(v.id);
                            loadLibrary();
                        }
                    }
                })
                .show();
    }
}
