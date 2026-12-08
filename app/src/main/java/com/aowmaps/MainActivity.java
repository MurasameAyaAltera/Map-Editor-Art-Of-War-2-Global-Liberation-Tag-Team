package com.aowmaps;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

import aowtool.AowMap;
import aowtool.CampaignSet;
import aowtool.CustomCampaign;
import aowtool.CustomCampaignPatcher;
import aowtool.JarProject;

public class MainActivity extends Activity {
    private static final int REQ_OPEN = 1, REQ_SAVE = 2, REQ_IMPORT = 3, REQ_DIRECT = 4;

    private TextView status;
    private ArrayAdapter<String> adapter;
    private Button btnNew, btnSave, btnImport, btnCampaign;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Session.init(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), 0, dp(12), dp(12));

        status = new TextView(this);
        status.setTextSize(15);
        status.setText("Pilih file Art Of War 2 - Global Liberation.jar atau ketuk Edit map langsung (tanpa JAR).");
        root.addView(status);

        Button open = new Button(this);
        open.setText("1. Buka JAR");
        open.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, REQ_OPEN);
            }
        });
        root.addView(open);

        Button direct = new Button(this);
        direct.setText("2. Edit map langsung (tanpa JAR)");
        direct.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { directDialog(); }
        });
        root.addView(direct);

        btnCampaign = new Button(this);
        btnCampaign.setText("3. Custom Campaign (daftar campaign)");
        btnCampaign.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(MainActivity.this, CampaignListActivity.class)); }
        });
        root.addView(btnCampaign);

        ListView list = new ListView(this);
        adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                Intent i = new Intent(MainActivity.this, EditorActivity.class);
                i.putExtra("idx", pos);
                startActivity(i);
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                confirmDelete(pos);
                return true;
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        btnNew = new Button(this);
        btnNew.setText("4. Map baru (buat dari awal / salin)");
        btnNew.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { newMap(); }
        });
        root.addView(btnNew);

        btnImport = new Button(this);
        btnImport.setText("5. Import map (file map / JAR)");
        btnImport.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, REQ_IMPORT);
            }
        });
        root.addView(btnImport);

        btnSave = new Button(this);
        btnSave.setText("6. Simpan JAR hasil edit");
        btnSave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!campaignReadyToSave()) return;   // Custom Campaign tidak valid: batalkan sebelum berkas dibuat
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/java-archive");
                i.putExtra(Intent.EXTRA_TITLE, "AoW2_GL_modded.jar");
                startActivityForResult(i, REQ_SAVE);
            }
        });
        root.addView(btnSave);

        setContentView(root);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        adapter.clear();
        JarProject p = Session.project;
        boolean ok = p != null;
        btnNew.setEnabled(ok);
        btnImport.setEnabled(ok);
        btnSave.setEnabled(ok);
        if (!ok) return;
        for (JarProject.Entry e : p.maps) {
            String s = e.campaign >= 0 ? "K" + (e.campaign + 1) + ". " + e.name + "  (" + e.map.width + "x" + e.map.height + ")  [kampanye]"
                    : (e.slot + 1) + ". " + e.name + "  (" + e.map.width + "x" + e.map.height + ")";
            if (p.canRemove(e)) s += "  [baru]";
            adapter.add(s);
        }
        CampaignSet cs = Session.campaigns;
        int nm = cs == null ? 0 : cs.totalMissions();
        status.setText(p.maps.size() + " map. Ketuk untuk mengedit, tahan lama untuk menghapus map baru."
                + (nm > 0 ? "\nCustom Campaign: " + cs.size() + " campaign, " + nm + " misi" + (cs.fromJar ? " (dari JAR)" : "") : ""));
    }

    private String sanitize(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length() && sb.length() < 24; i++) {
            char c = s.charAt(i);
            sb.append(c >= 32 && c < 127 ? c : '?');
        }
        String r = sb.toString().trim();
        return r.length() == 0 ? "New Map" : r;
    }

    /** Menu 3: choose between a blank map of a chosen size and a copy of an existing map. */
    private void newMap() {
        final JarProject p = Session.project;
        if (p == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Map baru")
                .setItems(new String[]{"Buat dari awal...", "Salin dari map..."}, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) askBlank(); else copyFromMap();
                    }
                })
                .show();
    }

    private void copyFromMap() {
        final JarProject p = Session.project;
        if (p == null) return;
        String[] names = new String[p.maps.size()];
        for (int i = 0; i < names.length; i++) {
            JarProject.Entry e = p.maps.get(i);
            names[i] = e.name + " (" + e.map.width + "x" + e.map.height + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("Salin dari map...")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { askName(which); }
                })
                .show();
    }

    /** Dialog for a new empty map: name, width, height and tileset. Stays open while the input is refused. */
    private void askBlank() {
        final JarProject p = Session.project;
        if (p == null) return;
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad, pad / 2, pad, 0);

        final EditText etName = new EditText(this);
        etName.setHint("Nama map");
        etName.setText("New Map");
        form.addView(etName);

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
        hint.setText("Ukuran " + AowMap.MIN_NEW_SIDE + "-" + AowMap.MAX_NEW_SIDE + " sel. Semua sel berisi tile 0 dan bisa dilewati. "
                + "Bangunan, unit, zona AI, dan skrip belum ada; tambahkan lewat editor.");
        hint.setPadding(0, pad / 2, 0, 0);
        form.addView(hint);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Buat map dari awal")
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
                            Toast.makeText(MainActivity.this, "Lebar dan tinggi harus angka", Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (w < AowMap.MIN_NEW_SIDE || w > AowMap.MAX_NEW_SIDE || h < AowMap.MIN_NEW_SIDE || h > AowMap.MAX_NEW_SIDE) {
                            Toast.makeText(MainActivity.this, "Ukuran harus " + AowMap.MIN_NEW_SIDE + "-" + AowMap.MAX_NEW_SIDE + " sel",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        AowMap template = null;
                        for (JarProject.Entry e : p.maps) {
                            if (e.map.briefing() != null) { template = e.map; break; }
                        }
                        try {
                            AowMap m = AowMap.blank(w, h, spTs.getSelectedItemPosition(), template);
                            JarProject.Entry e = p.add(sanitize(etName.getText().toString()), m);
                            refresh();
                            dlg.dismiss();
                            Intent i = new Intent(MainActivity.this, EditorActivity.class);
                            i.putExtra("idx", p.maps.indexOf(e));
                            startActivity(i);
                        } catch (Exception ex) {
                            Toast.makeText(MainActivity.this, ex.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        });
        dlg.show();
    }

    private void askName(final int template) {
        final JarProject p = Session.project;
        final EditText et = new EditText(this);
        et.setText("My Map");
        new AlertDialog.Builder(this)
                .setTitle("Nama map baru")
                .setView(et)
                .setPositiveButton("Buat", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try {
                            JarProject.Entry e = p.add(sanitize(et.getText().toString()), p.maps.get(template).map.copy());
                            refresh();
                            Intent i = new Intent(MainActivity.this, EditorActivity.class);
                            i.putExtra("idx", p.maps.indexOf(e));
                            startActivity(i);
                        } catch (Exception ex) {
                            Toast.makeText(MainActivity.this, ex.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void confirmDelete(final int pos) {
        final JarProject p = Session.project;
        if (p == null || pos < 0 || pos >= p.maps.size()) return;
        final JarProject.Entry e = p.maps.get(pos);
        if (!p.canRemove(e)) {
            Toast.makeText(this, "Map bawaan tidak bisa dihapus.", Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Hapus map?")
                .setMessage((e.slot + 1) + ". " + e.name + "\n\nMap dihapus dari JAR saat Simpan. Map yang sudah pernah terpasang di game "
                        + "tetap ada di penyimpanan game sampai data game dihapus; slotnya dipakai lagi oleh map baru berikutnya.")
                .setPositiveButton("Hapus", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try {
                            p.remove(e);
                            refresh();
                        } catch (Exception ex) {
                            Toast.makeText(MainActivity.this, ex.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toByteArray();
    }

    private void toast(final String m) {
        runOnUiThread(new Runnable() { public void run() { Toast.makeText(MainActivity.this, m, Toast.LENGTH_LONG).show(); } });
    }

    /** Default map name from a file's name: no folder, no extension, printable ASCII. */
    private String nameFromUri(Uri uri) {
        String n = uri.getLastPathSegment();
        if (n == null) return "Imported Map";
        int s = Math.max(n.lastIndexOf('/'), n.lastIndexOf(':'));
        if (s >= 0) n = n.substring(s + 1);
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        return sanitize(n.replace('_', ' '));
    }

    private void importFile(final Uri uri) {
        status.setText("Membaca file...");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final byte[] bytes = readAll(getContentResolver().openInputStream(uri));
                    if (bytes.length > 4 && bytes[0] == 'P' && bytes[1] == 'K') {
                        final JarProject src = new JarProject(new ByteArrayInputStream(bytes), readAsset("Maps.class"));
                        runOnUiThread(new Runnable() { public void run() { refresh(); pickFromJar(src); } });
                    } else {
                        final AowMap m = JarProject.parseMapFile(bytes);
                        final String name = nameFromUri(uri);
                        runOnUiThread(new Runnable() { public void run() { refresh(); askImportName(name, m); } });
                    }
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() { public void run() { refresh(); } });
                    toast("Gagal impor: " + e.getMessage());
                }
            }
        }).start();
    }

    private void askImportName(String def, final AowMap m) {
        final JarProject p = Session.project;
        if (p == null) return;
        final EditText et = new EditText(this);
        et.setText(def);
        new AlertDialog.Builder(this)
                .setTitle("Impor map (" + m.width + "x" + m.height + ") - nama:")
                .setView(et)
                .setPositiveButton("Impor", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try {
                            JarProject.Entry e = p.add(sanitize(et.getText().toString()), m);
                            refresh();
                            Toast.makeText(MainActivity.this, "Map diimpor ke nomor " + (e.slot + 1), Toast.LENGTH_LONG).show();
                        } catch (Exception ex) {
                            Toast.makeText(MainActivity.this, ex.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /** The picked file is another game JAR: let the user choose which of its maps to import. */
    private void pickFromJar(final JarProject src) {
        final JarProject p = Session.project;
        if (p == null) return;
        int n = src.maps.size();
        if (n == 0) { Toast.makeText(this, "JAR itu tidak berisi map.", Toast.LENGTH_LONG).show(); return; }
        String[] names = new String[n];
        final boolean[] on = new boolean[n];
        for (int i = 0; i < n; i++) {
            JarProject.Entry e = src.maps.get(i);
            names[i] = (e.slot + 1) + ". " + e.name + " (" + e.map.width + "x" + e.map.height + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("Impor map dari JAR")
                .setMultiChoiceItems(names, on, new DialogInterface.OnMultiChoiceClickListener() {
                    public void onClick(DialogInterface d, int which, boolean checked) { on[which] = checked; }
                })
                .setPositiveButton("Impor", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int added = 0;
                        String err = null;
                        for (int i = 0; i < on.length; i++) {
                            if (!on[i]) continue;
                            try {
                                JarProject.Entry e = src.maps.get(i);
                                p.add(sanitize(e.name), e.map.copy());
                                added++;
                            } catch (Exception ex) { err = ex.getMessage(); break; }
                        }
                        refresh();
                        Toast.makeText(MainActivity.this, added + " map diimpor." + (err == null ? "" : " " + err), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ------------------------------------------------------------------ edit map langsung (no JAR)

    private void directDialog() {
        String[] items = {"Buka file map (hasil Ekspor map)...", "Map bawaan game (tanpa file apa pun)..."};
        new AlertDialog.Builder(this)
                .setTitle("Edit map langsung")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            i.addCategory(Intent.CATEGORY_OPENABLE);
                            i.setType("*/*");
                            startActivityForResult(i, REQ_DIRECT);
                        } else {
                            bundledDialog();
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /** The stock maps shipped inside the app (assets/game/maps). */
    private void bundledDialog() {
        final List<JarProject.Entry> list = new ArrayList<JarProject.Entry>();
        try {
            byte[] idx = Session.bundled("maps/maps.idx");
            if (idx == null) throw new Exception("aset map bawaan tidak ada di APK");
            for (JarProject.Entry e : JarProject.readIndex(idx)) {
                if (e.id <= 15 && Session.bundled("maps/" + e.file) != null) list.add(e);
            }
        } catch (Exception ex) {
            Toast.makeText(this, "Gagal membaca map bawaan: " + ex, Toast.LENGTH_LONG).show();
            return;
        }
        if (list.isEmpty()) { Toast.makeText(this, "Tidak ada map bawaan di APK.", Toast.LENGTH_LONG).show(); return; }
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) names[i] = list.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle("Map bawaan game")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        JarProject.Entry e = list.get(which);
                        try {
                            AowMap m = JarProject.parseMapFile(Session.bundled("maps/" + e.file));
                            startDirect(e.name, e.file, m);
                        } catch (Exception ex) {
                            Toast.makeText(MainActivity.this, "Gagal membaca map: " + ex.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void startDirect(String name, String file, AowMap m) {
        Session.direct = JarProject.single(name, file, m);
        Intent i = new Intent(this, EditorActivity.class);
        i.putExtra("idx", 0);
        i.putExtra("direct", true);
        startActivity(i);
    }

    private String displayName(Uri uri) {
        String n = null;
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) n = c.getString(0);
        } catch (Exception e) {
            n = null;
        } finally {
            if (c != null) c.close();
        }
        return n == null || n.length() == 0 ? "map" : n;
    }

    /** "Edit map langsung" -> a raw map file (what Ekspor map writes). */
    private void readDirect(final Uri uri) {
        final String file = displayName(uri);
        new Thread(new Runnable() {
            public void run() {
                try {
                    byte[] b = readAll(getContentResolver().openInputStream(uri));
                    if (b.length > 4 && b[0] == 'P' && b[1] == 'K')
                        throw new Exception("Ini file JAR/ZIP. Pakai 1. Buka JAR, atau pilih file map hasil Ekspor map.");
                    final AowMap m = JarProject.parseMapFile(b);
                    int dot = file.lastIndexOf('.');
                    final String name = sanitize((dot > 0 ? file.substring(0, dot) : file).replace('_', ' '));
                    runOnUiThread(new Runnable() { public void run() { startDirect(name, file, m); } });
                } catch (final Exception e) {
                    toast("Gagal membuka map: " + e.getMessage());
                }
            }
        }).start();
    }

    /**
     * Setelah JAR dibuka: bila JAR punya Custom Campaign (cc/c, atau cc/i + banyak campaign), semuanya dimuat ke Session.campaigns.
     * Bila ada campaign lain yang belum disimpan sebagai proyek, tanya dulu sebelum menggantinya.
     * JAR tanpa campaign tidak mengubah campaign yang sedang diedit (boleh dirakit dulu, lalu dipasang ke JAR).
     */
    private void adoptJarCampaign(final CampaignSet found, String err) {
        if (found == null) {
            if (err != null) Toast.makeText(this, "Custom Campaign di JAR tidak terbaca: " + err, Toast.LENGTH_LONG).show();
            return;
        }
        final String what = found.size() + " campaign, " + found.totalMissions() + " misi";
        CampaignSet cur = Session.campaigns;
        if (cur != null && cur.anyDirty() && cur.totalMissions() > 0) {
            new AlertDialog.Builder(this)
                    .setTitle("Custom Campaign di JAR")
                    .setMessage("JAR ini berisi Custom Campaign (" + what + "), tetapi campaign yang sedang kamu edit "
                            + "belum disimpan sebagai proyek. Ganti dengan campaign dari JAR?")
                    .setPositiveButton("Ganti", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { Session.setCampaigns(found); refresh(); }
                    })
                    .setNegativeButton("Pertahankan", null)
                    .show();
            return;
        }
        Session.setCampaigns(found);
        String msg = "Custom Campaign terdeteksi di JAR: " + what + ".";
        if (!found.loadWarnings.isEmpty()) msg += " Ada " + found.loadWarnings.size() + " peringatan (lihat layar Custom Campaign).";
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    /**
     * Cek Custom Campaign sebelum JAR disimpan. Tanpa campaign (atau tanpa misi) JAR disimpan seperti biasa.
     * Bila ada kesalahan (mis. peta > 19900 B, misi tanpa peta), penyimpanan dibatalkan dengan pesan yang jelas.
     */
    private boolean campaignReadyToSave() {
        CampaignSet cs = Session.campaigns;
        if (!CustomCampaignPatcher.active(cs)) return true;
        List<String> err = cs.errors();
        if (err.isEmpty()) return true;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < err.size() && i < 8; i++) sb.append("\u2022 ").append(err.get(i)).append('\n');
        if (err.size() > 8) sb.append("... dan ").append(err.size() - 8).append(" masalah lain\n");
        sb.append("\nPerbaiki di layar 3. Custom Campaign. JAR belum disimpan.");
        new AlertDialog.Builder(this)
                .setTitle("Custom Campaign belum valid")
                .setMessage(sb.toString())
                .setPositiveButton("Mengerti", null)
                .setNegativeButton("Buka Custom Campaign", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { startActivity(new Intent(MainActivity.this, CampaignListActivity.class)); }
                })
                .show();
        return false;
    }

    private byte[] readAsset(String name) throws Exception {
        InputStream in = getAssets().open(name);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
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
        if (req == REQ_OPEN) {
            status.setText("Membaca JAR...");
            new Thread(new Runnable() {
                public void run() {
                    try {
                        InputStream in = getContentResolver().openInputStream(uri);
                        JarProject p = new JarProject(in, readAsset("Maps.class"));
                        in.close();
                        Session.project = p;
                        final String[] ccErr = new String[1];
                        final CampaignSet found = CampaignSet.fromJar(p, ccErr);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                adoptJarCampaign(found, ccErr[0]);
                                refresh();
                            }
                        });
                    } catch (final Exception e) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                status.setText("Gagal membuka JAR: " + e);
                            }
                        });
                    }
                }
            }).start();
        } else if (req == REQ_DIRECT) {
            readDirect(uri);
        } else if (req == REQ_IMPORT && Session.project != null) {
            importFile(uri);
        } else if (req == REQ_SAVE && Session.project != null) {
            final JarProject p = Session.project;
            final CampaignSet cs = Session.campaigns;
            final boolean withCampaign = CustomCampaignPatcher.active(cs);
            if (withCampaign && !campaignReadyToSave()) return;   // dijaga ulang (campaign bisa berubah sejak tombol ditekan)
            final int nWarn = withCampaign ? cs.warnings().size() : 0;
            new Thread(new Runnable() {
                public void run() {
                    String msg;
                    try {
                        if (withCampaign) {
                            // rmn.class + crk/CCamp.class (Java v49) dari assets; aowtool tetap pure Java
                            p.writeHook = new CustomCampaignPatcher(cs, readAsset("rmn.class"), readAsset("crk/CCamp.class"));
                            // tulis ke memori dulu: bila patch gagal, berkas tujuan tidak terpotong / setengah jadi
                            ByteArrayOutputStream bo = new ByteArrayOutputStream();
                            p.write(bo);
                            OutputStream out = getContentResolver().openOutputStream(uri);
                            out.write(bo.toByteArray());
                            out.close();
                            msg = "Tersimpan dengan Custom Campaign (" + cs.size() + " campaign, " + cs.totalMissions() + " misi)"
                                    + (nWarn > 0 ? ", " + nWarn + " peringatan (lihat layar Custom Campaign)" : "")
                                    + ". Pasang JAR ini di J2ME Loader.";
                        } else {
                            OutputStream out = getContentResolver().openOutputStream(uri);
                            p.write(out);
                            out.close();
                            msg = "Tersimpan. Pasang JAR ini di J2ME Loader.";
                        }
                    } catch (Exception e) {
                        msg = "Gagal menyimpan: " + (e.getMessage() != null ? e.getMessage() : e.toString());
                    } finally {
                        p.writeHook = null;   // hook hanya untuk satu penulisan
                    }
                    final String m = msg;
                    runOnUiThread(new Runnable() {
                        public void run() { Toast.makeText(MainActivity.this, m, Toast.LENGTH_LONG).show(); }
                    });
                }
            }).start();
        }
    }
}
