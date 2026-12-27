package com.hutch.netprobe;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.StrictMode;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** 报告落盘与分享：应用目录必存，Android 10+ 另外存一份到 Download/NetProbe */
public final class Export {

    public static final String MIME =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private static Uri lastPublic;

    private Export() {
    }

    public static File dir(Context c) {
        File d = new File(c.getExternalFilesDir(null), "NetProbe");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /**
     * 保存报告。
     *
     * @return 应用内绝对路径，失败返回空串
     */
    public static String save(Context c, String name, byte[] data) {
        File f = new File(dir(c), name);
        try {
            FileOutputStream fo = new FileOutputStream(f);
            fo.write(data);
            fo.flush();
            fo.close();
        } catch (Throwable t) {
            return "";
        }
        lastPublic = null;
        try {
            lastPublic = toDownloads(c, name, data);
        } catch (Throwable ignored) {
        }
        return f.getAbsolutePath();
    }

    /** Android 10 起可用 MediaStore 写公共下载目录，无需存储权限 */
    private static Uri toDownloads(Context c, String name, byte[] data) throws Exception {
        if (Build.VERSION.SDK_INT < 29) return null;

        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, MIME);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/NetProbe");
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);

        Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (uri == null) return null;

        OutputStream os = c.getContentResolver().openOutputStream(uri);
        os.write(data);
        os.flush();
        os.close();

        ContentValues done = new ContentValues();
        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
        c.getContentResolver().update(uri, done, null, null);
        return uri;
    }

    /** 公共副本的显示名，用于界面上告知用户去哪找 */
    public static String publicHint(Context c) {
        return lastPublic == null ? "" : "Download/NetProbe";
    }

    public static void share(Context c, String path) {
        if (path == null || path.length() == 0) {
            Toast.makeText(c, "还没有可导出的报告", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            // 允许以 file:// 分享（targetSdk 24+ 默认拦截）
            StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());

            Uri uri = lastPublic != null ? lastPublic : Uri.fromFile(new File(path));
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(MIME);
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.putExtra(Intent.EXTRA_SUBJECT, "NetProbe 测速报告");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            c.startActivity(Intent.createChooser(i, "发送 Excel 到"));
        } catch (Throwable t) {
            Toast.makeText(c, "分享失败：" + t, Toast.LENGTH_LONG).show();
        }
    }

    public static void open(Context c, String path) {
        if (path == null || path.length() == 0) {
            Toast.makeText(c, "还没有可打开的报告", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
            Uri uri = lastPublic != null ? lastPublic : Uri.fromFile(new File(path));
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, MIME);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            c.startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(c, "没有可打开 Excel 的应用，已保存到 " + path, Toast.LENGTH_LONG).show();
        }
    }
}
