package com.aowmaps;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.*;
import aowtool.AowMap;
import aowtool.Briefing;
import java.util.ArrayList;
import java.util.List;

/** Editor of the map's message table: dialog lines per message (op 28 A) and who speaks each line. */
final class MessageDialog {
    private final Activity act;
    private final List<List<Briefing.Line>> msgs;
    private final LinearLayout form;

    private MessageDialog(Activity act, List<List<Briefing.Line>> msgs) {
        this.act = act;
        this.msgs = msgs;
        form = new LinearLayout(act);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(24, 12, 24, 12);
    }

    static void show(Activity act, final AowMap m, final MapView view, final TextView info) {
        List<List<Briefing.Line>> msgs = Briefing.messages(m.rest);
        if (msgs == null) {
            Toast.makeText(act, "Tabel pesan peta ini tidak dikenali", Toast.LENGTH_LONG).show();
            return;
        }
        final MessageDialog d = new MessageDialog(act, msgs);
        d.build();
        ScrollView sv = new ScrollView(act);
        sv.addView(d.form);
        final AlertDialog dlg = new AlertDialog.Builder(act).setTitle("Pesan & pembicara").setView(sv)
                .setPositiveButton("Terapkan", null).setNegativeButton("Batal", null).create();
        dlg.setCanceledOnTouchOutside(false);
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                view.checkpoint();
                String err = m.setMessages(d.msgs);
                if (err != null) {
                    view.discardCheckpoint();
                    Toast.makeText(d.act, err, Toast.LENGTH_LONG).show();
                    return;
                }
                info.setText("Tabel pesan diubah. Tekan Undo untuk membatalkan.");
                dlg.dismiss();
            }
        });
    }

    private int lines() {
        int n = 0;
        for (List<Briefing.Line> g : msgs) n += g.size();
        return n;
    }

    private void label(String s) {
        TextView t = new TextView(act);
        t.setText(s);
        form.addView(t);
    }

    private void button(LinearLayout row, String s, final Runnable r) {
        Button b = new Button(act);
        b.setText(s);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { r.run(); build(); }
        });
        row.addView(b);
    }

    private void build() {
        form.removeAllViews();
        label("Baris terpakai " + lines() + "/" + Briefing.MAX_LINES + ", pesan " + msgs.size() + "/"
                + Briefing.MAX_MESSAGES);
        for (int k = 0; k < msgs.size(); k++) {
            final List<Briefing.Line> g = msgs.get(k);
            label("\n== Pesan " + k + " (op 28 A=" + k + ") ==");
            for (int i = 0; i < g.size(); i++) line(g, i);
            LinearLayout row = new LinearLayout(act);
            button(row, "+ Baris", new Runnable() {
                public void run() {
                    if (lines() < Briefing.MAX_LINES) g.add(new Briefing.Line("", 0));
                }
            });
            form.addView(row);
        }
        LinearLayout row = new LinearLayout(act);
        button(row, "+ Pesan", new Runnable() {
            public void run() {
                if (msgs.size() >= Briefing.MAX_MESSAGES || lines() >= Briefing.MAX_LINES) return;
                List<Briefing.Line> g = new ArrayList<Briefing.Line>();
                g.add(new Briefing.Line("", 0));
                msgs.add(g);
            }
        });
        button(row, "Hapus pesan akhir", new Runnable() {
            public void run() { if (!msgs.isEmpty()) msgs.remove(msgs.size() - 1); }
        });
        form.addView(row);
    }

    private void line(final List<Briefing.Line> g, final int i) {
        final Briefing.Line l = g.get(i);
        Spinner sp = new Spinner(act);
        List<String> names = new ArrayList<String>(java.util.Arrays.asList(Briefing.SPEAKERS));
        while (names.size() <= l.speaker) names.add("Kode " + names.size());
        ArrayAdapter<String> ad = new ArrayAdapter<String>(act, android.R.layout.simple_spinner_item, names);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        sp.setSelection(l.speaker);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { l.speaker = pos; }
            public void onNothingSelected(AdapterView<?> p) {}
        });
        form.addView(sp);
        EditText et = new EditText(act);
        et.setText(l.text);
        et.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { l.text = s.toString(); }
            public void afterTextChanged(android.text.Editable e) {}
        });
        form.addView(et);
        LinearLayout row = new LinearLayout(act);
        button(row, "Naik", new Runnable() {
            public void run() { if (i > 0) java.util.Collections.swap(g, i, i - 1); }
        });
        button(row, "Turun", new Runnable() {
            public void run() { if (i + 1 < g.size()) java.util.Collections.swap(g, i, i + 1); }
        });
        button(row, "Hapus", new Runnable() {
            public void run() { if (g.size() > 1) g.remove(i); }
        });
        form.addView(row);
    }
}
