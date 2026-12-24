package com.cnmeeko.etremote;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;

/**
 * 远程管理 —— 盒内控制台入口。
 *
 * 首页：状态（控制台 / 面板服务）+ 右侧「打开 / 改密码」小按钮 + 局域网地址 + 二维码 + 使用说明。
 * 点「打开控制台」才进 9998 面板（本机 127.0.0.1 免密）；面板里按【返回】回首页。
 * 「改密码」弹居中对话框，只输两次新密码（本机模式不需要旧密码），走 /api/passwd。
 */
public class MainActivity extends Activity {

    private static final String PANEL = "http://127.0.0.1:9998";
    private static final String TOKEN_FILE = "/data/easytier/.local_token";
    private static final int BG = 0xFF0F1216;
    private static final int CARD = 0xFF161B22;
    private static final int TXT = 0xFFE6EDF3;
    private static final int SUB = 0xFF8B98A5;
    private static final int BLUE = 0xFF3B82F6;
    private static final int BLUE_HI = 0xFF1D4ED8;

    private FrameLayout root;
    private ScrollView home;
    private WebView web;

    private TextView tvConsole;
    private TextView tvService;
    private TextView tvUrl;
    private TextView tvUrlTip;
    private ImageView ivQr;
    private Button btnOpen;
    private Button btnPwd;

    private boolean consoleOpen = false;
    private String lanIp = null;

    // ---------------- 本机令牌 ----------------

    private String readToken() {
        try {
            File f = new File(TOKEN_FILE);
            if (!f.exists() || !f.canRead()) return null;
            BufferedReader r = new BufferedReader(new FileReader(f));
            String s = r.readLine();
            r.close();
            if (s != null) {
                s = s.trim();
                if (s.length() >= 16) return s;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private String startUrl() {
        String t = readToken();
        return t == null ? PANEL + "/" : PANEL + "/?lt=" + t;
    }

    // ---------------- 局域网地址 ----------------

    /**
     * 取当前局域网 IPv4。EasyTier 的虚拟网卡 et0（10.0.0.x）必须排除，
     * 否则二维码会指到别的网段去，手机扫了打不开。
     * 优先级：eth0（有线更稳）> wlan0 > 其它物理网口。
     */
    private String findLanIp() {
        String best = null;
        int bestScore = -1;
        try {
            Enumeration<NetworkInterface> es = NetworkInterface.getNetworkInterfaces();
            while (es != null && es.hasMoreElements()) {
                NetworkInterface ni = es.nextElement();
                if (ni == null || !ni.isUp() || ni.isLoopback()) continue;
                String n = ni.getName() == null ? "" : ni.getName().toLowerCase();
                if (n.equals("lo") || n.startsWith("tun") || n.startsWith("wg")
                        || n.startsWith("dummy") || n.matches("et\\d+")) continue;
                int score;
                if (n.startsWith("eth")) score = 3;
                else if (n.startsWith("wlan")) score = 2;
                else score = 1;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress a = ia.getAddress();
                    if (!(a instanceof Inet4Address)) continue;
                    if (a.isLoopbackAddress() || a.isLinkLocalAddress()) continue;
                    if (score > bestScore) {
                        best = a.getHostAddress();
                        bestScore = score;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return best;
    }

    // ---------------- 二维码 ----------------

    private Bitmap makeQr(String text, int px) {
        try {
            Map<EncodeHintType, Object> hints = new HashMap<EncodeHintType, Object>();
            hints.put(EncodeHintType.MARGIN, 1);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            com.google.zxing.common.BitMatrix m =
                    new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, px, px, hints);
            int[] pix = new int[px * px];
            for (int y = 0; y < px; y++) {
                int off = y * px;
                for (int x = 0; x < px; x++) {
                    pix[off + x] = m.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
                }
            }
            Bitmap bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
            bmp.setPixels(pix, 0, px, 0, 0, px, px);
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------- 小工具 ----------------

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private GradientDrawable card(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable cardStroke(int color, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable g = card(color, radiusDp);
        g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    /**
     * 遥控器焦点必须一眼看出来：焦点态用纯白 3dp 描边 + 深一点的蓝底。
     * 电视离人远，之前 2dp 淡蓝几乎看不出光标在哪。
     */
    private StateListDrawable btnBackground() {
        StateListDrawable sd = new StateListDrawable();
        sd.addState(new int[]{android.R.attr.state_pressed},
                cardStroke(0xFF0B3FA8, 11, 0xFFFFFFFF, 3));
        sd.addState(new int[]{android.R.attr.state_focused},
                cardStroke(BLUE_HI, 11, 0xFFFFFFFF, 3));
        sd.addState(new int[]{}, card(BLUE, 11));
        return sd;
    }

    /** 数字键盘的键帽：平时深色，焦点时才亮蓝并加白边，看起来像遥控器键盘而不是一排大按钮 */
    private StateListDrawable keyBackground() {
        StateListDrawable sd = new StateListDrawable();
        sd.addState(new int[]{android.R.attr.state_pressed},
                cardStroke(0xFF0B3FA8, 11, 0xFFFFFFFF, 3));
        sd.addState(new int[]{android.R.attr.state_focused},
                cardStroke(BLUE_HI, 11, 0xFFFFFFFF, 3));
        sd.addState(new int[]{}, cardStroke(0xFF222B3B, 11, 0xFF33405A, 1));
        return sd;
    }

    private StateListDrawable inputBackground() {        StateListDrawable sd = new StateListDrawable();
        sd.addState(new int[]{android.R.attr.state_focused},
                cardStroke(0xFF0D1117, 9, 0xFFFFFFFF, 2));
        sd.addState(new int[]{}, cardStroke(0xFF0D1117, 9, 0xFF3B4552, 1));
        return sd;
    }

    private Button smallButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(15.5f);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        b.setBackground(btnBackground());
        b.setPadding(dp(16), dp(7), dp(16), dp(7));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        return b;
    }

    /** 焦点时轻微放大，配合白描边，电视上更容易找到光标 */
    private void attachFocusScale(View v) {
        final View x = v;
        x.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean focused) {
                x.animate().scaleX(focused ? 1.07f : 1f).scaleY(focused ? 1.07f : 1f)
                        .setDuration(110).start();
            }
        });
    }

    private EditText pwInput(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(0xFF6B7784);
        e.setTextColor(TXT);
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setBackground(inputBackground());
        e.setPadding(dp(12), dp(11), dp(12), dp(11));
        e.setFocusable(true);
        e.setFocusableInTouchMode(true);
        e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean focused) {
                v.animate().scaleX(focused ? 1.02f : 1f).scaleY(focused ? 1.02f : 1f)
                        .setDuration(110).start();
                if (focused) showKeyboard(v);
            }
        });
        return e;
    }

    private void showKeyboard(View v) {
        try {
            InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
        } catch (Throwable ignored) {
        }
    }

    // ---------------- 生命周期 ----------------

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(BG);
            getWindow().setNavigationBarColor(BG);
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setClipChildren(false);
        setContentView(root);

        buildHome();
        root.addView(home);

        refreshAddress();
        probeService();
        tvConsole.setText("控制台　已关闭");
        tvConsole.setTextColor(SUB);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!consoleOpen) {
            refreshAddress();
            probeService();
        }
    }

