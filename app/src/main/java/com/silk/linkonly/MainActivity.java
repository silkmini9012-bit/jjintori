package com.silk.linkonly;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private TextView status;
    private TextView urlView;
    private static final Pattern URL_PATTERN = Pattern.compile("https?://\\S+");

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(24);
        root.setPadding(pad, dp(48), pad, pad);
        root.setBackgroundColor(Color.WHITE);

        status = new TextView(this);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        status.setGravity(Gravity.CENTER);
        status.setTextColor(Color.BLACK);
        root.addView(status);

        urlView = new TextView(this);
        urlView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        urlView.setGravity(Gravity.CENTER);
        urlView.setTextColor(Color.DKGRAY);
        urlView.setPadding(0, dp(32), 0, dp(48));
        root.addView(urlView);

        Button again = new Button(this);
        again.setText("다시 확인");
        again.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
        again.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(120));
        again.setLayoutParams(lp);
        again.setOnClickListener(v -> processClipboard());
        root.addView(again);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        processClipboard();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) processClipboard();
    }

    private void processClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        String text = null;
        if (cm != null && cm.hasPrimaryClip()) {
            ClipData clip = cm.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence cs = clip.getItemAt(0).coerceToText(this);
                if (cs != null) text = cs.toString();
            }
        }
        String url = extractLastUrl(text);
        if (url == null) {
            status.setText("주소가 없어요.\n글 전체를 복사한 뒤\n다시 열어주세요");
            urlView.setText("");
            return;
        }
        if (!url.equals(text.trim())) {
            cm.setPrimaryClip(ClipData.newPlainText("url", url));
        }
        status.setText("✅ 주소만 복사됐어요");
        urlView.setText(url);
    }

    private String extractLastUrl(String text) {
        if (text == null) return null;
        Matcher m = URL_PATTERN.matcher(text);
        String last = null;
        while (m.find()) last = m.group();
        if (last == null) return null;
        while (!last.isEmpty() && ".,)]}\u3002".contains(last.substring(last.length() - 1))) {
            last = last.substring(0, last.length() - 1);
        }
        return last.isEmpty() ? null : last;
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }
}
