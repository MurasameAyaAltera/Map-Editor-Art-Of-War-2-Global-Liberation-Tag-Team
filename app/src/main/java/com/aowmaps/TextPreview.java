package com.aowmaps;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import aowtool.CustomCampaign;

/**
 * Pratinjau layar teks J2ME Custom Campaign: kotak 15 huruf x 6 baris, huruf besar, bungkus kata sama dengan game
 * ({@link CustomCampaign#wrap}). Layar bisa digulir 3 baris per ketukan (tombol Atas / Bawah game).
 *
 * Dua mode:
 *   {@link #showIntro}: 6 baris isi.
 *   {@link #showCard}: kartu misi = judul (maks 2 baris) + 1 baris kosong + (6 - judul - 1) baris briefing.
 */
final class TextPreview extends LinearLayout {
    private final TextView screen, label;
    private final Button prev, next;
    private List<String> head = new ArrayList<String>();
    private List<String> lines = new ArrayList<String>();
    private int rows = CustomCampaign.PAGE_ROWS;
    private List<Integer> tops = new ArrayList<Integer>();
    private int idx;

    TextPreview(Context c) {
        super(c);
        setOrientation(VERTICAL);
        float d = c.getResources().getDisplayMetrics().density;
        int pad = (int) (8 * d + 0.5f);

        screen = new TextView(c);
        screen.setTypeface(Typeface.MONOSPACE);
        screen.setTextSize(14);
        screen.setTextColor(0xFFE8E8E8);
        screen.setBackgroundColor(0xFF1B1B1B);
        screen.setPadding(pad, pad, pad, pad);
        screen.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(screen, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        LinearLayout bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        prev = new Button(c);
        prev.setText("\u25B2 Atas");
        prev.setAllCaps(false);
        prev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (idx > 0) { idx--; render(); } }
        });
        next = new Button(c);
        next.setText("\u25BC Bawah");
        next.setAllCaps(false);
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (idx < tops.size() - 1) { idx++; render(); } }
        });
        label = new TextView(c);
        label.setTextSize(12);
        label.setGravity(Gravity.CENTER);
        bar.addView(prev, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(label, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.4f));
        bar.addView(next, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        addView(bar);
    }

    /** Layar Intro: 6 baris isi. */
    void showIntro(String raw) {
        head = new ArrayList<String>();
        lines = CustomCampaign.screenLines(raw);
        rows = CustomCampaign.PAGE_ROWS;
        reset();
    }

    /** Kartu misi: judul (maks 2 baris) lalu briefing. */
    void showCard(String title, String briefing) {
        head = CustomCampaign.titleLines(title);
        lines = CustomCampaign.screenLines(briefing);
        rows = CustomCampaign.briefingRows(head.size());
        reset();
    }

    private void reset() {
        tops = CustomCampaign.screenTops(lines.size(), rows);
        if (idx >= tops.size()) idx = tops.size() - 1;
        if (idx < 0) idx = 0;
        render();
    }

    private static String pad(String s, int w) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < w) b.append(' ');
        return b.toString();
    }

    private void render() {
        int w = CustomCampaign.WIDTH;
        StringBuilder bar = new StringBuilder("+");
        for (int i = 0; i < w; i++) bar.append('-');
        bar.append('+');
        StringBuilder sb = new StringBuilder();
        sb.append(bar).append('\n');
        int used = 0;
        for (String h : head) { sb.append('|').append(pad(h, w)).append("|\n"); used++; }
        if (!head.isEmpty()) { sb.append('|').append(pad("", w)).append("|\n"); used++; }
        int top = tops.isEmpty() ? 0 : tops.get(idx);
        for (int r = 0; used < CustomCampaign.PAGE_ROWS; r++, used++) {
            String t = top + r < lines.size() ? lines.get(top + r) : "";
            sb.append('|').append(pad(t, w)).append("|\n");
        }
        sb.append(bar);
        screen.setText(sb.toString());
        int from = lines.isEmpty() ? 0 : top + 1;
        int to = Math.min(lines.size(), top + rows);
        label.setText("Layar " + (idx + 1) + "/" + tops.size() + "\nbaris " + from + "-" + to + " dari " + lines.size());
        prev.setEnabled(idx > 0);
        next.setEnabled(idx < tops.size() - 1);
    }
}
