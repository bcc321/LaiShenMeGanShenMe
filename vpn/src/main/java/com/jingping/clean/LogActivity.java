package com.jingping.clean;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class LogActivity extends BaseActivity {

    private LinearLayout container;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss", Locale.CHINA);
    private int lastVersion = -1;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            render();
            handler.postDelayed(this, 2000);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_log);
        container = (LinearLayout) findViewById(R.id.listContainer);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        findViewById(R.id.btnClear).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                BlockLog.clear();
                render();
                Toast.makeText(LogActivity.this, "已清空", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        render();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 2000);
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    private void render() {
        int v = BlockLog.version();
        if (v == lastVersion) return;   // 没有新记录就不重建列表
        lastVersion = v;

        palette = Palette.of(this);
        List<BlockLog.Rec> list = BlockLog.snapshot(false);
        container.removeAllViews();

        if (list.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText("暂无记录。开启拦截后，App 的每次域名解析都会出现在这里。");
            tv.setTextColor(palette.muted);
            tv.setTextSize(12.5f);
            tv.setLineSpacing(4f, 1f);
            tv.setPadding(4, 40, 4, 0);
            container.addView(tv);
            return;
        }

        LayoutInflater inf = LayoutInflater.from(this);
        // 只画前 80 条：原来 200 行 inflated 一次要几十毫秒，滑不动
        int limit = Math.min(list.size(), 80);
        List<String> allow = Prefs.userAllow(this);
        for (int i = 0; i < limit; i++) {
            final BlockLog.Rec e = list.get(i);
            View row = inf.inflate(R.layout.item_log, container, false);

            TextView tvDomain = (TextView) row.findViewById(R.id.tvDomain);
            TextView tvMeta = (TextView) row.findViewById(R.id.tvMeta);
            TextView btnAct = (TextView) row.findViewById(R.id.btnAct);

            tvDomain.setText(e.domain);
            tvDomain.setTextColor(e.blocked ? palette.text : palette.muted);
            tvMeta.setText((e.blocked ? "已拦截" : "已放行")
                    + " · " + e.hits + " 次 · " + sdf.format(new Date(e.time)));

            final boolean allowed = allow.contains(e.domain);
            btnAct.setText(allowed ? "已放行" : "放行");
            btnAct.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!Prefs.userAllow(LogActivity.this).contains(e.domain)) {
                        Prefs.addUserAllow(LogActivity.this, e.domain);
                        Prefs.removeUserBlock(LogActivity.this, e.domain);
                        DomainMatcher.get(LogActivity.this).refreshUserRules(LogActivity.this);
                        Toast.makeText(LogActivity.this, "已放行 " + e.domain, Toast.LENGTH_SHORT).show();
                        lastVersion = -1;   // 强制重绘一次
                        render();
                    }
                }
            });

            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
            lp.bottomMargin = dp(8);
            row.setLayoutParams(lp);
            container.addView(row);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}