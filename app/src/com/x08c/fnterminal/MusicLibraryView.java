package com.x08c.fnterminal;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 曲库页：
 *  - 网易云：每日推荐 / 我创建的歌单 / 搜索（顶部搜索框）
 *  - 飞牛音乐：登录入口 + NAS 本地曲库
 */
public class MusicLibraryView extends LinearLayout {

    public interface Listener {
        void onBackToPlayer();
        void onLoginRequested();
    }

    private final MusicPlayerManager pm;
    private Listener listener;
    private final LinearLayout chips;
    private final LinearLayout listBox;
    private final TextView titleCount;
    private final TextView status;
    private final ScrollView scroll;
    private final TextView loginBtn;
    private final TextView ncmLoginBtn;
    private Dialog qrDialog;
    private ImageView qrImageView;
    private TextView qrStatusView;
    private EditText searchBox;
    private List<MusicPlayerManager.Track> shownTracks = new ArrayList<MusicPlayerManager.Track>();
    private String selectedKey = "";
    private boolean visible = false;
    private boolean preferFn = false;
    private boolean albumYearAsc = false; // false=年份新→旧，true=旧→新
    private final ArrayList<MusicPlayerManager.Album> albumCache = new ArrayList<MusicPlayerManager.Album>();
    private String albumTitle = "飞牛音乐 · 专辑";

    /** 飞牛音乐登录成功后，下次打开曲库优先展示飞牛本地曲库。 */
    public void preferFnLibrary() {
        preferFn = true;
    }

