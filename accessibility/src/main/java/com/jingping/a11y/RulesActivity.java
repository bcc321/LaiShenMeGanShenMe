package com.jingping.a11y;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** 关键词 + 应用白名单 */
public class RulesActivity extends BaseActivity {

    private static final String[] BUILTIN = {"跳过", "跳过广告", "点击跳过", "关闭广告", "关闭推广", "skip", "skip ad", "close ad", "不感兴趣", "×"};

    private EditText etDomain;
    private LinearLayout listBlock, listAllow;
    private TextView tvBaseInfo;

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
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    private void add(boolean block) {
        String d = etDomain.getText().toString().trim();
        if (d.length() == 0) {
            Toast.makeText(this, "先填点东西", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!block && d.indexOf('.') <= 0) {
            Toast.makeText(this, "白名单要填应用包名，例如 com.xunlei.downloadprovider",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (block && d.length() > 12) {
            Toast.makeText(this, "关键词太长了，写屏幕上出现的那几个字就行", Toast.LENGTH_SHORT).show();
            return;
        }
        if (block) {
            Prefs.addUserBlock(this, d);
            Prefs.removeUserAllow(this, d);
        } else {
            Prefs.addUserAllow(this, d);
            Prefs.removeUserBlock(this, d);
        }
        etDomain.setText("");
        render();
        Toast.makeText(this, (block ? "已加入关键词：" : "已加入白名单：") + d, Toast.LENGTH_SHORT).show();
    }

    private void render() {
        palette = Palette.of(this);
        tvBaseInfo.setText("内置关键词：" + BUILTIN.length + " 条 + 控件 id 规则 18 条\n"
                + "自己加的：" + Prefs.userBlock(this).size() + " 条\n"
                + "只在出现「广告」字样的界面里才会去点，避免误伤。\n"
                + "同一个位置 2 秒内只点一次，点不掉就放弃。");

        layout(listBlock, Prefs.userBlock(this), true);
        layout(listAllow, Prefs.userAllow(this), false);
    }

    private void layout(LinearLayout parent, List<String> items, boolean block) {
        parent.removeAllViews();
        if (items.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText(block ? "还没有自定义关键词" : "还没有白名单应用");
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