    // ---------------- 首页 ----------------

    private void buildHome() {
        home = new ScrollView(this);
        home.setFillViewport(true);
        home.setBackgroundColor(BG);
        home.setClipChildren(false);

        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER_HORIZONTAL);
        ll.setPadding(dp(40), dp(26), dp(40), dp(30));
        ll.setClipChildren(false);
        home.addView(ll, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 标题
        TextView title = text("远程管理", 29, TXT);
        title.setGravity(Gravity.CENTER);
        ll.addView(title);

        TextView sub = text("盒内控制台入口 · 本机免密", 13, SUB);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(5);
        ll.addView(sub, subLp);

        // ===== 状态卡：左状态 + 右按钮 =====
        LinearLayout cardBox = new LinearLayout(this);
        cardBox.setOrientation(LinearLayout.HORIZONTAL);
        cardBox.setGravity(Gravity.CENTER_VERTICAL);
        cardBox.setBackground(card(CARD, 12));
        cardBox.setPadding(dp(18), dp(11), dp(12), dp(11));
        cardBox.setClipChildren(false);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(18);
        ll.addView(cardBox, cardLp);

        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setClipChildren(false);
        LinearLayout.LayoutParams lclp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cardBox.addView(leftCol, lclp);

        tvConsole = text("控制台　已关闭", 17, SUB);
        leftCol.addView(tvConsole);

        tvService = text("面板服务　检测中…", 14.5f, SUB);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(4);
        leftCol.addView(tvService, slp);

        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.HORIZONTAL);
        rightCol.setGravity(Gravity.CENTER_VERTICAL);
        rightCol.setClipChildren(false);
        cardBox.addView(rightCol);

