package com.aowmaps;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

import aowtool.AowMap;
import aowtool.CampaignSet;
import aowtool.CampaignMission;
import aowtool.CustomCampaign;
import aowtool.JarProject;
import aowtool.Passability;

/**
 * Editor Custom Campaign: Intro Story, daftar misi (maks. 20), judul + briefing tiap misi, dan peta tiap misi
 * (diedit di canvas {@link EditorActivity}). Data ada di {@link Session#campaign}.
 */
public class CampaignActivity extends Activity {
    private static final int REQ_MAP_FILE = 21, REQ_PROJ_SAVE = 22, REQ_PROJ_LOAD = 23;

    private CustomCampaign cc;
    private TextView head, status, issues;
    private Button tabIntro, tabMisi;
    private ScrollView panelIntro;
    private LinearLayout panelMisi;
    private EditText etIntro;
    private TextView introInfo;
    private TextPreview introPreview;
    private ListView list;
    private MissionAdapter adapter;
    private boolean syncingIntro;
    /** Indeks misi yang petanya diganti oleh pilihan berikutnya; -1 = menambah misi baru. */
    private int pendingReplace = -1;
    private static boolean lastTabMisi = true;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Session.init(this);
        Session.set();
        if (Session.campaign == null) Session.replaceCurrent(new CustomCampaign());
        cc = Session.campaign;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), 0, dp(12), dp(8));
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets insets) {
                v.setPadding(dp(12), insets.getSystemWindowInsetTop(), dp(12), dp(8));
                return insets;
            }
        });

        head = new TextView(this);
        head.setText("Custom Campaign");
        head.setTextSize(18);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(head);

        status = new TextView(this);
        status.setTextSize(12);
        root.addView(status);

        issues = new TextView(this);
        issues.setTextSize(12);
        root.addView(issues);

        LinearLayout tabs = new LinearLayout(this);
        tabIntro = tabButton("Intro", new View.OnClickListener() {
            public void onClick(View v) { showTab(false); }
        });
        tabMisi = tabButton("Daftar Misi", new View.OnClickListener() {
            public void onClick(View v) { showTab(true); }
        });
        tabs.addView(tabIntro, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tabs.addView(tabMisi, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(tabs);

        // ---- tab Intro
        panelIntro = new ScrollView(this);
        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(0, dp(6), 0, dp(6));
        TextView l1 = new TextView(this);
        l1.setText("Intro Story (tampil sebelum Misi 1)");
        l1.setTypeface(Typeface.DEFAULT_BOLD);
        in.addView(l1);
        etIntro = new EditText(this);
        etIntro.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etIntro.setGravity(Gravity.TOP);
        etIntro.setMinLines(6);
        etIntro.setHint("Tulis cerita pembuka kampanye...");
        in.addView(etIntro);
        introInfo = new TextView(this);
        introInfo.setTextSize(12);
        in.addView(introInfo);
        TextView hint = new TextView(this);
        hint.setTextSize(11);
        hint.setTextColor(0xFF666666);
        hint.setText("Game mengubah teks ke HURUF BESAR; hanya A-Z, 0-9, spasi, dan . , ! ? : - ' / ( ) yang tampil (lainnya jadi spasi). "
                + "Tanda & atau baris baru = pecah baris. Maks. " + CustomCampaign.WIDTH + " huruf per baris, "
                + CustomCampaign.PAGE_ROWS + " baris per layar; sisanya digulir.");
        in.addView(hint);
        TextView l2 = new TextView(this);
        l2.setText("Pratinjau layar game");
        l2.setTypeface(Typeface.DEFAULT_BOLD);
        l2.setPadding(0, dp(8), 0, dp(2));
        in.addView(l2);
        introPreview = new TextPreview(this);
        in.addView(introPreview);
        panelIntro.addView(in);
        root.addView(panelIntro, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- tab Daftar Misi
        panelMisi = new LinearLayout(this);
        panelMisi.setOrientation(LinearLayout.VERTICAL);
        list = new ListView(this);
        adapter = new MissionAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) { missionMenu(pos); }
        });
        panelMisi.addView(list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView empty = new TextView(this);
        empty.setText("Belum ada misi. Ketuk \"+ Misi\" untuk menambah (impor file map, ambil dari JAR, atau buat map baru).");
        empty.setPadding(dp(8), dp(16), dp(8), dp(16));
        list.setEmptyView(empty);
        panelMisi.addView(empty);
        root.addView(panelMisi, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- tombol bawah
        LinearLayout bottom = new LinearLayout(this);
        Button add = bottomButton("+ Misi", new View.OnClickListener() {
            public void onClick(View v) { addDialog(); }
        });
        Button proj = bottomButton("Proyek...", new View.OnClickListener() {
            public void onClick(View v) { projectMenu(); }
        });
        Button done = bottomButton("Selesai", new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        bottom.addView(add, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bottom.addView(proj, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bottom.addView(done, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bottom);

        TextView foot = new TextView(this);
        foot.setTextSize(11);
        foot.setTextColor(0xFF666666);
        foot.setText("Campaign disimpan di memori aplikasi selama aplikasi terbuka. Proyek... > Simpan proyek menyimpan campaign INI saja sebagai file; "
                + "simpan semua campaign sekaligus lewat daftar campaign. Tombol 6 di layar utama menulis semua campaign ke JAR.");
        root.addView(foot);

        setContentView(root);

        etIntro.setText(cc.intro);
        etIntro.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) {
                if (syncingIntro) return;
                cc.intro = e.toString();
                cc.dirty = true;
                updateIntroPreview();
            }
        });
        updateIntroPreview();
        showTab(lastTabMisi);
    }

    @Override
    protected void onResume() {
        super.onResume();
        cc = Session.campaign;
        if (cc == null) { finish(); return; }
        refresh();
    }

    private Button tabButton(String text, View.OnClickListener l) {
        Button t = new Button(this);
        t.setText(text);
        t.setAllCaps(false);
        t.setOnClickListener(l);
        return t;
    }

    private Button bottomButton(String text, View.OnClickListener l) {
        Button t = new Button(this);
        t.setText(text);
        t.setAllCaps(false);
        t.setOnClickListener(l);
        return t;
    }

    private void toast(final String m) {
        runOnUiThread(new Runnable() { public void run() { Toast.makeText(CampaignActivity.this, m, Toast.LENGTH_LONG).show(); } });
    }

    private void showTab(boolean misi) {
        lastTabMisi = misi;
        panelIntro.setVisibility(misi ? View.GONE : View.VISIBLE);
        panelMisi.setVisibility(misi ? View.VISIBLE : View.GONE);
        tabMisi.setBackgroundColor(misi ? 0xFF9FC5E8 : 0xFFCCCCCC);
        tabIntro.setBackgroundColor(misi ? 0xFFCCCCCC : 0xFF9FC5E8);
    }

    private void updateIntroPreview() {
        introPreview.showIntro(cc.intro);
        List<String> ln = CustomCampaign.screenLines(cc.intro);
        introInfo.setText(cc.intro.length() + " karakter, " + ln.size() + " baris layar, "
                + CustomCampaign.screenTops(ln.size(), CustomCampaign.PAGE_ROWS).size() + " layar");
    }

    /** Menyegarkan status, daftar kesalahan, daftar misi, dan isi tab Intro (setelah campaign diganti). */
    private void refresh() {
        CampaignSet cs = Session.set();
        head.setText(cs.size() > 1
                ? "Campaign " + (Session.campaignIdx + 1) + "/" + cs.size() + ": " + cs.shownName(Math.min(Session.campaignIdx, cs.size() - 1))
                : "Custom Campaign");
        if (!etIntro.getText().toString().equals(cc.intro)) {
            syncingIntro = true;
            etIntro.setText(cc.intro);
            syncingIntro = false;
        }
        updateIntroPreview();
        adapter.notifyDataSetChanged();

        int total = 0;
        for (CampaignMission m : cc.missions) if (m.hasMap()) total += m.mapLength();
        status.setText(cc.size() + "/" + CustomCampaign.MAX_MISSIONS + " misi  |  sumber: "
                + (cc.fromJar ? "JAR yang dibuka" : "proyek / baru") + "  |  total peta " + total + " B"
                + (cc.dirty ? "  |  * belum disimpan sebagai proyek" : ""));

        List<String> err = cc.errors();
        List<String> warn = cc.warnings();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < err.size() && i < 3; i++) sb.append("\u26a0 ").append(err.get(i)).append('\n');
        if (err.size() > 3) sb.append("\u26a0 +").append(err.size() - 3).append(" kesalahan lain\n");
        issues.setTextColor(err.isEmpty() ? 0xFF8A6D00 : 0xFFC62828);
        if (err.isEmpty()) {
            for (int i = 0; i < warn.size() && i < 2; i++) sb.append("\u2022 ").append(warn.get(i)).append('\n');
            if (warn.size() > 2) sb.append("\u2022 +").append(warn.size() - 2).append(" peringatan lain\n");
        }
        for (String w : cc.loadWarnings) sb.append("\u2022 ").append(w).append('\n');
        String s = sb.toString().trim();
        issues.setText(s);
        issues.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
    }

    // ------------------------------------------------------------------ daftar misi

    private final class MissionAdapter extends BaseAdapter {
        public int getCount() { return cc == null ? 0 : cc.size(); }
        public Object getItem(int i) { return cc.missions.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View old, ViewGroup parent) {
            CampaignMission m = cc.missions.get(i);
            LinearLayout row = new LinearLayout(CampaignActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(8), dp(8), dp(8), dp(8));
            TextView t1 = new TextView(CampaignActivity.this);
            t1.setTextSize(16);
            t1.setTypeface(Typeface.DEFAULT_BOLD);
            t1.setText("Misi " + (i + 1) + "  -  " + oneLine(m.title));
            row.addView(t1);
            TextView t2 = new TextView(CampaignActivity.this);
            t2.setTextSize(13);
            boolean bad = !m.hasMap() || m.mapTooBig() || !m.headerOk();
            t2.setTextColor(bad ? 0xFFC62828 : 0xFF444444);
            t2.setText("Peta: " + m.sizeLabel() + "  |  " + m.mapInfo());
            row.addView(t2);
            return row;
        }
    }

    private static String oneLine(String title) {
        List<String> l = CustomCampaign.titleLines(title);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            if (i > 0) sb.append(" / ");
            sb.append(l.get(i));
        }
        String s = sb.toString().trim();
        return s.length() == 0 ? "(tanpa judul)" : s;
    }

    private void missionMenu(final int pos) {
        if (pos < 0 || pos >= cc.size()) return;
        String[] items = {
                "Edit judul & briefing...",
                "Edit map di canvas",
                "Geser ke atas",
                "Geser ke bawah",
                "Duplikasi",
                "Ganti map...",
                "Hapus misi"
        };
        new AlertDialog.Builder(this)
                .setTitle("Misi " + (pos + 1) + ": " + oneLine(cc.missions.get(pos).title))
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: editText(pos); break;
                            case 1: editMap(pos); break;
                            case 2: moveMission(pos, -1); break;
                            case 3: moveMission(pos, 1); break;
                            case 4: duplicateMission(pos); break;
                            case 5: replaceMapDialog(pos); break;
                            case 6: confirmRemove(pos); break;
                        }
                    }
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void moveMission(int pos, int dir) {
        if (cc.move(pos, dir) < 0) {
            toast(dir < 0 ? "Misi ini sudah paling atas." : "Misi ini sudah paling bawah.");
            return;
        }
        refresh();
    }

    private void duplicateMission(int pos) {
        if (cc.duplicate(pos) < 0) {
            toast("Sudah " + CustomCampaign.MAX_MISSIONS + " misi, tidak bisa menduplikasi.");
            return;
        }
        refresh();
        toast("Misi " + (pos + 1) + " diduplikasi menjadi Misi " + (pos + 2) + ".");
    }

    private void confirmRemove(final int pos) {
        new AlertDialog.Builder(this)
                .setTitle("Hapus misi?")
                .setMessage("Misi " + (pos + 1) + " (" + oneLine(cc.missions.get(pos).title) + ") dihapus dari daftar. "
                        + "Misi di bawahnya naik satu nomor.")
                .setPositiveButton("Hapus", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        cc.remove(pos);
                        refresh();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ------------------------------------------------------------------ judul + briefing

    private void editText(final int pos) {
        final CampaignMission m = cc.missions.get(pos);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), 0);

        TextView l1 = new TextView(this);
        l1.setText("Judul misi (maks. " + CustomCampaign.TITLE_MAX_ROWS + " baris x " + CustomCampaign.WIDTH + " huruf)");
        l1.setTypeface(Typeface.DEFAULT_BOLD);
        form.addView(l1);
        final EditText etTitle = new EditText(this);
        etTitle.setInputType(InputType.TYPE_CLASS_TEXT);
        etTitle.setSingleLine(true);
        etTitle.setText(m.title);
        form.addView(etTitle);
        final TextView titleWarn = new TextView(this);
        titleWarn.setTextSize(12);
        titleWarn.setTextColor(0xFFC62828);
        form.addView(titleWarn);

        TextView l2 = new TextView(this);
        l2.setText("Briefing misi");
        l2.setTypeface(Typeface.DEFAULT_BOLD);
        l2.setPadding(0, dp(8), 0, 0);
        form.addView(l2);
        final EditText etBrief = new EditText(this);
        etBrief.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etBrief.setGravity(Gravity.TOP);
        etBrief.setMinLines(5);
        etBrief.setText(m.briefing);
        form.addView(etBrief);

        TextView hint = new TextView(this);
        hint.setTextSize(11);
        hint.setTextColor(0xFF666666);
        hint.setText("Teks jadi HURUF BESAR; simbol di luar A-Z 0-9 . , ! ? : - ' / ( ) jadi spasi. & atau baris baru = pecah baris. "
                + "Di kartu misi: judul + 1 baris kosong + sisa baris (6 - baris judul - 1) untuk briefing, digulir 3 baris per ketukan.");
        form.addView(hint);

        TextView l3 = new TextView(this);
        l3.setText("Pratinjau kartu misi");
        l3.setTypeface(Typeface.DEFAULT_BOLD);
        l3.setPadding(0, dp(8), 0, dp(2));
        form.addView(l3);
        final TextPreview pv = new TextPreview(this);
        form.addView(pv);

        final Runnable upd = new Runnable() {
            public void run() {
                String t = etTitle.getText().toString();
                pv.showCard(t, etBrief.getText().toString());
                titleWarn.setText(CustomCampaign.titleOverflow(t)
                        ? "Judul lebih dari " + CustomCampaign.TITLE_MAX_ROWS + " baris: baris ke-3 dst. dipotong game." : "");
            }
        };
        TextWatcher tw = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { upd.run(); }
        };
        etTitle.addTextChangedListener(tw);
        etBrief.addTextChangedListener(tw);
        upd.run();

        ScrollView sv = new ScrollView(this);
        sv.addView(form);
        new AlertDialog.Builder(this)
                .setTitle("Misi " + (pos + 1))
                .setView(sv)
                .setPositiveButton("Simpan", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String t = etTitle.getText().toString().replace('\n', ' ');
                        String bf = etBrief.getText().toString();
                        if (CustomCampaign.utfLength(bf) > 65535) {
                            toast("Briefing terlalu panjang (maks 65535 byte); tidak disimpan.");
                            return;
                        }
                        m.title = t;
                        m.briefing = bf;
                        cc.dirty = true;
                        refresh();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ------------------------------------------------------------------ peta di canvas

    private void editMap(int pos) {
        CampaignMission m = cc.missions.get(pos);
        if (!m.hasMap()) {
            toast("Misi ini belum punya peta; pilih peta dulu.");
            replaceMapDialog(pos);
            return;
        }
        AowMap map;
        try {
            map = m.parseMap();
        } catch (IOException ex) {
            toast("Peta tidak bisa dibuka: " + ex.getMessage());
            return;
        }
        // Satu peta tanpa JAR (seperti "Edit map langsung"); EditorActivity menulis byte peta kembali ke misi saat Simpan Misi / Done.
        Session.direct = JarProject.single("Misi " + (pos + 1), "cc/m" + (pos + 1), map);
        Intent i = new Intent(this, EditorActivity.class);
        i.putExtra("idx", 0);
        i.putExtra("direct", true);
        i.putExtra("cc", pos);
        startActivity(i);
    }

    // ------------------------------------------------------------------ tambah / ganti peta

    private void addDialog() {
        if (!cc.canAdd()) {
            toast("Sudah " + CustomCampaign.MAX_MISSIONS + " misi (batas game).");
            return;
        }
        pendingReplace = -1;
        mapSourceDialog("Tambah misi");
    }

    private void replaceMapDialog(int pos) {
        pendingReplace = pos;
        mapSourceDialog("Ganti map Misi " + (pos + 1));
    }

    private void mapSourceDialog(String title) {
        String[] items = {
                "Impor dari file map lokal (map / JAR)...",
                "Ambil dari map di JAR yang dibuka...",
                "Buat map baru (kosong)...",
                "Map bawaan game (dalam APK)..."
        };
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: pickLocalFile(); break;
                            case 1: pickFromOpenedJar(); break;
                            case 2: askBlank(); break;
                            case 3: pickBundled(); break;
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void pickLocalFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_MAP_FILE);
    }

    /** Menaruh peta ke daftar: misi baru (pendingReplace < 0) atau mengganti peta misi yang dipilih. */
    private void deliver(AowMap m, String suggestedTitle) {
        byte[] bytes;
        try {
            bytes = m.toBytes();
        } catch (RuntimeException ex) {
            toast("Gagal menyiapkan peta: " + ex);
            return;
        }
        deliverBytes(bytes, suggestedTitle);
    }

    private void deliverBytes(byte[] bytes, String suggestedTitle) {
        int len = bytes.length - 2;
        int at;
        if (pendingReplace >= 0 && pendingReplace < cc.size()) {
            cc.missions.get(pendingReplace).setMapFile(bytes);
            cc.dirty = true;
            at = pendingReplace;
        } else {
            if (!cc.canAdd()) { toast("Sudah " + CustomCampaign.MAX_MISSIONS + " misi."); return; }
            String t = cleanTitle(suggestedTitle);
            if (t.length() == 0) t = cc.defaultTitle();
            cc.add(t, "", bytes);
            at = cc.size() - 1;
        }
        pendingReplace = -1;
        refresh();
        showTab(true);
        if (len > CustomCampaign.MAX_MAP_LEN)
            toast("Misi " + (at + 1) + ": peta " + len + " B melebihi batas " + CustomCampaign.MAX_MAP_LEN
                    + " B. Kurangi isi peta lewat Edit map di canvas.");
        else
            toast("Misi " + (at + 1) + " ditambahkan/diganti (" + len + "/" + CustomCampaign.MAX_MAP_LEN + " B).");
    }

    /** Judul usulan dari nama map: huruf besar, maks. 2 baris layar (30 huruf). */
    private static String cleanTitle(String s) {
        if (s == null) return "";
        String t = CustomCampaign.sanitize(s).replace('\n', ' ').trim();
        if (t.length() > 30) t = t.substring(0, 30).trim();
        return t;
    }

    private void pickFromOpenedJar() {
        final JarProject p = Session.project;
        if (p == null) {
            toast("Belum ada JAR yang dibuka. Buka JAR lewat tombol 1 di layar utama.");
            return;
        }
        chooseFromJar(p, true);
    }

    /** Daftar map sebuah JAR; ketuk satu untuk dipakai. opened = JAR yang dibuka (bit blokir disamakan lewat tabel JAR itu). */
    private void chooseFromJar(final JarProject src, final boolean opened) {
        int n = src.maps.size();
        if (n == 0) { toast("JAR itu tidak berisi map."); return; }
        String[] names = new String[n];
        for (int i = 0; i < n; i++) {
            JarProject.Entry e = src.maps.get(i);
            names[i] = (e.campaign >= 0 ? "K" + (e.campaign + 1) : String.valueOf(e.slot + 1)) + ". " + e.name
                    + " (" + e.map.width + "x" + e.map.height + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("Pilih map")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        JarProject.Entry e = src.maps.get(which);
                        try {
                            // salinan persis seperti yang akan ditulis JarProject.write (bit blokir mengikuti tile)
                            AowMap c = e.map.deepCopy();
                            Passability pass = Session.passability(src);
                            if (pass != null) c.syncPassability(pass);
                            deliver(c, e.name);
                        } catch (RuntimeException ex) {
                            toast("Gagal mengambil map: " + ex);
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void pickBundled() {
        final List<JarProject.Entry> list = new ArrayList<JarProject.Entry>();
        try {
            byte[] idx = Session.bundled("maps/maps.idx");
            if (idx == null) throw new IOException("aset map bawaan tidak ada di APK");
            for (JarProject.Entry e : JarProject.readIndex(idx))
                if (e.id <= 15 && Session.bundled("maps/" + e.file) != null) list.add(e);
        } catch (IOException ex) {
            toast("Gagal membaca map bawaan: " + ex.getMessage());
            return;
        }
        if (list.isEmpty()) { toast("Tidak ada map bawaan di APK."); return; }
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) names[i] = list.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle("Map bawaan game")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        JarProject.Entry e = list.get(which);
                        try {
                            deliver(JarProject.parseMapFile(Session.bundled("maps/" + e.file)), e.name);
                        } catch (IOException ex) {
                            toast("Gagal membaca map: " + ex.getMessage());
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /** Map acuan untuk AowMap.blank (butuh teks briefing yang terbaca): dari JAR yang dibuka, kalau tidak map bawaan APK. */
    private AowMap findTemplate() {
        JarProject p = Session.project;
        if (p != null) for (JarProject.Entry e : p.maps) if (e.map.briefing() != null) return e.map;
        try {
            byte[] f = Session.bundled("maps/map1");
            if (f != null) {
                AowMap m = JarProject.parseMapFile(f);
                if (m.briefing() != null) return m;
            }
        } catch (IOException ex) { /* tidak ada acuan */ }
        return null;
    }

    private void askBlank() {
        int pad = dp(16);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad, pad / 2, pad, 0);

        final EditText etW = new EditText(this);
        etW.setHint("Lebar (sel)");
        etW.setText("40");
        etW.setInputType(InputType.TYPE_CLASS_NUMBER);
        form.addView(etW);
        final EditText etH = new EditText(this);
        etH.setHint("Tinggi (sel)");
        etH.setText("40");
        etH.setInputType(InputType.TYPE_CLASS_NUMBER);
        form.addView(etH);
        final Spinner spTs = new Spinner(this);
        spTs.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Tileset 0", "Tileset 1"}));
        form.addView(spTs);
        TextView hint = new TextView(this);
        hint.setText("Ukuran " + AowMap.MIN_NEW_SIDE + "-" + AowMap.MAX_NEW_SIDE + " sel. Peta kosong; isi bangunan, objek, dan skrip lewat Edit map di canvas.");
        hint.setPadding(0, pad / 2, 0, 0);
        form.addView(hint);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Buat map baru")
                .setView(form)
                .setPositiveButton("Buat", null)
                .setNegativeButton("Batal", null)
                .create();
        dlg.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        int w, h;
                        try {
                            w = Integer.parseInt(etW.getText().toString().trim());
                            h = Integer.parseInt(etH.getText().toString().trim());
                        } catch (NumberFormatException ex) {
                            toast("Lebar dan tinggi harus angka");
                            return;
                        }
                        if (w < AowMap.MIN_NEW_SIDE || w > AowMap.MAX_NEW_SIDE || h < AowMap.MIN_NEW_SIDE || h > AowMap.MAX_NEW_SIDE) {
                            toast("Ukuran harus " + AowMap.MIN_NEW_SIDE + "-" + AowMap.MAX_NEW_SIDE + " sel");
                            return;
                        }
                        AowMap template = findTemplate();
                        if (template == null) {
                            toast("Tidak ada map acuan untuk peta kosong (buka JAR atau pakai map bawaan).");
                            return;
                        }
                        try {
                            AowMap m = AowMap.blank(w, h, spTs.getSelectedItemPosition(), template);
                            dlg.dismiss();
                            deliver(m, null);
                        } catch (Exception ex) {
                            toast(String.valueOf(ex.getMessage()));
                        }
                    }
                });
            }
        });
        dlg.show();
    }

    // ------------------------------------------------------------------ proyek lokal

    private void projectMenu() {
        String[] items = {
                "Simpan proyek (.aowcc)...",
                "Muat proyek / JAR (.aowcc, .zip, .jar)...",
                "Muat ulang dari JAR yang dibuka",
                "Campaign baru (kosongkan)"
        };
        new AlertDialog.Builder(this)
                .setTitle("Proyek Custom Campaign")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: saveProject(); break;
                            case 1: loadProject(); break;
                            case 2: reloadFromJar(); break;
                            case 3: newCampaign(); break;
                        }
                    }
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void saveProject() {
        if (cc.size() == 0) { toast("Belum ada misi untuk disimpan."); return; }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        i.putExtra(Intent.EXTRA_TITLE, "campaign.aowcc");
        startActivityForResult(i, REQ_PROJ_SAVE);
    }

    private void loadProject() {
        confirmReplace(new Runnable() {
            public void run() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, REQ_PROJ_LOAD);
            }
        });
    }

    private void reloadFromJar() {
        final JarProject p = Session.project;
        if (p == null) { toast("Belum ada JAR yang dibuka."); return; }
        final String[] err = new String[1];
        final CampaignSet found = CampaignSet.fromJar(p, err);
        if (found == null) {
            toast(err[0] != null ? "Campaign di JAR rusak: " + err[0] : "JAR yang dibuka tidak punya Custom Campaign (cc/c).");
            return;
        }
        if (Session.campaignIdx >= found.size()) {
            toast("JAR hanya berisi " + found.size() + " campaign; campaign " + (Session.campaignIdx + 1) + " tidak ada di sana.");
            return;
        }
        final CustomCampaign fresh = found.items.get(Session.campaignIdx).cc;
        confirmReplace(new Runnable() {
            public void run() { install(fresh); }
        });
    }

    private void newCampaign() {
        confirmReplace(new Runnable() {
            public void run() { install(new CustomCampaign()); }
        });
    }

    /** Menanyakan dulu bila campaign yang ada berisi pekerjaan yang belum disimpan sebagai proyek. */
    private void confirmReplace(final Runnable go) {
        if (!cc.dirty || cc.size() == 0) { go.run(); return; }
        new AlertDialog.Builder(this)
                .setTitle("Ganti campaign?")
                .setMessage("Campaign yang sekarang punya perubahan yang belum disimpan sebagai proyek. Perubahan itu akan hilang.")
                .setPositiveButton("Ganti", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { go.run(); }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void install(CustomCampaign fresh) {
        Session.replaceCurrent(fresh);
        cc = Session.campaign;
        refresh();
        if (!fresh.loadWarnings.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String w : fresh.loadWarnings) sb.append("\u2022 ").append(w).append('\n');
            new AlertDialog.Builder(this)
                    .setTitle("Campaign dimuat dengan peringatan")
                    .setMessage(sb.toString().trim())
                    .setPositiveButton("OK", null)
                    .show();
        } else {
            toast(fresh.size() == 0 ? "Campaign baru." : "Campaign dimuat: " + fresh.size() + " misi.");
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toByteArray();
    }

    private byte[] readAsset(String name) throws IOException {
        return readAll(getAssets().open(name));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) { if (req == REQ_MAP_FILE) pendingReplace = -1; return; }
        final Uri uri = data.getData();
        if (req == REQ_MAP_FILE) {
            new Thread(new Runnable() {
                public void run() {
                    try {
                        final byte[] bytes = readAll(getContentResolver().openInputStream(uri));
                        if (bytes.length > 4 && bytes[0] == 'P' && bytes[1] == 'K') {
                            final JarProject src = new JarProject(new ByteArrayInputStream(bytes), readAsset("Maps.class"));
                            runOnUiThread(new Runnable() { public void run() { chooseFromJar(src, false); } });
                        } else {
                            final AowMap m = JarProject.parseMapFile(bytes);
                            final String name = baseName(uri);
                            runOnUiThread(new Runnable() { public void run() { deliverBytes(m.toBytes(), name); } });
                        }
                    } catch (Exception ex) {
                        pendingReplace = -1;
                        toast("Gagal impor: " + ex.getMessage());
                    }
                }
            }).start();
        } else if (req == REQ_PROJ_SAVE) {
            new Thread(new Runnable() {
                public void run() {
                    String msg;
                    try {
                        OutputStream out = getContentResolver().openOutputStream(uri);
                        cc.writeProject(out);
                        out.close();
                        msg = "Proyek tersimpan (" + cc.size() + " misi).";
                    } catch (Exception ex) {
                        msg = "Gagal menyimpan proyek: " + ex.getMessage();
                    }
                    toast(msg);
                    runOnUiThread(new Runnable() { public void run() { refresh(); } });
                }
            }).start();
        } else if (req == REQ_PROJ_LOAD) {
            new Thread(new Runnable() {
                public void run() {
                    try {
                        CampaignSet loaded = CampaignSet.readZip(readAll(getContentResolver().openInputStream(uri)));
                        final CustomCampaign fresh = loaded.items.get(0).cc;
                        if (loaded.size() > 1)
                            fresh.loadWarnings.add("Berkas ini berisi " + loaded.size() + " campaign; hanya campaign pertama yang dimuat ke sini. "
                                    + "Untuk memuat semuanya pakai Proyek... di daftar campaign.");
                        runOnUiThread(new Runnable() { public void run() { install(fresh); } });
                    } catch (Exception ex) {
                        toast("Gagal memuat proyek: " + ex.getMessage());
                    }
                }
            }).start();
        }
    }

    private static String baseName(Uri uri) {
        String n = uri.getLastPathSegment();
        if (n == null) return null;
        int s = Math.max(n.lastIndexOf('/'), n.lastIndexOf(':'));
        if (s >= 0) n = n.substring(s + 1);
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        return n.replace('_', ' ');
    }
}