    public MusicLibraryView(Context context) {
        super(context);
        pm = MusicPlayerManager.get(context);
        setOrientation(VERTICAL);
        setBackgroundColor(0x00000000);
        setPadding(dp(22), dp(12), dp(22), dp(8));

        // 标题行
        LinearLayout head = new LinearLayout(context);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = pill("‹ 返回", Theme.SOFT_FILL, Theme.TEXT_PRIMARY, 15);
        back.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { if (listener != null) listener.onBackToPlayer(); }
        });
        head.addView(back);

        TextView title = new TextView(context);
        title.setText("曲库");
        title.setTextColor(Theme.TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(14), 0, 0, 0);
        head.addView(title);

        status = new TextView(context);
        status.setTextColor(Theme.TEXT_TERTIARY);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        status.setPadding(dp(10), 0, 0, 0);
        status.setSingleLine(true);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 网易云扫码登录入口（未登录/已登录都显示）
        ncmLoginBtn = pill("扫码登录网易云", Theme.ACCENT, Color.WHITE, 13);
        ncmLoginBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { showNeteaseQrLogin(); }
        });
        LinearLayout.LayoutParams ncmLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ncmLp.rightMargin = dp(10);
        head.addView(ncmLoginBtn, ncmLp);
        refreshNcmButton();

        // 飞牛音乐登录入口（未登录时一直显示，避免找不到登录项）
        loginBtn = pill("登录飞牛音乐", Theme.ACCENT, Color.WHITE, 13);
        loginBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { if (listener != null) listener.onLoginRequested(); }
        });
        LinearLayout.LayoutParams loginLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        loginLp.rightMargin = dp(10);
        head.addView(loginBtn, loginLp);

        titleCount = new TextView(context);
        titleCount.setTextColor(Theme.TEXT_TERTIARY);
        titleCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        head.addView(titleCount);
        addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        // 搜索栏（网易云搜索）
        LinearLayout searchRow = new LinearLayout(context);
        searchRow.setOrientation(HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(Theme.CARD_FILL);
        sbg.setCornerRadius(dp(16));
        sbg.setStroke(dp(1), Theme.CARD_STROKE);
        searchRow.setBackground(sbg);
        searchRow.setPadding(dp(14), 0, dp(6), 0);
        searchBox = new EditText(context);
        searchBox.setSingleLine(true);
        searchBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        searchBox.setTextColor(Theme.TEXT_PRIMARY);
        searchBox.setHintTextColor(Theme.TEXT_MUTED);
        searchBox.setHint("搜索网易云歌曲 / 歌手（VIP 无损）");
        searchBox.setBackgroundColor(Color.TRANSPARENT);
        searchBox.setInputType(InputType.TYPE_CLASS_TEXT);
        searchBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchBox.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                searchNeteaseNow();
                return true;
            }
        });
        searchRow.addView(searchBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        TextView searchBtn = pill("搜索", Theme.ACCENT, Color.WHITE, 14);
        searchBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { searchNeteaseNow(); }
        });
        searchRow.addView(searchBtn);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        slp.bottomMargin = dp(4);
        addView(searchRow, slp);

        // 分类 chips
        HorizontalScrollView hs = new HorizontalScrollView(context);
        hs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(context);
        chips.setOrientation(HORIZONTAL);
        chips.setPadding(0, dp(4), 0, dp(8));
        hs.addView(chips, new HorizontalScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(hs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        listBox = new LinearLayout(context);
        listBox.setOrientation(VERTICAL);
        listBox.setPadding(0, dp(2), 0, dp(28));
        scroll.addView(listBox);
        addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    public void setListener(Listener l) { listener = l; }

    private void refreshNcmButton() {
        if (ncmLoginBtn == null) return;
        boolean logged = pm.neteaseLoggedIn();
        ncmLoginBtn.setText(logged ? "网易云已登录" : "扫码登录网易云");
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(logged ? Theme.SOFT_FILL : Theme.ACCENT);
        bg.setCornerRadius(dp(18));
        ncmLoginBtn.setBackground(bg);
        ncmLoginBtn.setTextColor(logged ? Theme.ACCENT : Color.WHITE);
    }

    /** 网易云扫码登录弹窗：二维码 + 状态 + 刷新/退出登录。 */
    private void showNeteaseQrLogin() {
        if (qrDialog != null && qrDialog.isShowing()) return;
        final Context ctx = getContext();
        final Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(VERTICAL);
        box.setPadding(dp(22), dp(18), dp(22), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.BG_SOLID);
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(1), Theme.CARD_STROKE);
        box.setBackground(bg);

        TextView title = new TextView(ctx);
        title.setText("网易云音乐 · 扫码登录");
        title.setTextColor(Theme.TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView tip = new TextView(ctx);
        tip.setText("打开手机网易云音乐 App → 右上角扫一扫 → 扫码并确认授权\n登录成功后会自动保存 Cookie，VIP 歌曲可完整播放");
        tip.setTextColor(Theme.TEXT_TERTIARY);
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tip.setGravity(Gravity.CENTER);
        tip.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(8);
        box.addView(tip, tlp);

        FrameLayout qrBox = new FrameLayout(ctx);
        GradientDrawable qbg = new GradientDrawable();
        qbg.setColor(Color.WHITE);
        qbg.setCornerRadius(dp(16));
        qrBox.setBackground(qbg);
        qrImageView = new ImageView(ctx);
        qrImageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qrBox.addView(qrImageView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(dp(270), dp(270));
        qlp.gravity = Gravity.CENTER_HORIZONTAL;
        qlp.topMargin = dp(14);
        box.addView(qrBox, qlp);

        qrStatusView = new TextView(ctx);
        qrStatusView.setText("正在获取二维码…");
        qrStatusView.setTextColor(Theme.TEXT_TERTIARY);
        qrStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        qrStatusView.setTypeface(Typeface.DEFAULT_BOLD);
        qrStatusView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(10);
        box.addView(qrStatusView, slp);

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        TextView refresh = pill("刷新二维码", Theme.ACCENT, Color.WHITE, 13.5f);
        refresh.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { startQrFetch(); } });
        btns.addView(refresh);
        if (pm.neteaseLoggedIn()) {
            TextView logout = pill("退出登录", Theme.SOFT_FILL, Theme.TEXT_PRIMARY, 13.5f);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.leftMargin = dp(10);
            logout.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) {
                pm.clearNeteaseCookie();
                refreshNcmButton();
                rebuildChips();
                Toast.makeText(ctx, "已退出网易云登录", Toast.LENGTH_SHORT).show();
                if (qrDialog != null) qrDialog.dismiss();
                if (visible) {
                    if (pm.loggedIn) { selectedKey = "__fn__"; highlightChips(); loadFnLibrary(); }
                    else { selectedKey = ""; highlightChips(); titleCount.setText(""); showTracks(new ArrayList<MusicPlayerManager.Track>(), "未登录"); }
                }
            }});
            btns.addView(logout, llp);
        }
        box.addView(btns, blp);

        TextView close = pill("关闭", Theme.SOFT_FILL, Theme.TEXT_PRIMARY, 13.5f);
        close.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        box.addView(close, clp);

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(dp(430), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface dialog) {
                pm.cancelNcmQrLogin();
                qrDialog = null;
            }
        });
        qrDialog = d;
        d.show();
        startQrFetch();
    }

    private void startQrFetch() {
        if (qrStatusView == null) return;
        final Dialog dialogAtStart = qrDialog;
        qrStatusView.setTextColor(Theme.TEXT_TERTIARY);
        qrStatusView.setText("正在获取二维码…");
        if (qrImageView != null) qrImageView.setImageDrawable(null);
        pm.startNcmQrLogin(new MusicPlayerManager.NcmQrCallback() {
            @Override public void onQr(final String qrDataUrl) {
                if (qrDialog != dialogAtStart || qrStatusView == null) return;
                try {
                    int comma = qrDataUrl.indexOf(',');
                    String b64 = comma >= 0 ? qrDataUrl.substring(comma + 1) : qrDataUrl;
                    byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
                    Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    if (bmp != null && qrImageView != null) qrImageView.setImageBitmap(bmp);
                    qrStatusView.setTextColor(Theme.ACCENT);
                    qrStatusView.setText("请使用网易云音乐 App 扫码");
                } catch (Exception e) {
                    if (qrStatusView != null) qrStatusView.setText("二维码图片解析失败，请点刷新");
                }
            }
            @Override public void onStatus(final String message, final int code) {
                if (qrDialog != dialogAtStart || qrStatusView == null) return;
                qrStatusView.setText(message);
                if (code == 803) {
                    qrStatusView.setTextColor(0xFF10B981);
                    refreshNcmButton();
                    rebuildChips();
                    dialogAtStart.dismiss();
                    if (visible) {
                        selectedKey = "__ne_daily__";
                        highlightChips();
                        loadDaily();
                    }
                    Toast.makeText(getContext(), "网易云登录成功", Toast.LENGTH_SHORT).show();
                } else if (code == 800 || code == -1) {
                    qrStatusView.setTextColor(0xFFB91C1C);
                } else {
                    qrStatusView.setTextColor(Theme.ACCENT);
                }
            }
        });
    }

    public void setVisible(boolean v) {
        visible = v;
        if (!v) return;
        refreshNcmButton();
        loginBtn.setVisibility(pm.loggedIn ? GONE : VISIBLE);
        rebuildChips();
        if (preferFn && pm.loggedIn) {
            preferFn = false;
            selectedKey = "__fn__";
            highlightChips();
            loadFnLibrary();
            return;
        }
        if (pm.neteaseLoggedIn()) {
            selectedKey = "__ne_daily__";
            highlightChips();
            loadDaily();
        } else if (pm.loggedIn) {
            selectedKey = "__fn__";
            highlightChips();
            loadFnLibrary();
        } else {
            selectedKey = "";
            highlightChips();
            titleCount.setText("");
            showTracks(new ArrayList<MusicPlayerManager.Track>(), "未登录");
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView pill(String text, int bgColor, int textColor, float sizeSp) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(18));
        tv.setBackground(bg);
        tv.setClickable(true);
        return tv;
    }

    private void rebuildChips() {
        chips.removeAllViews();
        if (pm.neteaseLoggedIn()) {
            addChip("每日推荐", "__ne_daily__");
            addChip("我的歌单", "__ne_lists__");
        }
        if (pm.loggedIn) {
            addChip("飞牛音乐", "__fn__");
            addChip("飞牛专辑", "__fn_albums__");
            addChip("按歌手", "__fn_artists__");
            if ("__fn_albums__".equals(selectedKey) || "__artist_albums__".equals(selectedKey)) {
                addChip(albumYearAsc ? "年份 ↑ 旧→新" : "年份 ↓ 新→旧", "__album_sort__");
            }
        }
        if (pm.neteaseLoggedIn() || pm.loggedIn) {
            TextView tip = new TextView(getContext());
            tip.setText(pm.neteaseLoggedIn() ? "网易云已登录" : "");
            tip.setTextColor(Theme.TEXT_MUTED);
            tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tip.setPadding(dp(6), dp(8), 0, 0);
            if (pm.neteaseLoggedIn()) chips.addView(tip);
        }
    }

    private void addChip(final String label, final String key) {
        TextView tv = pill(label, Theme.CHIP_FILL, Theme.TEXT_SECONDARY, 14);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        tv.setTag(key);
        tv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                selectedKey = key;
                if ("__album_sort__".equals(key)) albumYearAsc = !albumYearAsc;
                rebuildChips();
                highlightChips();
                if ("__ne_daily__".equals(key)) {
                    loadDaily();
                } else if ("__ne_lists__".equals(key)) {
                    loadPlaylists();
                } else if ("__fn__".equals(key)) {
                    loadFnLibrary();
                } else if ("__fn_albums__".equals(key)) {
                    loadFnAlbums();
                } else if ("__fn_artists__".equals(key)) {
                    loadFnArtists();
                } else if ("__album_sort__".equals(key)) {
                    if (!albumCache.isEmpty()) showAlbums(albumCache);
                }
            }
        });
        chips.addView(tv, lp);
    }

    private void highlightChips() {
        for (int i = 0; i < chips.getChildCount(); i++) {
            View v = chips.getChildAt(i);
            if (!(v instanceof TextView)) continue;
            TextView tv = (TextView) v;
            Object tag = tv.getTag();
            if (tag == null) continue;
            boolean sel = selectedKey.equals(tag);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(sel ? Theme.ACCENT : Theme.CHIP_FILL);
            bg.setCornerRadius(dp(18));
            tv.setBackground(bg);
            tv.setTextColor(sel ? Color.WHITE : Theme.TEXT_SECONDARY);
        }
    }

    // ---------------------------------------------------------------- 网易云

    private void loadDaily() {
        status.setText("正在获取每日推荐…");
        showTracks(new ArrayList<MusicPlayerManager.Track>(), "加载中…");
        pm.loadNeteaseDaily(new MusicPlayerManager.TrackListCallback() {
            @Override
            public void onDone(List<MusicPlayerManager.Track> list, String error) {
                if (!visible || !"__ne_daily__".equals(selectedKey)) return;
                if (error != null) {
                    status.setText("每日推荐获取失败：" + error);
                    showTracks(new ArrayList<MusicPlayerManager.Track>(), "加载失败");
                    return;
                }
                showTracks(list, "每日推荐");
            }
        });
    }

    private void loadPlaylists() {
        status.setText("正在获取我的歌单…");
        listBox.removeAllViews();
        titleCount.setText("");
        pm.loadNeteasePlaylists(new MusicPlayerManager.PlaylistListCallback() {
            @Override
            public void onDone(List<MusicPlayerManager.Playlist> list, String error) {
                if (!visible || !"__ne_lists__".equals(selectedKey)) return;
                if (error != null) {
                    status.setText("歌单获取失败：" + error);
                    return;
                }
                showPlaylists(list);
            }
        });
    }

    private void showPlaylists(List<MusicPlayerManager.Playlist> list) {
        listBox.removeAllViews();
        status.setText("我创建的歌单");
        titleCount.setText(list == null ? "" : list.size() + " 个");
        if (list == null || list.isEmpty()) {
            status.setText("没有找到你创建的歌单");
            return;
        }
        int[] colors = {Theme.PLACEHOLDERS[0], Theme.PLACEHOLDERS[1], Theme.PLACEHOLDERS[2], Theme.PLACEHOLDERS[3], Theme.PLACEHOLDERS[4], Theme.PLACEHOLDERS[5]};
        for (int i = 0; i < list.size(); i++) {
            final MusicPlayerManager.Playlist p = list.get(i);
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(8), dp(14), dp(8));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Theme.ROW_FILL);
            bg.setCornerRadius(dp(16));
            row.setBackground(bg);
            LayoutParams rlp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(78));
            rlp.bottomMargin = dp(8);
            row.setClickable(true);

            TextView icon = new TextView(getContext());
            icon.setText("♫");
            icon.setTextColor(Theme.TEXT_SECONDARY);
            icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            icon.setGravity(Gravity.CENTER);
            GradientDrawable ibg = new GradientDrawable();
            ibg.setColor(colors[i % colors.length]);
            ibg.setCornerRadius(dp(12));
            icon.setBackground(ibg);
            row.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));

            LinearLayout texts = new LinearLayout(getContext());
            texts.setOrientation(VERTICAL);
            texts.setPadding(dp(12), 0, dp(8), 0);
            TextView name = new TextView(getContext());
            name.setText(p.name);
            name.setTextColor(Theme.TEXT_PRIMARY);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(name);
            TextView sub = new TextView(getContext());
            sub.setText(p.trackCount + " 首 · 我创建");
            sub.setTextColor(Theme.TEXT_TERTIARY);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            sub.setPadding(0, dp(2), 0, 0);
            texts.addView(sub);
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView arrow = new TextView(getContext());
            arrow.setText("›");
            arrow.setTextColor(Theme.TEXT_MUTED);
            arrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            row.addView(arrow);

            row.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedKey = "pl:" + p.guid;
                    highlightChips();
                    status.setText("正在读取歌单…");
                    showTracks(new ArrayList<MusicPlayerManager.Track>(), "加载中…");
                    pm.loadNeteasePlaylistTracks(p, new MusicPlayerManager.TrackListCallback() {
                        @Override
                        public void onDone(List<MusicPlayerManager.Track> list, String error) {
                            if (!visible || !("pl:" + p.guid).equals(selectedKey)) return;
                            if (error != null) {
                                status.setText("读取失败：" + error);
                                return;
                            }
                            showTracks(list, p.name);
                        }
                    });
                }
            });
            listBox.addView(row, rlp);
        }
        scroll.scrollTo(0, 0);
    }

    private void searchNeteaseNow() {
        final String kw = searchBox.getText().toString().trim();
        if (kw.isEmpty()) {
            status.setText("输入歌名或歌手，按回车搜索网易云音乐");
            showTracks(new ArrayList<MusicPlayerManager.Track>(), "网易云音乐");
            try {
                searchBox.requestFocus();
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(searchBox, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            } catch (Exception ignored) {}
            Toast.makeText(getContext(), "请输入歌名或歌手，按回车或点「搜索」", Toast.LENGTH_SHORT).show();
            return;
        }
        selectedKey = "__search__";
        highlightChips();
        status.setText("正在搜索网易云…");
        showTracks(new ArrayList<MusicPlayerManager.Track>(), "搜索中…");
        pm.searchNetease(kw, new MusicPlayerManager.TrackListCallback() {
            @Override
            public void onDone(List<MusicPlayerManager.Track> list, String error) {
                if (!visible || !"__search__".equals(selectedKey)) return;
                if (error != null) {
                    status.setText("搜索失败：" + error);
                    return;
                }
                showTracks(list, "搜索「" + kw + "」");
            }
        });
    }

    // ---------------------------------------------------------------- 飞牛音乐

    private void loadFnLibrary() {
        if (pm.tracks != null && !pm.tracks.isEmpty()) {
            showTracks(pm.tracks, "飞牛音乐");
            return;
        }
        if (!pm.loggedIn) {
            status.setText("请先登录飞牛音乐");
            showTracks(new ArrayList<MusicPlayerManager.Track>(), "未登录");
            return;
        }
        status.setText("正在读取飞牛音乐库…");
        showTracks(new ArrayList<MusicPlayerManager.Track>(), "加载中…");
        pm.loadLibrary(new MusicPlayerManager.Callback() {
            @Override
            public void onDone(boolean ok, String message) {
                if (!visible || !"__fn__".equals(selectedKey)) return;
                loginBtn.setVisibility(pm.loggedIn ? GONE : VISIBLE);
                rebuildChips();
                highlightChips();
                if (ok) showTracks(pm.tracks, "飞牛音乐");
                else status.setText(message == null || message.isEmpty() ? "读取失败" : message);
            }
        });
    }

    private void loadFnAlbums() {
        albumTitle = "飞牛音乐 · 专辑";
        status.setText("正在获取飞牛音乐专辑…");
        listBox.removeAllViews();
        titleCount.setText("");
        pm.loadAlbums(new MusicPlayerManager.AlbumListCallback() {
            @Override
            public void onDone(List<MusicPlayerManager.Album> list, String error) {
                if (!visible || !"__fn_albums__".equals(selectedKey)) return;
                if (error != null) {
                    status.setText("专辑获取失败：" + error);
                    return;
                }
                albumCache.clear();
                if (list != null) albumCache.addAll(list);
                showAlbums(albumCache);
            }
        });
    }

    private void loadFnArtists() {
        status.setText("正在获取飞牛音乐歌手…");
        listBox.removeAllViews();
        titleCount.setText("");
        pm.loadArtists(new MusicPlayerManager.ArtistListCallback() {
            @Override
            public void onDone(List<MusicPlayerManager.Artist> list, String error) {
                if (!visible || !"__fn_artists__".equals(selectedKey)) return;
                if (error != null) {
                    status.setText("歌手获取失败：" + error);
                    return;
                }
                showArtists(list);
            }
        });
    }

    private static int yearOf(String releaseDate) {
        if (releaseDate == null) return 0;
        String s = releaseDate.trim();
        if (s.isEmpty()) return 0;
        try {
            if (s.matches("\\d{13}")) {
                java.util.Calendar c = java.util.Calendar.getInstance();
                c.setTimeInMillis(Long.parseLong(s));
                return c.get(java.util.Calendar.YEAR);
            }
        } catch (Exception ignored) {}
        Matcher m = Pattern.compile("(19|20)\\d{2}").matcher(s);
        if (m.find()) {
            try { return Integer.parseInt(m.group()); } catch (Exception ignored) {}
        }
        return 0;
    }

    private int gridColumns() { return 6; }

    private int gridCardWidth(int cols) {
        int gap = dp(12);
        int avail = getWidth() - dp(44); // 曲库页左右各 22dp 内边距
        if (avail < 600) avail = 1236;
        return (avail - gap * (cols - 1)) / cols;
    }

    private void showAlbums(List<MusicPlayerManager.Album> list) {
        listBox.removeAllViews();
        status.setText(albumTitle);
        final List<MusicPlayerManager.Album> sorted = new ArrayList<MusicPlayerManager.Album>();
        if (list != null) sorted.addAll(list);
        Collections.sort(sorted, new Comparator<MusicPlayerManager.Album>() {
            @Override
            public int compare(MusicPlayerManager.Album a, MusicPlayerManager.Album b) {
                int ya = yearOf(a.releaseDate);
                int yb = yearOf(b.releaseDate);
                int c = albumYearAsc ? (ya < yb ? -1 : (ya > yb ? 1 : 0)) : (ya > yb ? -1 : (ya < yb ? 1 : 0));
                if (c == 0) c = a.name.compareToIgnoreCase(b.name);
                return c;
            }
        });
        titleCount.setText(sorted.size() + " 张");
        if (sorted.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setText("没有找到专辑");
            empty.setTextColor(Theme.TEXT_MUTED);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(60), dp(20), 0);
            listBox.addView(empty);
            return;
        }
        final int cols = gridColumns();
        final int gap = dp(12);
        final int cardW = gridCardWidth(cols);
        final int coverSize = cardW;
        final int[] colors = {Theme.PLACEHOLDERS[0], Theme.PLACEHOLDERS[1], Theme.PLACEHOLDERS[2], Theme.PLACEHOLDERS[3], Theme.PLACEHOLDERS[4], Theme.PLACEHOLDERS[5]};
        for (int start = 0; start < sorted.size(); start += cols) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = dp(12);
            for (int c = 0; c < cols; c++) {
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (c > 0) cellLp.leftMargin = gap;
                final int idx = start + c;
                if (idx >= sorted.size()) {
                    row.addView(new View(getContext()), cellLp);
                    continue;
                }
                final MusicPlayerManager.Album a = sorted.get(idx);
                LinearLayout card = new LinearLayout(getContext());
                card.setOrientation(VERTICAL);
                card.setClickable(true);

                FrameLayout coverBox = new FrameLayout(getContext());
                // 专辑封面：干净的原图圆角显示，无阴影/无边框/无叠加效果
                final ImageView cover = new ImageView(getContext());
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cover.setClipToOutline(true);
                GradientDrawable ph = new GradientDrawable();
                ph.setColor(colors[idx % colors.length]);
                ph.setCornerRadius(dp(15));
                cover.setBackground(ph);
                coverBox.addView(cover, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                if (a.coverId != null && !a.coverId.isEmpty()) {
                    Bitmap cached = pm.cachedCover(a.coverId);
                    if (cached != null) cover.setImageBitmap(cached);
                    else pm.requestCover(a.coverId, new MusicPlayerManager.CoverCallback() {
                        @Override public void onCover(Bitmap bmp) { if (bmp != null) cover.setImageBitmap(bmp); }
                    });
                }
                // 封面右下角歌曲数徽章
                TextView badge = new TextView(getContext());
                badge.setText(a.trackCount + " 首");
                badge.setTextColor(0xFFFFFFFF);
                badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                badge.setTypeface(Typeface.DEFAULT_BOLD);
                badge.setPadding(dp(8), dp(2), dp(8), dp(3));
                GradientDrawable bbg = new GradientDrawable();
                bbg.setColor(0x99000000);
                bbg.setCornerRadius(dp(12));
                badge.setBackground(bbg);
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
                blp.setMargins(0, 0, dp(6), dp(6));
                coverBox.addView(badge, blp);
                card.addView(coverBox, new LinearLayout.LayoutParams(coverSize, coverSize));

                TextView name = new TextView(getContext());
                name.setText(a.name);
                name.setTextColor(Theme.TEXT_PRIMARY);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                name.setTypeface(Typeface.DEFAULT_BOLD);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                name.setPadding(dp(2), dp(7), dp(2), 0);
                card.addView(name);

                int y = yearOf(a.releaseDate);
                String yearStr = y > 0 ? String.valueOf(y) : "年份未知";
                String artist = (a.artist == null || a.artist.isEmpty()) ? "未知歌手" : a.artist;
                TextView meta = new TextView(getContext());
                meta.setText(yearStr + " · " + artist);
                meta.setTextColor(Theme.TEXT_TERTIARY);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                meta.setSingleLine(true);
                meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
                meta.setPadding(dp(2), dp(2), dp(2), 0);
                card.addView(meta);

                card.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        selectedKey = "album:" + a.guid;
                        highlightChips();
                        status.setText("正在读取专辑…");
                        showTracks(new ArrayList<MusicPlayerManager.Track>(), "加载中…");
                        pm.loadAlbumTracks(a, new MusicPlayerManager.TrackListCallback() {
                            @Override
                            public void onDone(List<MusicPlayerManager.Track> list, String error) {
                                if (!visible || !("album:" + a.guid).equals(selectedKey)) return;
                                if (error != null) {
                                    status.setText("读取失败：" + error);
                                    return;
                                }
                                showTracks(list, "专辑 · " + a.name);
                            }
                        });
                    }
                });
                row.addView(card, cellLp);
            }
            listBox.addView(row, rowLp);
        }
        scroll.scrollTo(0, 0);
    }

    private void showArtists(List<MusicPlayerManager.Artist> list) {
        listBox.removeAllViews();
        status.setText("按歌手选择");
        titleCount.setText(list == null ? "" : list.size() + " 位");
        if (list == null || list.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setText("NAS 曲库里还没有歌手信息");
            empty.setTextColor(Theme.TEXT_MUTED);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(60), dp(20), 0);
            listBox.addView(empty);
            return;
        }
        final int cols = gridColumns();
        final int gap = dp(12);
        final int cardW = gridCardWidth(cols);
        final int coverSize = Math.min(cardW, dp(150));
        final int[] colors = {Theme.PLACEHOLDERS[0], Theme.PLACEHOLDERS[1], Theme.PLACEHOLDERS[2], Theme.PLACEHOLDERS[3], Theme.PLACEHOLDERS[4], Theme.PLACEHOLDERS[5]};
        for (int start = 0; start < list.size(); start += cols) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = dp(14);
            for (int c = 0; c < cols; c++) {
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (c > 0) cellLp.leftMargin = gap;
                final int idx = start + c;
                if (idx >= list.size()) {
                    row.addView(new View(getContext()), cellLp);
                    continue;
                }
                final MusicPlayerManager.Artist ar = list.get(idx);
                LinearLayout card = new LinearLayout(getContext());
                card.setOrientation(VERTICAL);
                card.setGravity(Gravity.CENTER_HORIZONTAL);
                card.setClickable(true);

                FrameLayout box = new FrameLayout(getContext());
                final ImageView iv = new ImageView(getContext());
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setClipToOutline(true);
                GradientDrawable ph = new GradientDrawable();
                ph.setShape(GradientDrawable.OVAL);
                ph.setColor(colors[idx % colors.length]);
                iv.setBackground(ph);
                box.addView(iv, new FrameLayout.LayoutParams(coverSize, coverSize));
                final TextView initial = new TextView(getContext());
                initial.setText(ar.name.isEmpty() ? "?" : ar.name.substring(0, 1));
                initial.setTextColor(Theme.TEXT_SECONDARY);
                initial.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
                initial.setTypeface(Typeface.DEFAULT_BOLD);
                initial.setGravity(Gravity.CENTER);
                box.addView(initial, new FrameLayout.LayoutParams(coverSize, coverSize));
                if (ar.coverId != null && !ar.coverId.isEmpty()) {
                    Bitmap cached = pm.cachedCover(ar.coverId);
                    if (cached != null) { iv.setImageBitmap(cached); initial.setVisibility(GONE); }
                    else pm.requestCover(ar.coverId, new MusicPlayerManager.CoverCallback() {
                        @Override public void onCover(Bitmap bmp) {
                            if (bmp != null) { iv.setImageBitmap(bmp); initial.setVisibility(GONE); }
                        }
                    });
                }
                card.addView(box, new LinearLayout.LayoutParams(coverSize, coverSize));

                TextView name = new TextView(getContext());
                name.setText(ar.name);
                name.setTextColor(Theme.TEXT_PRIMARY);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                name.setTypeface(Typeface.DEFAULT_BOLD);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                name.setGravity(Gravity.CENTER);
                name.setPadding(dp(2), dp(7), dp(2), 0);
                card.addView(name);

                TextView sub = new TextView(getContext());
                sub.setText(ar.albumCount + " 张专辑 · " + ar.trackCount + " 首歌");
                sub.setTextColor(Theme.TEXT_TERTIARY);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                sub.setSingleLine(true);
                sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                sub.setGravity(Gravity.CENTER);
                sub.setPadding(dp(2), dp(2), dp(2), 0);
                card.addView(sub);

                card.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        selectedKey = "__artist_albums__";
                        albumTitle = "歌手 · " + ar.name;
                        rebuildChips();
                        highlightChips();
                        status.setText("正在读取歌手专辑…");
                        showTracks(new ArrayList<MusicPlayerManager.Track>(), "加载中…");
                        pm.loadArtistAlbums(ar, new MusicPlayerManager.AlbumListCallback() {
                            @Override
                            public void onDone(List<MusicPlayerManager.Album> list, String error) {
                                if (!visible || !"__artist_albums__".equals(selectedKey)) return;
                                if (error != null) {
                                    status.setText("读取失败：" + error);
                                    return;
                                }
                                albumCache.clear();
                                if (list != null) albumCache.addAll(list);
                                showAlbums(albumCache);
                            }
                        });
                    }
                });
                row.addView(card, cellLp);
            }
            listBox.addView(row, rowLp);
        }
        scroll.scrollTo(0, 0);
    }

    // ---------------------------------------------------------------- 列表渲染

    private void addTransportBar(final List<MusicPlayerManager.Track> tracks) {
        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.bottomMargin = dp(10);
        bar.setPadding(dp(2), 0, dp(2), 0);

        TextView playAll = pill("▶ 全部播放", Theme.ACCENT, Color.WHITE, 13.5f);
        playAll.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                pm.playQueueWithMode(tracks, 0, MusicPlayerManager.MODE_ORDER);
                if (listener != null) listener.onBackToPlayer();
            }
        });
        addBarBtn(bar, playAll);

        TextView shuffle = pill("随机播放", Theme.SOFT_FILL, Theme.TEXT_PRIMARY, 13.5f);
        shuffle.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                int start = tracks.size() > 1 ? new java.util.Random().nextInt(tracks.size()) : 0;
                pm.playQueueWithMode(tracks, start, MusicPlayerManager.MODE_SHUFFLE);
                if (listener != null) listener.onBackToPlayer();
            }
        });
        addBarBtn(bar, shuffle);

        TextView loopAll = pill("循环播放", Theme.SOFT_FILL, Theme.TEXT_PRIMARY, 13.5f);
        loopAll.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                pm.playQueueWithMode(tracks, 0, MusicPlayerManager.MODE_LOOP_ALL);
                if (listener != null) listener.onBackToPlayer();
            }
        });
        addBarBtn(bar, loopAll);

        TextView single = pill("单曲循环", Theme.SOFT_FILL, Theme.TEXT_PRIMARY, 13.5f);
        single.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                pm.playQueueWithMode(tracks, 0, MusicPlayerManager.MODE_SINGLE);
                if (listener != null) listener.onBackToPlayer();
            }
        });
        addBarBtn(bar, single);

        listBox.addView(bar, blp);
    }

    private void addBarBtn(LinearLayout bar, TextView btn) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        bar.addView(btn, lp);
    }

    private void showTracks(List<MusicPlayerManager.Track> list, String label) {
        shownTracks = list == null ? new ArrayList<MusicPlayerManager.Track>() : new ArrayList<MusicPlayerManager.Track>(list);
        status.setText(label);
        titleCount.setText(shownTracks.size() + " 首");
        listBox.removeAllViews();
        // 专辑/歌单等歌曲列表顶部：全部播放 / 随机播放 / 循环播放 / 单曲循环
        boolean loading = "加载中…".equals(label) || "搜索中…".equals(label) || "加载失败".equals(label);
        if (!shownTracks.isEmpty() && !loading) {
            addTransportBar(shownTracks);
        }
        if (shownTracks.isEmpty()) {
            TextView empty = new TextView(getContext());
            if (!pm.neteaseLoggedIn() && !pm.loggedIn) {
                empty.setText("还没有登录任何音乐账号\n点右上角「扫码登录网易云」或「登录飞牛音乐」后开始使用");
            } else if ("加载失败".equals(label) || "加载中…".equals(label) || "搜索中…".equals(label)) {
                empty.setText(" ");
            } else {
                empty.setText("这个列表里没有歌曲");
            }
            empty.setTextColor(Theme.TEXT_MUTED);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            empty.setGravity(Gravity.CENTER);
            empty.setLineSpacing(dp(6), 1f);
            empty.setPadding(dp(20), dp(60), dp(20), 0);
            listBox.addView(empty);
            return;
        }
        int max = Math.min(shownTracks.size(), 120);
        MusicPlayerManager.Track cur = pm.currentTrack();
        for (int i = 0; i < max; i++) {
            final int idx = i;
            MusicPlayerManager.Track t = shownTracks.get(i);
            boolean playing = cur != null && cur.guid != null && cur.guid.equals(t.guid);

            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(8), dp(14), dp(8));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(playing ? Theme.PLAYING_ROW : Theme.ROW_FILL);
            bg.setCornerRadius(dp(16));
            if (playing) bg.setStroke(dp(1), Theme.ACCENT);
            row.setBackground(bg);
            LayoutParams rlp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(74));
            rlp.bottomMargin = dp(8);
            row.setClickable(true);
            row.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    pm.playQueue(shownTracks, idx);
                    if (listener != null) listener.onBackToPlayer();
                }
            });

            TextView num = new TextView(getContext());
            num.setText(playing ? "♪" : String.valueOf(i + 1));
            num.setTextColor(playing ? Theme.ACCENT_DARK : Theme.TEXT_MUTED);
            num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            num.setGravity(Gravity.CENTER);
            row.addView(num, new LinearLayout.LayoutParams(dp(36), ViewGroup.LayoutParams.MATCH_PARENT));

            LinearLayout texts = new LinearLayout(getContext());
            texts.setOrientation(VERTICAL);
            texts.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(getContext());
            title.setText(t.title);
            title.setTextColor(playing ? Theme.ACCENT_DARK : Theme.TEXT_PRIMARY);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(title);
            TextView sub = new TextView(getContext());
            String a = t.artist == null || t.artist.isEmpty() ? "未知歌手" : t.artist;
            if (t.album != null && !t.album.isEmpty()) a += " · " + t.album;
            sub.setText(a);
            sub.setTextColor(Theme.TEXT_TERTIARY);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            sub.setPadding(0, dp(2), 0, 0);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(sub);
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

            TextView dur = new TextView(getContext());
            dur.setText(fmt(t.durationMs));
            dur.setTextColor(Theme.TEXT_TERTIARY);
            dur.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            row.addView(dur);

            listBox.addView(row, rlp);
        }
        if (shownTracks.size() > max) {
            TextView more = new TextView(getContext());
            more.setText("仅显示前 " + max + " 首（共 " + shownTracks.size() + " 首）");
            more.setTextColor(Theme.TEXT_MUTED);
            more.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            more.setGravity(Gravity.CENTER);
            more.setPadding(0, dp(8), 0, dp(8));
            listBox.addView(more);
        }
        scroll.scrollTo(0, 0);
    }

    private static String fmt(long ms) {
        if (ms <= 0) return "";
        long s = ms / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }
}
