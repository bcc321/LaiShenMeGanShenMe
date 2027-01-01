package com.jingping.a11y;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

/** 把运行日志和崩溃记录摊开给用户看，一键复制或分享 */
public class FeedbackActivity extends BaseActivity {

    private TextView tvLog;
    private String dump = "";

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
            @Override public void onClick(View v) {
                copy();
            }
        });
        findViewById(R.id.btnShare).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_SUBJECT, "来什么干什么 问题反馈");
                    i.putExtra(Intent.EXTRA_TEXT, dump);
                    startActivity(Intent.createChooser(i, "发送给谁"));
                } catch (Throwable t) {
                    Toast.makeText(FeedbackActivity.this, "没有可用的分享方式，用复制吧", Toast.LENGTH_SHORT).show();
                }
            }
        });

        load();
    }

    private void load() {
        dump = LogBook.env(this) + "\n\n—— 运行记录 ——\n" + LogBook.read(this);
        tvLog.setText(dump);
    }

    private void copy() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("log", dump));
            Toast.makeText(this, "已复制，直接粘贴发我就行", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "复制失败", Toast.LENGTH_SHORT).show();
        }
    }
}