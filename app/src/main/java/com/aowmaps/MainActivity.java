package com.aowmaps;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

import aowtool.AowMap;
import aowtool.JarProject;

public class MainActivity extends Activity {
    private static final int REQ_OPEN = 1, REQ_SAVE = 2, REQ_IMPORT = 3, REQ_DIRECT = 4;

    private TextView status;
    private ArrayAdapter<String> adapter;
    private Button btnNew, btnSave, btnImport;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Session.init(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(24), dp(12), dp(12));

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
        btnNew.setText("3. Map baru (salin dari map lain)");
        btnNew.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { newMap(); }
        });
        root.addView(btnNew);

        btnImport = new Button(this);
        btnImport.setText("4. Import map (file map / JAR)");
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
        btnSave.setText("5. Simpan JAR hasil edit");
        btnSave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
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
        status.setText(p.maps.size() + " map. Ketuk untuk mengedit, tahan lama untuk menghapus map baru.");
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

    private void newMap() {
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
                        runOnUiThread(new Runnable() { public void run() { refresh(); } });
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
            new Thread(new Runnable() {
                public void run() {
                    String msg;
                    try {
                        OutputStream out = getContentResolver().openOutputStream(uri);
                        p.write(out);
                        out.close();
                        msg = "Tersimpan. Pasang JAR ini di J2ME Loader.";
                    } catch (Exception e) {
                        msg = "Gagal menyimpan: " + e;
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