        btnOpen = smallButton("打开");
        attachFocusScale(btnOpen);
        btnOpen.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openConsole();
            }
        });
        rightCol.addView(btnOpen);

        btnPwd = smallButton("改密码");
        attachFocusScale(btnPwd);
        btnPwd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPasswordDialog();
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.leftMargin = dp(8);
        rightCol.addView(btnPwd, plp);

        // 局域网地址
        TextView urlLabel = text("局域网访问地址（手机/电脑用浏览器打开）", 12, 0xFF6B7784);
        urlLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ullp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ullp.topMargin = dp(22);
        ll.addView(urlLabel, ullp);

        tvUrl = text("http://—:9998", 19, 0xFF7DD3FC);
        tvUrl.setGravity(Gravity.CENTER);
        tvUrl.setTypeface(android.graphics.Typeface.MONOSPACE);
        LinearLayout.LayoutParams urlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        urlLp.topMargin = dp(4);
        ll.addView(tvUrl, urlLp);

        tvUrlTip = text("", 12, SUB);
        tvUrlTip.setGravity(Gravity.CENTER);
        tvUrlTip.setVisibility(View.GONE);
        ll.addView(tvUrlTip);

        // 二维码
        ivQr = new ImageView(this);
        ivQr.setAdjustViewBounds(true);
        ivQr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ivQr.setBackground(card(0xFFFFFFFF, 10));
        ivQr.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(dp(220), dp(220));
        qlp.topMargin = dp(14);
        qlp.gravity = Gravity.CENTER_HORIZONTAL;
        ll.addView(ivQr, qlp);

        TextView qrTip = text("手机扫码直接打开面板（需要输入密码）", 12, SUB);
        qrTip.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams qtlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qtlp.topMargin = dp(7);
        ll.addView(qrTip, qtlp);

        // 使用说明
        TextView help = text(
                "使用说明\n" +
                "1. 点「打开」进入 9998 面板，盒子上打开不需要密码；在面板里按遥控器【返回】键即可关闭并回到本页。\n" +
                "2. 「改密码」只改局域网打开 9998 页面的访问密码，不需要旧密码，新密码输两次即可。\n" +
                "3. 局域网里的手机或电脑，用浏览器打开上面的地址也能进入面板，这时需要输入访问密码，默认 admin。\n" +
                "4. 手机扫码等于打开同一个地址，适合不想手动输入网址的时候。\n" +
                "5. 忘记面板密码：本页「改密码」直接改；或用 adb 执行 su -c \"rm -f /data/easytier/panel.pass\" 回到默认 admin。\n" +
                "6. 组网参数在面板「设置 → 配置」里填；这些只在你自己填的时候才存在，恢复出厂或换盒子都会是空的。\n" +
                "7. 本应用只用于家里的电视盒子做远程调试，请勿用于其它用途。",
                13.5f, 0xFFA8B3BF);
        help.setLineSpacing(dp(5), 1f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(22);
        ll.addView(help, hlp);

        btnOpen.requestFocus();
    }

    private void refreshAddress() {
        lanIp = findLanIp();
        if (lanIp == null) {
            tvUrl.setText("http://—:9998");
            tvUrlTip.setText("没拿到局域网 IP，请检查网线 / WiFi");
            tvUrlTip.setVisibility(View.VISIBLE);
            ivQr.setImageBitmap(null);
            return;
        }
        String url = "http://" + lanIp + ":9998";
        tvUrl.setText(url);
        tvUrlTip.setVisibility(View.GONE);
        Bitmap q = makeQr(url, 512);
        ivQr.setImageBitmap(q);
    }

    private void probeService() {
        tvService.setText("面板服务　检测中…");
        tvService.setTextColor(SUB);
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(PANEL + "/").openConnection();
                    c.setConnectTimeout(2500);
                    c.setReadTimeout(2500);
                    c.setInstanceFollowRedirects(false);
                    c.setRequestProperty("User-Agent", "ETRemote/1.1");
                    ok = c.getResponseCode() > 0;
                    c.disconnect();
                } catch (Throwable ignored) {
                }
                final boolean f = ok;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        tvService.setText(f ? "面板服务　● 运行中" : "面板服务　● 未响应（刚开机就稍等几秒）");
                        tvService.setTextColor(f ? 0xFF4ADE80 : 0xFFF87171);
                    }
                });
            }
        }).start();
    }

    // ---------------- 修改密码 ----------------

    private void showPasswordDialog() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(card(0xFF171C23, 14));
        box.setPadding(dp(26), dp(22), dp(26), dp(20));

        TextView t = text("修改密码", 21, TXT);
        box.addView(t);

        TextView sub = text("只用于局域网打开 9998 网页；盒子上打开不用密码，所以这里不用旧密码，新密码输两次即可。\n"
                        + "输入方式：遥控器数字键直接按，或按方向键移到下面的数字键盘上选。",
                13, SUB);
        sub.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(8);
        box.addView(sub, subLp);

        // 电视上不弹系统输入法（Amlogic 那个遥控器输入法是一整屏英文键盘，很难用），
        // 改成：遥控器数字键直接输入 + 下面自带的大号数字键盘
        final EditText[] active = new EditText[]{null};

        final EditText e1 = pwInput("新密码（至少 4 位）");
        e1.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        noSoftKeyboard(e1);
        LinearLayout.LayoutParams e1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        e1Lp.topMargin = dp(16);
        box.addView(e1, e1Lp);

        final EditText e2 = pwInput("再输一次新密码");
        e2.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        noSoftKeyboard(e2);
        LinearLayout.LayoutParams e2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        e2Lp.topMargin = dp(10);
        box.addView(e2, e2Lp);

        active[0] = e1;
        View.OnFocusChangeListener track = new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) active[0] = (EditText) v;
            }
        };
        e1.setOnFocusChangeListener(track);
        e2.setOnFocusChangeListener(track);

        // ---- 自带数字键盘 ----
        String[][] padRows = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"清空", "0", "删除"}
        };
        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        padLp.topMargin = dp(12);
        box.addView(pad, padLp);

        for (String[] padRow : padRows) {
            LinearLayout pr = new LinearLayout(this);
            pr.setOrientation(LinearLayout.HORIZONTAL);
            for (final String key : padRow) {
                Button kb = new Button(this);
                kb.setText(key);
                kb.setAllCaps(false);
                kb.setTextSize(key.length() > 1 ? 16 : 20);
                kb.setTextColor(TXT);
                kb.setBackground(keyBackground());
                kb.setPadding(0, 0, 0, 0);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(54), 1f);
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                kb.setLayoutParams(lp);
                attachFocusScale(kb);
                kb.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        EditText t = active[0];
                        if (t == null) return;
                        if ("删除".equals(key)) {
                            int n = t.length();
                            if (n > 0) t.setText(t.getText().subSequence(0, n - 1));
                        } else if ("清空".equals(key)) {
                            t.setText("");
                        } else if (t.length() < 20) {
                            t.append(key);
                        }
                    }
                });
                pr.addView(kb);
            }
            pad.addView(pr);
        }

        final TextView msg = text("", 13.5f, 0xFFFCA5A5);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mLp.topMargin = dp(10);
        box.addView(msg, mLp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = dp(16);
        box.addView(row, rLp);

        Button cancel = smallButton("取消");
        attachFocusScale(cancel);
        row.addView(cancel);

        final Button ok = smallButton("保存");
        attachFocusScale(ok);
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        okLp.leftMargin = dp(10);
        row.addView(ok, okLp);

        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideKeyboard();
                d.dismiss();
            }
        });

        // 遥控器在第二格里直接按 OK（IME 的完成键）就保存，省得再用方向键去找按钮
        e2.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    ok.performClick();
                    return true;
                }
                return false;
            }
        });

        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String a = e1.getText().toString().trim();
                final String b = e2.getText().toString().trim();
                if (a.length() < 4) {
                    msg.setTextColor(0xFFFCA5A5);
                    msg.setText("新密码至少 4 位");
                    e1.requestFocus();
                    return;
                }
                if (!a.equals(b)) {
                    msg.setTextColor(0xFFFCA5A5);
                    msg.setText("两次输入的新密码不一致");
                    e2.requestFocus();
                    return;
                }
                msg.setTextColor(SUB);
                msg.setText("保存中…");
                ok.setEnabled(false);
                hideKeyboard();

                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final String[] res = submitPassword(a, b);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                ok.setEnabled(true);
                                if ("1".equals(res[0])) {
                                    msg.setTextColor(0xFF86EFAC);
                                    msg.setText(res[1].length() > 0 ? res[1] : "密码已修改");
                                    e1.setText("");
                                    e2.setText("");
                                    ok.postDelayed(new Runnable() {
                                        @Override
                                        public void run() {
                                            try {
                                                d.dismiss();
                                            } catch (Throwable ignored) {
                                            }
                                        }
                                    }, 1200);
                                } else {
                                    msg.setTextColor(0xFFFCA5A5);
                                    msg.setText(res[1].length() > 0 ? res[1] : "修改失败");
                                }
                            }
                        });
                    }
                }).start();
            }
        });

        d.setContentView(box);
        d.setCanceledOnTouchOutside(false);

        // 焦点不在输入框（比如停在数字键盘或按钮上）时，遥控器数字键也能直接打进去
        d.setOnKeyListener(new DialogInterface.OnKeyListener() {
            @Override
            public boolean onKey(DialogInterface dg, int code, KeyEvent ev) {
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                EditText t = active[0];
                if (t == null) return false;
                int n = -1;
                if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
                    n = code - KeyEvent.KEYCODE_0;
                } else if (code >= KeyEvent.KEYCODE_NUMPAD_0 && code <= KeyEvent.KEYCODE_NUMPAD_9) {
                    n = code - KeyEvent.KEYCODE_NUMPAD_0;
                }
                if (n >= 0) {
                    if (t.length() < 20) t.append(String.valueOf(n));
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DEL) {
                    int len = t.length();
                    if (len > 0) {
                        t.setText(t.getText().subSequence(0, len - 1));
                        return true;
                    }
                }
                return false;
            }
        });

        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.6f;
            w.setAttributes(lp);
        }
        d.show();
        if (w != null) {
            w.setGravity(Gravity.CENTER);
            w.setLayout(dp(560), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        e1.requestFocus();
    }

    private void hideKeyboard() {
        try {
            InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            View v = getCurrentFocus();
            if (im != null && v != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 电视上禁用系统输入法（Amlogic 那个 RemoteIME 是整屏英文键盘，遥控器操作很痛苦）。
     * 输入统一走：遥控器数字键 + 弹窗里的数字键盘。
     */
    private void noSoftKeyboard(EditText e) {
        try {
            e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                    | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                e.setShowSoftInputOnFocus(false);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * 调面板的 /api/passwd。来自 127.0.0.1 的请求本机放行 + 免旧密码，
     * 另外带上 .local_token 作为 X-ET-Local 双保险。
     * 返回 { "1"/"0", 提示文案 }
     */
    private String[] submitPassword(String nw, String nw2) {
        HttpURLConnection c = null;
        try {
            String body = "old=" + URLEncoder.encode("", "UTF-8")
                    + "&new=" + URLEncoder.encode(nw, "UTF-8")
                    + "&new2=" + URLEncoder.encode(nw2, "UTF-8");
            c = (HttpURLConnection) new URL(PANEL + "/api/passwd").openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(6000);
            c.setReadTimeout(6000);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8");
            c.setRequestProperty("User-Agent", "ETRemote/1.1");
            String tok = readToken();
            if (tok != null) c.setRequestProperty("X-ET-Local", tok);
            OutputStream os = c.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.flush();
            os.close();

            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = readAll(in);
            boolean ok = text != null && text.matches("(?s).*\"ok\"\\s*:\\s*true.*");
            String m = "";
            if (text != null) {
                java.util.regex.Matcher mt =
                        java.util.regex.Pattern.compile("\"msg\"\\s*:\\s*\"([^\"]*)\"").matcher(text);
                if (mt.find()) m = mt.group(1);
            }
            if (ok) return new String[]{"1", m};
            if (m.length() == 0) m = "修改失败（HTTP " + code + "）";
            return new String[]{"0", m};
        } catch (Throwable t) {
            return new String[]{"0", "请求失败：面板可能没起来"};
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private String readAll(InputStream in) {
        if (in == null) return null;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------- 控制台 ----------------

    private void openConsole() {
        if (web == null) {
            buildWeb();
            root.addView(web, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            open();
        }
        web.setVisibility(View.VISIBLE);
        home.setVisibility(View.GONE);
        consoleOpen = true;
        tvConsole.setText("控制台　已打开");
        tvConsole.setTextColor(0xFF4ADE80);
    }

    private void closeConsole() {
        consoleOpen = false;
        if (web != null) web.setVisibility(View.GONE);
        home.setVisibility(View.VISIBLE);
        tvConsole.setText("控制台　已关闭");
        tvConsole.setTextColor(SUB);
        btnOpen.requestFocus();
        probeService();
    }

    private void buildWeb() {
        web = new WebView(this);
        web.setBackgroundColor(BG);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        if (Build.VERSION.SDK_INT >= 21) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 21) {
            cm.setAcceptThirdPartyCookies(web, true);
        }

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                if (url != null && !url.startsWith(PANEL) && !url.startsWith("about:")) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                        return true;
                    } catch (Throwable ignored) {
                    }
                }
                return false;
            }

            @Override
            public void onReceivedError(WebView v, int code, String desc, String url) {
                showOffline();
            }

            /**
             * 这类老固件的 WebView（66.x，Amlogic 定制）在内存紧张时渲染进程会崩，
             * 默认行为是把整个 APP 一起 abort 掉。这里接管掉：退回首页，让用户重开。
             */
            @Override
            public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail detail) {
                try {
                    root.removeView(v);
                } catch (Throwable ignored) {
                }
                try {
                    v.destroy();
                } catch (Throwable ignored) {
                }
                web = null;
                consoleOpen = false;
                home.setVisibility(View.VISIBLE);
                tvConsole.setText("控制台　已关闭");
                tvConsole.setTextColor(SUB);
                btnOpen.requestFocus();
                android.widget.Toast.makeText(MainActivity.this,
                        "面板界面异常退出，已退回首页，可以再点「打开」重试",
                        android.widget.Toast.LENGTH_LONG).show();
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient());
    }

    /**
     * WebView 的 Cookie 落盘是异步的：带着 ?lt= 跳转拿到 cookie 后，页面里紧接着发的
     * XHR 常常还没带上 cookie，就被面板判成 401。所以这里先用原生 HTTP 把会话 cookie
     * 拿到手、直接塞进 CookieManager，再加载页面，稳定得多。
     */
    private void open() {
        final String token = readToken();
        if (token == null) {
            web.loadUrl(PANEL + "/");
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                String session = null;
                try {
                    HttpURLConnection c =
                            (HttpURLConnection) new URL(PANEL + "/?lt=" + token).openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(4000);
                    c.setReadTimeout(4000);
                    c.setRequestProperty("User-Agent", "ETRemote/1.1");
                    c.getResponseCode();
                    java.util.List<String> sc = c.getHeaderFields().get("Set-Cookie");
                    if (sc != null) {
                        for (String s : sc) {
                            if (s != null && s.startsWith("etsess=")) {
                                session = s.split(";")[0];
                                break;
                            }
                        }
                    }
                    c.disconnect();
                } catch (Throwable ignored) {
                }
                final String cookie = session;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (cookie != null) {
                            CookieManager cm = CookieManager.getInstance();
                            cm.setCookie(PANEL, cookie + "; Path=/");
                            cm.flush();
                            web.loadUrl(PANEL + "/");
                        } else {
                            web.loadUrl(PANEL + "/?lt=" + token);
                        }
                    }
                });
            }
        }).start();
    }

    private void showOffline() {
        String target = startUrl();
        String html = "<!DOCTYPE html><html><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<style>body{background:#0f1216;color:#e6edf3;margin:0;height:100vh;display:flex;"
                + "align-items:center;justify-content:center;font:16px/1.8 -apple-system,'PingFang SC',sans-serif}"
                + ".box{text-align:center}button{margin-top:20px;background:#3b82f6;border:0;color:#fff;"
                + "padding:13px 34px;border-radius:9px;font-size:17px}</style></head><body><div class='box'>"
                + "<div style='font-size:22px'>面板还没起来</div>"
                + "<div style='color:#8b98a5;margin-top:10px'>9998 没响应，可能刚开完机，等几秒再点重试</div>"
                + "<button onclick=\"location.href='" + target + "'\">重试</button>"
                + "<div style='color:#8b98a5;font-size:13px;margin-top:20px'>"
                + "面板程序：/data/easytier/etpanel · 端口 9998</div>"
                + "</div></body></html>";
        web.loadDataWithBaseURL(PANEL, html, "text/html", "utf-8", null);
    }

    // ---------------- 返回键 ----------------

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (consoleOpen) {
                if (web != null && web.canGoBack()) {
                    web.goBack();
                } else {
                    closeConsole();
                }
                return true;
            }
            if (web != null && web.canGoBack()) {
                web.goBack();
                return true;
            }
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, e);
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.loadUrl("about:blank");
            web.destroy();
        }
        super.onDestroy();
    }
}
