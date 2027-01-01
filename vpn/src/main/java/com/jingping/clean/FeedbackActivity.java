package com.jingping.clean;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 问题反馈 · 错误日志。
 * 展示环境信息和运行记录；可以一键导出成 txt 文件发给开发者排查问题。
 */
public class FeedbackActivity extends BaseActivity {

    private static final int REQ_EXPORT = 2001;

    private TextView tvLog;
    private String dump = "";
    private String pendingName = "";

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_feedback);

        tvLog = (TextView) findViewById(R.id.tvLog);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        findViewById(R.id.btnClear).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                LogBook.clear(FeedbackActivity.this);
                load();
                Toast.makeText(FeedbackActivity.this, "已清空", Toast.LENGTH_SHORT).show();
            }
        });
        findViewById(R.id.btnCopy).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { copy(); }
        });
        findViewById(R.id.btnExport).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exportFile(); }
        });

        load();
    }

    private void load() {
        dump = buildDump();
        tvLog.setText(dump);
    }

    private String buildDump() {
        return LogBook.env(this) + "\n—— 运行记录 ——\n" + LogBook.read(this);
    }

    private void copy() {
        try {
            dump = buildDump();
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("log", dump));
            Toast.makeText(this, "已复制，直接粘贴发我就行", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "复制失败", Toast.LENGTH_SHORT).show();
        }
    }

    /** 调系统「保存到文件」：自己选目录（下载 / 文档等），不用存储权限 */
    private void exportFile() {
        dump = buildDump();
        tvLog.setText(dump);
        try {
            String ts = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(new Date());
            pendingName = "来什么干什么-错误日志-" + ts + ".txt";
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TITLE, pendingName);
            startActivityForResult(i, REQ_EXPORT);
        } catch (Throwable t) {
            // 个别 ROM 没有文档选择器，退回存到应用外部目录
            fallbackSave(t);
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_EXPORT) return;
        if (res != RESULT_OK || data == null || data.getData() == null) {
            Toast.makeText(this, "已取消导出", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = data.getData();
        OutputStream os = null;
        try {
            os = getContentResolver().openOutputStream(uri, "w");
            if (os == null) throw new IllegalStateException("无法写入所选位置");
            os.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});   // UTF-8 BOM，Windows 记事本不乱码
            os.write(dump.getBytes("UTF-8"));
            os.flush();
            os.close();
            os = null;
            LogBook.add(this, "feedback", "export ok " + pendingName);
            Toast.makeText(this, "已导出：" + pendingName, Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            LogBook.add(this, "feedback", "export fail: " + t);
            Toast.makeText(this, "导出失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        } finally {
            if (os != null) try { os.close(); } catch (Throwable ignored) {}
        }
    }

    private void fallbackSave(Throwable why) {
        try {
            File dir = getExternalFilesDir(null);
            if (dir == null) dir = getFilesDir();
            File f = new File(dir, pendingName);
            FileOutputStream out = new FileOutputStream(f);
            out.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
            out.write(dump.getBytes("UTF-8"));
            out.close();
            LogBook.add(this, "feedback", "fallback export ok " + f.getAbsolutePath());
            Toast.makeText(this, "已保存到：" + f.getAbsolutePath(), Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            LogBook.add(this, "feedback", "fallback export fail: " + t + " / " + why);
            Toast.makeText(this, "导出失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}