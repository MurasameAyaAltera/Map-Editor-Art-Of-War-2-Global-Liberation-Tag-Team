package com.aowmaps;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

import aowtool.CampaignSet;
import aowtool.CustomCampaign;
import aowtool.JarProject;

/**
 * Daftar Custom Campaign (Editor Stage 5): kelola 1..8 campaign sekaligus. Urutan di sini = urutan di layar daftar game.
 * Ketuk campaign untuk membuka layar edit misi ({@link CampaignActivity}); data ada di {@link Session#campaigns}.
 */
public class CampaignListActivity extends Activity {
    private static final int REQ_SAVE_ALL = 31, REQ_LOAD_ALL = 32, REQ_ADD_FILE = 33, REQ_SAVE_ONE = 34;

    private TextView status, issues;
    private ListView list;
    private SetAdapter adapter;
    /** Campaign yang akan diekspor sebagai .aowcc tunggal (menunggu hasil pemilih berkas). */
    private int exportIdx = -1;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Session.init(this);
        Session.set();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), 0, dp(12), dp(8));
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets insets) {
                v.setPadding(dp(12), insets.getSystemWindowInsetTop(), dp(12), dp(8));
                return insets;
            }
        });

        TextView head = new TextView(this);
        head.setText("Daftar Custom Campaign");
        head.setTextSize(18);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(head);

        status = new TextView(this);
        status.setTextSize(12);
        root.addView(status);

        issues = new TextView(this);
        issues.setTextSize(12);
        root.addView(issues);

        list = new ListView(this);
        adapter = new SetAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) { openCampaign(pos); }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) { campaignMenu(pos); return true; }
        });
        root.addView(list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView empty = new TextView(this);
        empty.setText("Belum ada campaign. Ketuk \"+ Campaign\" untuk membuat atau mengimpor.");
        empty.setPadding(dp(8), dp(16), dp(8), dp(16));
        list.setEmptyView(empty);
        root.addView(empty);

        LinearLayout bottom = new LinearLayout(this);
        bottom.addView(button("+ Campaign", new View.OnClickListener() {
            public void onClick(View v) { addDialog(); }
        }), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bottom.addView(button("Proyek...", new View.OnClickListener() {
            public void onClick(View v) { projectMenu(); }
        }), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bottom.addView(button("Selesai", new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        }), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bottom);

        TextView foot = new TextView(this);
        foot.setTextSize(11);
        foot.setTextColor(0xFF666666);
        foot.setText("Ketuk = edit campaign. Tahan lama = menu (ganti nama, geser, duplikasi, ekspor, hapus). "
                + "Urutan di sini = urutan di layar daftar game. Progres pemain disimpan per NOMOR URUT: menggeser atau menghapus campaign "
                + "yang sudah dimainkan membuat progresnya pindah ke campaign lain. Nama tampil di game huruf besar, maks. "
                + CampaignSet.NAME_MAX + " huruf. Satu campaign saja = layar daftar dilewati game. "
                + "Tombol 6 di layar utama menulis SEMUA campaign ke JAR.");
        root.addView(foot);

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private Button button(String text, View.OnClickListener l) {
        Button t = new Button(this);
        t.setText(text);
        t.setAllCaps(false);
        t.setOnClickListener(l);
        return t;
    }

    private void toast(final String m) {
        runOnUiThread(new Runnable() { public void run() { Toast.makeText(CampaignListActivity.this, m, Toast.LENGTH_LONG).show(); } });
    }

    private void refresh() {
        CampaignSet cs = Session.set();
        Session.select(Session.campaignIdx);   // daftar bisa berubah (geser / hapus): jaga Session.campaign tetap valid
        adapter.notifyDataSetChanged();
        int total = 0;
        for (CampaignSet.Entry e : cs.items)
            for (aowtool.CampaignMission m : e.cc.missions) if (m.hasMap()) total += m.mapLength();
        status.setText(cs.size() + "/" + CampaignSet.MAX + " campaign  |  " + cs.totalMissions() + " misi  |  total peta " + total + " B"
                + (cs.fromJar ? "  |  sumber: JAR yang dibuka" : "")
                + (cs.anyDirty() ? "  |  * belum disimpan sebagai proyek" : ""));

        List<String> err = cs.errors();
        List<String> warn = cs.warnings();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < err.size() && i < 3; i++) sb.append("⚠ ").append(err.get(i)).append('\n');
        if (err.size() > 3) sb.append("⚠ +").append(err.size() - 3).append(" kesalahan lain\n");
        issues.setTextColor(err.isEmpty() ? 0xFF8A6D00 : 0xFFC62828);
        if (err.isEmpty()) {
            for (int i = 0; i < warn.size() && i < 2; i++) sb.append("• ").append(warn.get(i)).append('\n');
            if (warn.size() > 2) sb.append("• +").append(warn.size() - 2).append(" peringatan lain\n");
        }
        for (String w : cs.loadWarnings) sb.append("• ").append(w).append('\n');
        String s = sb.toString().trim();
        issues.setText(s);
        issues.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
    }

    // ------------------------------------------------------------------ daftar

    private final class SetAdapter extends BaseAdapter {
        public int getCount() { return Session.set().size(); }
        public Object getItem(int i) { return Session.set().items.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View old, ViewGroup parent) {
            CampaignSet cs = Session.set();
            CampaignSet.Entry e = cs.items.get(i);
            LinearLayout row = new LinearLayout(CampaignListActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(8), dp(8), dp(8), dp(8));
            TextView t1 = new TextView(CampaignListActivity.this);
            t1.setTextSize(16);
            t1.setTypeface(Typeface.DEFAULT_BOLD);
            t1.setText((i + 1) + ".  " + cs.shownName(i));
            row.addView(t1);
            TextView t2 = new TextView(CampaignListActivity.this);
            t2.setTextSize(13);
            List<String> err = e.cc.errors();
            t2.setTextColor(err.isEmpty() ? 0xFF444444 : 0xFFC62828);
            int bytes = 0;
            for (aowtool.CampaignMission m : e.cc.missions) if (m.hasMap()) bytes += m.mapLength();
            t2.setText(e.cc.size() + " misi  |  peta " + bytes + " B"
                    + (err.isEmpty() ? "" : "  |  ⚠ " + err.get(0))
                    + (e.cc.dirty ? "  |  *" : ""));
            row.addView(t2);
            TextView t3 = new TextView(CampaignListActivity.this);
            t3.setTextSize(12);
            t3.setTextColor(0xFF666666);
            t3.setText("Progres game: " + (i == 0 ? "aow2cc" : "aow2cc" + (i + 1)) + "  |  resource " + CampaignSet.metaName(i + 1));
            row.addView(t3);
            return row;
        }
    }

    private void openCampaign(int pos) {
        if (pos < 0 || pos >= Session.set().size()) return;
        Session.select(pos);
        startActivity(new Intent(this, CampaignActivity.class));
    }

    private void campaignMenu(final int pos) {
        final CampaignSet cs = Session.set();
        if (pos < 0 || pos >= cs.size()) return;
        String[] items = {
                "Edit campaign (intro + misi)",
                "Ganti nama...",
                "Geser ke atas",
                "Geser ke bawah",
                "Duplikasi",
                "Ekspor campaign ini (.aowcc)...",
                "Hapus campaign"
        };
        new AlertDialog.Builder(this)
                .setTitle((pos + 1) + ". " + cs.shownName(pos))
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: openCampaign(pos); break;
                            case 1: renameDialog(pos); break;
                            case 2: move(pos, -1); break;
                            case 3: move(pos, 1); break;
                            case 4: duplicate(pos); break;
                            case 5: exportOne(pos); break;
                            case 6: confirmRemove(pos); break;
                        }
                    }
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void move(int pos, int dir) {
        final CampaignSet cs = Session.set();
        int to = pos + dir;
        if (to < 0 || to >= cs.size()) {
            toast(dir < 0 ? "Campaign ini sudah paling atas." : "Campaign ini sudah paling bawah.");
            return;
        }
        // layar misi memegang campaign yang dipilih, jadi pilihan ikut berpindah bersama campaign-nya
        cs.move(pos, dir);
        refresh();
        toast("Dipindah ke nomor " + (to + 1) + ". Ingat: progres pemain terikat pada nomor urut.");
    }

    private void duplicate(int pos) {
        CampaignSet cs = Session.set();
        if (cs.duplicate(pos) < 0) {
            toast("Sudah " + CampaignSet.MAX + " campaign, tidak bisa menduplikasi.");
            return;
        }
        refresh();
        toast("Campaign " + (pos + 1) + " diduplikasi menjadi campaign " + (pos + 2) + ".");
    }

    private void confirmRemove(final int pos) {
        final CampaignSet cs = Session.set();
        new AlertDialog.Builder(this)
                .setTitle("Hapus campaign?")
                .setMessage("Campaign " + (pos + 1) + " (" + cs.shownName(pos) + ", " + cs.items.get(pos).cc.size() + " misi) dihapus dari daftar. "
                        + "Campaign di bawahnya naik satu nomor (progres pemain ikut bergeser). Belum menyentuh JAR sampai kamu menyimpan JAR.")
                .setPositiveButton("Hapus", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        cs.remove(pos);
                        Session.select(Session.campaignIdx);
                        refresh();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void renameDialog(final int pos) {
        final CampaignSet cs = Session.set();
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setSingleLine(true);
        et.setText(cs.items.get(pos).name);
        et.setSelection(et.getText().length());
        final TextView hint = new TextView(this);
        hint.setTextSize(12);
        hint.setPadding(0, dp(6), 0, 0);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), 0);
        form.addView(et);
        form.addView(hint);
        final Runnable upd = new Runnable() {
            public void run() {
                hint.setText("Tampil di game: " + CampaignSet.cleanName(et.getText().toString(), pos)
                        + "  (huruf besar, A-Z 0-9 spasi . , ! ? : - ' / ( ), maks. " + CampaignSet.NAME_MAX + " huruf)");
            }
        };
        et.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable e) { upd.run(); }
        });
        upd.run();
        new AlertDialog.Builder(this)
                .setTitle("Nama campaign " + (pos + 1))
                .setView(form)
                .setPositiveButton("Simpan", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        cs.rename(pos, et.getText().toString().replace('\n', ' '));
                        refresh();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ------------------------------------------------------------------ tambah campaign

    private void addDialog() {
        if (!Session.set().canAdd()) {
            toast("Sudah " + CampaignSet.MAX + " campaign (batas game).");
            return;
        }
        String[] items = {
                "Campaign baru (kosong)",
                "Impor dari berkas (.aowcc, .zip, .jar)...",
                "Ambil dari JAR yang dibuka..."
        };
        new AlertDialog.Builder(this)
                .setTitle("Tambah campaign")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: addEmpty(); break;
                            case 1: pickFile(REQ_ADD_FILE); break;
                            case 2: addFromOpenedJar(); break;
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void addEmpty() {
        CampaignSet cs = Session.set();
        CustomCampaign cc = new CustomCampaign();
        cc.dirty = true;
        cs.add("CAMPAIGN " + (cs.size() + 1), cc);
        refresh();
        toast("Campaign " + cs.size() + " dibuat. Ketuk untuk menambah misi, tahan lama untuk ganti nama.");
    }

    private void addFromOpenedJar() {
        JarProject p = Session.project;
        if (p == null) { toast("Belum ada JAR yang dibuka. Buka JAR lewat tombol 1 di layar utama."); return; }
        String[] err = new String[1];
        CampaignSet found = CampaignSet.fromJar(p, err);
        if (found == null) {
            toast(err[0] != null ? "Campaign di JAR rusak: " + err[0] : "JAR yang dibuka tidak punya Custom Campaign.");
            return;
        }
        chooseFrom(found, "Ambil dari JAR");
    }

    /** Pilih satu atau semua campaign dari kumpulan lain untuk ditambahkan ke daftar. */
    private void chooseFrom(final CampaignSet src, String title) {
        if (src.size() == 1) { appendCampaigns(src, new int[]{0}); return; }
        String[] names = new String[src.size() + 1];
        for (int i = 0; i < src.size(); i++)
            names[i] = (i + 1) + ". " + src.shownName(i) + " (" + src.items.get(i).cc.size() + " misi)";
        names[src.size()] = "Semua (" + src.size() + " campaign)";
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == src.size()) {
                            int[] all = new int[src.size()];
                            for (int i = 0; i < all.length; i++) all[i] = i;
                            appendCampaigns(src, all);
                        } else {
                            appendCampaigns(src, new int[]{which});
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void appendCampaigns(CampaignSet src, int[] picks) {
        CampaignSet cs = Session.set();
        int added = 0;
        for (int k = 0; k < picks.length; k++) {
            if (!cs.canAdd()) break;
            CampaignSet.Entry e = src.items.get(picks[k]);
            cs.add(src.items.get(picks[k]).name.length() > 0 ? e.name : "CAMPAIGN " + (cs.size() + 1), e.cc);
            e.cc.fromJar = false;
            e.cc.dirty = true;
            added++;
        }
        refresh();
        if (added < picks.length) toast("Hanya " + added + " campaign ditambahkan (batas " + CampaignSet.MAX + ").");
        else toast(added + " campaign ditambahkan.");
    }

    // ------------------------------------------------------------------ proyek

    private void projectMenu() {
        String[] items = {
                "Simpan semua campaign (.aowcc)...",
                "Muat semua campaign (ganti daftar)...",
                "Muat ulang semua dari JAR yang dibuka"
        };
        new AlertDialog.Builder(this)
                .setTitle("Proyek multi campaign")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: saveAll(); break;
                            case 1: loadAll(); break;
                            case 2: reloadAllFromJar(); break;
                        }
                    }
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void saveAll() {
        CampaignSet cs = Session.set();
        if (cs.size() == 0) { toast("Belum ada campaign untuk disimpan."); return; }
        for (CampaignSet.Entry e : cs.items)
            if (e.cc.size() == 0) { toast("Ada campaign tanpa misi (hapus atau isi dulu); proyek butuh minimal 1 misi per campaign."); return; }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        i.putExtra(Intent.EXTRA_TITLE, "campaigns.aowcc");
        startActivityForResult(i, REQ_SAVE_ALL);
    }

    private void exportOne(int pos) {
        CampaignSet cs = Session.set();
        if (cs.items.get(pos).cc.size() == 0) { toast("Campaign ini belum punya misi."); return; }
        exportIdx = pos;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        i.putExtra(Intent.EXTRA_TITLE, "campaign" + (pos + 1) + ".aowcc");
        startActivityForResult(i, REQ_SAVE_ONE);
    }

    private void loadAll() {
        Runnable go = new Runnable() {
            public void run() { pickFile(REQ_LOAD_ALL); }
        };
        confirmReplace(go);
    }

    private void reloadAllFromJar() {
        final JarProject p = Session.project;
        if (p == null) { toast("Belum ada JAR yang dibuka."); return; }
        final String[] err = new String[1];
        final CampaignSet found = CampaignSet.fromJar(p, err);
        if (found == null) {
            toast(err[0] != null ? "Campaign di JAR rusak: " + err[0] : "JAR yang dibuka tidak punya Custom Campaign.");
            return;
        }
        confirmReplace(new Runnable() {
            public void run() { install(found); }
        });
    }

    private void confirmReplace(final Runnable go) {
        CampaignSet cs = Session.set();
        if (!cs.anyDirty() || cs.totalMissions() == 0) { go.run(); return; }
        new AlertDialog.Builder(this)
                .setTitle("Ganti semua campaign?")
                .setMessage("Daftar campaign yang sekarang punya perubahan yang belum disimpan sebagai proyek. Perubahan itu akan hilang.")
                .setPositiveButton("Ganti", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { go.run(); }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void install(CampaignSet fresh) {
        Session.setCampaigns(fresh);
        refresh();
        if (!fresh.loadWarnings.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String w : fresh.loadWarnings) sb.append("• ").append(w).append('\n');
            new AlertDialog.Builder(this)
                    .setTitle("Dimuat dengan peringatan")
                    .setMessage(sb.toString().trim())
                    .setPositiveButton("OK", null)
                    .show();
        } else {
            toast("Dimuat: " + fresh.size() + " campaign, " + fresh.totalMissions() + " misi.");
        }
    }

    private void pickFile(int req) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, req);
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toByteArray();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (req == REQ_SAVE_ALL) {
            new Thread(new Runnable() {
                public void run() {
                    String msg;
                    try {
                        CampaignSet cs = Session.set();
                        // tulis ke memori dulu supaya berkas tujuan tidak setengah jadi bila gagal
                        ByteArrayOutputStream bo = new ByteArrayOutputStream();
                        cs.writeProject(bo);
                        OutputStream out = getContentResolver().openOutputStream(uri);
                        out.write(bo.toByteArray());
                        out.close();
                        msg = "Proyek tersimpan (" + cs.size() + " campaign, " + cs.totalMissions() + " misi).";
                    } catch (Exception ex) {
                        msg = "Gagal menyimpan proyek: " + ex.getMessage();
                    }
                    toast(msg);
                    runOnUiThread(new Runnable() { public void run() { refresh(); } });
                }
            }).start();
        } else if (req == REQ_SAVE_ONE) {
            final int pos = exportIdx;
            new Thread(new Runnable() {
                public void run() {
                    String msg;
                    try {
                        CampaignSet cs = Session.set();
                        if (pos < 0 || pos >= cs.size()) throw new IOException("campaign sudah tidak ada");
                        CustomCampaign cc = cs.items.get(pos).cc;
                        ByteArrayOutputStream bo = new ByteArrayOutputStream();
                        cc.writeProject(bo);   // format satu campaign (cc/c + cc/m..): cocok untuk tools/mkmulti.py dan editor lama
                        OutputStream out = getContentResolver().openOutputStream(uri);
                        out.write(bo.toByteArray());
                        out.close();
                        msg = "Campaign " + (pos + 1) + " diekspor (" + cc.size() + " misi).";
                    } catch (Exception ex) {
                        msg = "Gagal mengekspor: " + ex.getMessage();
                    }
                    toast(msg);
                    runOnUiThread(new Runnable() { public void run() { refresh(); } });
                }
            }).start();
        } else if (req == REQ_LOAD_ALL || req == REQ_ADD_FILE) {
            final boolean replaceAll = req == REQ_LOAD_ALL;
            new Thread(new Runnable() {
                public void run() {
                    try {
                        final CampaignSet loaded = CampaignSet.readZip(readAll(getContentResolver().openInputStream(uri)));
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (replaceAll) install(loaded);
                                else chooseFrom(loaded, "Impor campaign");
                            }
                        });
                    } catch (Exception ex) {
                        toast("Gagal memuat: " + ex.getMessage());
                    }
                }
            }).start();
        }
    }
}
