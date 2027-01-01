package com.jingping.clean;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public class RulesActivity extends BaseActivity {

    private EditText etDomain;
    private LinearLayout listBlock, listAllow;
    private TextView tvBaseInfo;
    private int baseCount = 0;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rules);

        etDomain = (EditText) findViewById(R.id.etDomain);
        listBlock = (LinearLayout) findViewById(R.id.listBlock);
        listAllow = (LinearLayout) findViewById(R.id.listAllow);
        tvBaseInfo = (TextView) findViewById(R.id.tvBaseInfo);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        findViewById(R.id.btnAddBlock).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { add(true); }
        });
        findViewById(R.id.btnAddAllow).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { add(false); }
        });

        new Thread(new Runnable() {
            @Override public void run() {
                baseCount = DomainMatcher.get(RulesActivity.this).size();
                runOnUiThread(new Runnable() {
                    @Override public void run() { render(); }
                });
            }
        }).start();
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    private void add(boolean block) {
        String raw = etDomain.getText().toString().trim();
        String d = normalize(raw);
        if (d == null) {
            Toast.makeText(this, "域名格式不对，例如：umeng.com", Toast.LENGTH_SHORT).show();
            return;
        }
        if (block) {
            Prefs.addUserBlock(this, d);
            Prefs.removeUserAllow(this, d);
        } else {
            Prefs.addUserAllow(this, d);
            Prefs.removeUserBlock(this, d);
        }
        DomainMatcher.get(this).refreshUserRules(this);
        etDomain.setText("");
        render();
        Toast.makeText(this, (block ? "已加入拦截：" : "已加入放行：") + d, Toast.LENGTH_SHORT).show();
    }

    /** 允许直接粘贴网址，自动抽出域名 */
    private static String normalize(String s) {
        if (s == null) return null;
        String d = s.trim().toLowerCase(java.util.Locale.US);
        int p = d.indexOf("://");
        if (p >= 0) d = d.substring(p + 3);
        int slash = d.indexOf('/');
        if (slash > 0) d = d.substring(0, slash);
        int colon = d.indexOf(':');
        if (colon > 0) d = d.substring(0, colon);
        while (d.startsWith(".")) d = d.substring(1);
        while (d.endsWith(".")) d = d.substring(0, d.length() - 1);
        if (d.length() < 4 || d.indexOf('.') <= 0) return null;
        if (d.contains(" ")) return null;
        return d;
    }

    private void render() {
        palette = Palette.of(this);
        tvBaseInfo.setText("内置规则库：" + String.format(java.util.Locale.CHINA, "%,d", baseCount) + " 条域名\n"
                + "覆盖国内外主流广告 SDK、广告联盟与追踪服务。\n"
                + "匹配方式为后缀匹配，拦截 a.com 会连带拦截 x.y.a.com。");

        layout(listBlock, Prefs.userBlock(this), true);
        layout(listAllow, Prefs.userAllow(this), false);
    }

    private void layout(LinearLayout parent, List<String> items, boolean block) {
        parent.removeAllViews();
        if (items.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText(block ? "还没有自定义拦截规则" : "还没有放行规则");
            tv.setTextColor(palette.subtle);
            tv.setTextSize(12f);
            tv.setPadding(2, 8, 2, 8);
            parent.addView(tv);
            return;
        }

        LayoutInflater inf = LayoutInflater.from(this);
        for (final String d : items) {
            View row = inf.inflate(R.layout.item_rule, parent, false);
            TextView tv = (TextView) row.findViewById(R.id.tvDomain);
            tv.setText(d);
            tv.setTextColor(block ? palette.text : palette.accent);

            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
            lp.bottomMargin = dp(8);
            row.setLayoutParams(lp);

            row.findViewById(R.id.btnDel).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (block) Prefs.removeUserBlock(RulesActivity.this, d);
                    else Prefs.removeUserAllow(RulesActivity.this, d);
                    DomainMatcher.get(RulesActivity.this).refreshUserRules(RulesActivity.this);
                    render();
                }
            });
            parent.addView(row);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}