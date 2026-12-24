package com.cnmeeko.etgate;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/**
 * 「远程管理」启动壳（用户应用形态）
 * 当贝桌面只列 /data/app 的用户应用，priv-app 里的 ETRemote 图标放不上桌面。
 * 这个壳装在 /data，图标叫「远程管理」，点开就拉起真正的 ETRemote。
 */
public class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        // 1) 首选：拉起系统里的 ETRemote 主界面（免密直连 127.0.0.1:9998）
        Intent i = new Intent();
        i.setComponent(new ComponentName("com.cnmeeko.etremote", "com.cnmeeko.etremote.MainActivity"));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
            finish();
            return;
        } catch (Exception ignored) {
        }

        // 2) 兜底：主 APK 不在时，用浏览器打开本机面板
        Intent w = new Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:9998/"));
        w.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(w);
        } catch (Exception ignored) {
        }
        finish();
    }
}
