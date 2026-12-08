package com.aowmaps;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ListView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.text.InputType;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

import aowtool.AowMap;
import aowtool.Briefing;
import aowtool.JarProject;
import aowtool.MapInfo;
import aowtool.MapScript;
import aowtool.Passability;
import aowtool.Power;
import aowtool.RandomGen;

public class EditorActivity extends Activity implements MapView.Listener {

    /** Per sisi (0 pemain, 1 musuh): listrik sedang habis menurut pengecekan terakhir. */
    private final boolean[] listrikHabis = new boolean[2];
    private JarProject.Entry entry;
    private JarProject project;          // the opened JAR, or the single-map project of "Edit map langsung"
    private boolean direct;              // true = no JAR behind this map: it is saved as a raw map file
    private boolean closeAfterExport;     // direct mode: leave the editor once the file was written
    /** >= 0: peta ini adalah misi nomor (ccIdx+1) Custom Campaign; Simpan menulis byte peta kembali ke misi itu. */
    private int ccIdx = -1;
    private Button btnName;
    private byte[] savedSnapshot;        // map bytes at open / last save (direct mode: detects unsaved edits)
    private MapView view;
    private TextView info, title;
    private LinearLayout palette;
    private static final int REQ_EXPORT = 11;
    private static final int REQ_PNG = 12;
    private static final int[] PATH_COLORS = {0xFFE53935, 0xFF8E24AA, 0xFFFB8C00};
    private final Button[] modeBtns = new Button[MapView.MODE_COUNT];
    private final Button[] pathBtns = new Button[3];
    private static final int[] ROUTE_COLORS = {0xFFE53935, 0xFFEC407A, 0xFF42A5F5};
    private final Button[] routeBtns = new Button[3];
    private Button btnRouteSel;
    private Button btnScriptList;
    private Button btnZoneList;
    private int roundTrip = 2;
    /** Script Map list: first visible row and its offset, kept so the list reopens where the user left it. */
    private int scriptListPos = 0, scriptListTop = 0;
    /** Event dialog hidden while the person taps a map cell for its X / Y (null = not picking). */
    private AlertDialog pickDialog;
    private EditText pickX, pickY;
    private Button btnUnits, btnIds;
    private int mode = MapView.PAN;
    private int tile = 0, objType = 0, bldKind = 0;
    private int[] tileIds, objIds;            // ids used by maps of this tileset
    private int[] allTileIds, allObjIds;      // every id the tileset defines (needs the game art)
    private boolean showAll = false;
    private Button btnPalette;
    private ArtCache art;
    private int tileset;
    /** Last used random-generator settings (kept while the app runs). */
    private static RandomGen.Options genLast;
    private static boolean genVisibleOnly = false;
    private static boolean genSwitch = true;      // Desert: move the map to tileset 1 (remembered between dialogs)

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        direct = getIntent().getBooleanExtra("direct", false);
        ccIdx = getIntent().getIntExtra("cc", -1);
        if (ccIdx >= 0) {
            // misi Custom Campaign: satu peta tanpa JAR (seperti edit langsung), tapi tersimpan ke daftar misi
            if (Session.campaign == null || ccIdx >= Session.campaign.size()) { finish(); return; }
            direct = true;
        }
        JarProject p = direct ? Session.direct : Session.project;
        project = p;
        int idx = getIntent().getIntExtra("idx", -1);
        if (p == null || idx < 0 || idx >= p.maps.size()) { finish(); return; }
        entry = p.maps.get(idx);
        AowMap m = entry.map;
        if (direct) savedSnapshot = m.toBytes();
        if (Session.snapEntry != entry) {
            // first time this map is opened in the editor: remember how it was, for "Buang"
            Session.snapEntry = entry;
            Session.snapMap = m.deepCopy();
            Session.snapName = entry.name;
        }

        roundTrip = m.roundTrip();
        art = Session.art(gameSource());
        loadTilesetPalette();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        // Jarak atas mengikuti tinggi status bar yang benar-benar menutupi layar (0 bila sistem sudah
        // menyisihkan areanya sendiri), bukan angka tetap yang meninggalkan celah kosong.
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0, 0);
                return insets;
            }
        });

        title = new TextView(this);
        title.setPadding(dp(8), dp(2), dp(8), dp(2));
        title.setTextSize(14);
        root.addView(title);

        btnUnits = new Button(this);
        btnUnits.setText("Unit");
        btnUnits.setTextSize(11);
        btnUnits.setAllCaps(false);
        btnUnits.setBackgroundColor(0xFFCCCCCC);
        btnUnits.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleUnits(); }
        });
        btnIds = new Button(this);
        btnIds.setText("ID");
        btnIds.setTextSize(11);
        btnIds.setAllCaps(false);
        btnIds.setBackgroundColor(0xFFCCCCCC);
        btnIds.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleIds(); }
        });

        Button btnText = new Button(this);
        btnText.setText("Text");
        btnText.setTextSize(11);
        btnText.setAllCaps(false);
        btnText.setBackgroundColor(0xFFCCCCCC);
        btnText.setTextColor(Color.BLACK);
        btnText.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { textDialog(); }
        });

        Button btnInfo = new Button(this);
        btnInfo.setText("Info");
        btnInfo.setTextSize(11);
        btnInfo.setAllCaps(false);
        btnInfo.setBackgroundColor(0xFFCCCCCC);
        btnInfo.setTextColor(Color.BLACK);
        btnInfo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { infoDialog(); }
        });

        Button btnPng = new Button(this);
        btnPng.setText("PNG");
        btnPng.setTextSize(11);
        btnPng.setAllCaps(false);
        btnPng.setBackgroundColor(0xFFCCCCCC);
        btnPng.setTextColor(Color.BLACK);
        btnPng.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { exportPng(); }
        });

        // Menu: 5 columns, 4 rows
        //   Inspect | ID      | Terrain  | Pipette | Bucket
        //   Object+ | Object- | Build+   | Build-  | Edit
        //   Move    | Remove  | Unit     | R-Point | Route
        //   Script  | Zone    | Text     | Info    | PNG
        LinearLayout modes = new LinearLayout(this);
        addMode(modes, "Inspect", MapView.PAN);
        modes.addView(btnIds, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        addMode(modes, "Terrain", MapView.PAINT);
        addMode(modes, "Pipette", MapView.PICK);
        addMode(modes, "Bucket", MapView.FILL);
        root.addView(modes);

        LinearLayout modes2 = new LinearLayout(this);
        addMode(modes2, "Object+", MapView.OBJ_ADD);
        addMode(modes2, "Object-", MapView.OBJ_DEL);
        addMode(modes2, "Build+", MapView.BLD_ADD);
        addMode(modes2, "Build-", MapView.BLD_DEL);
        addMode(modes2, "Edit", MapView.BLD_EDIT);
        root.addView(modes2);

        LinearLayout modes3 = new LinearLayout(this);
        addMode(modes3, "Move", MapView.BLD_MOVE);
        addMode(modes3, "Remove", MapView.ERASE);
        modes3.addView(btnUnits, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        addMode(modes3, "R-Point", MapView.PATH);
        addMode(modes3, "Route", MapView.ROUTE);
        root.addView(modes3);

        LinearLayout modes4 = new LinearLayout(this);
        modes4.setWeightSum(5f);
        addMode(modes4, "Script", MapView.SCRIPT);
        addMode(modes4, "Zone", MapView.ZONE);
        modes4.addView(btnText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        modes4.addView(btnInfo, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        modes4.addView(btnPng, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(modes4);

        PaletteScroll hs = new PaletteScroll(this);
        hs.setHorizontalScrollBarEnabled(false);          // the system scroll bar drew on top of the buttons
        hs.setVerticalScrollBarEnabled(false);
        hs.setHorizontalFadingEdgeEnabled(false);
        hs.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
        palette = new LinearLayout(this);
        hs.addView(palette);
        root.addView(hs);
        // own position indicator in a thin strip BELOW the open menu row, never on top of its buttons
        ScrollIndicator scrollInd = new ScrollIndicator(this);
        hs.ind = scrollInd;
        root.addView(scrollInd, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(6)));

        view = new MapView(this);
        view.setListener(this);
        view.setMap(m);
        view.setArt(art);
        cekListrik();                       // a map that opens already short of power is announced too
        root.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        info = new TextView(this);
        info.setPadding(dp(8), dp(2), dp(8), dp(2));
        info.setTextSize(12);
        root.addView(info);

        LinearLayout bottom = new LinearLayout(this);
        addBtn(bottom, "Undo", new View.OnClickListener() { public void onClick(View v) { view.undo(); syncTileset(); updateTitle(); refreshToolLabels(); cekListrik(); } });
        addBtn(bottom, "Redo", new View.OnClickListener() { public void onClick(View v) { view.redo(); syncTileset(); updateTitle(); refreshToolLabels(); cekListrik(); } });
        addBtn(bottom, "Zoom +", new View.OnClickListener() { public void onClick(View v) { view.zoom(1.3f); } });
        addBtn(bottom, "Zoom -", new View.OnClickListener() { public void onClick(View v) { view.zoom(1f / 1.3f); } });
        addBtn(bottom, "Normal", new View.OnClickListener() { public void onClick(View v) { view.fit(); } });
        root.addView(bottom);

        LinearLayout bottom2 = new LinearLayout(this);
        btnName = addBtn(bottom2, "Name", new View.OnClickListener() { public void onClick(View v) { rename(); } });
        if (ccIdx >= 0) btnName.setEnabled(false);   // judul misi diubah di layar Custom Campaign
        btnPalette = addBtn(bottom2, "All", new View.OnClickListener() {
            public void onClick(View v) {
                showAll = !showAll;
                btnPalette.setText(showAll ? "Applied" : "All");
                buildPalette();
            }
        });
        btnPalette.setEnabled(art != null);
        addBtn(bottom2, "Random", new View.OnClickListener() { public void onClick(View v) { randomDialog(); } });
        addBtn(bottom2, ccIdx >= 0 ? "Save" : direct ? "Save" : "Export", new View.OnClickListener() { public void onClick(View v) { exportMap(); } });
        addBtn(bottom2, "Done", new View.OnClickListener() { public void onClick(View v) { done(); } });
        root.addView(bottom2);

        setContentView(root);
        updateTitle();
        setMode(MapView.PAN);
        warmArt();
    }

    /** Reads the palette ids and the tileset of the map being edited (also again after a generated Desert map moved it to tileset 1, or after Undo / Redo moved it back). */
    private void loadTilesetPalette() {
        JarProject p = project;
        AowMap m = entry.map;
        TreeSet<Integer> tiles = new TreeSet<Integer>(), objs = new TreeSet<Integer>();
        for (JarProject.Entry e : p.maps) {
            if (e.map.tileset != m.tileset) continue;
            for (int t : e.map.tiles) tiles.add(t);
            for (int[] o : e.map.objects) objs.add(o[0]);
        }
        tileset = m.tileset;
        tileIds = toArray(canonTiles(tiles));
        objIds = toArray(objs);
        allTileIds = tileIds;
        allObjIds = objIds;
        if (art != null && art.tileCount(tileset) > 0) {
            TreeSet<Integer> at = new TreeSet<Integer>(), ao = new TreeSet<Integer>();
            for (int i = 0; i < art.tileCount(tileset); i++) at.add(i);
            allTileIds = toArray(canonTiles(at));
            for (int i = 0; i < art.objectCount(tileset); i++) ao.add(i);
            allObjIds = toArray(ao);
        }
        tile = tileIds.length > 0 ? tileIds[0] : 0;
        objType = objIds.length > 0 ? objIds[0] : 0;
    }

    /** Palette, art and tool selection follow the map's tileset when generate / Undo / Redo changed it. */
    private void syncTileset() {
        if (entry.map.tileset == tileset) return;
        loadTilesetPalette();
        buildPalette();
        warmArt();
        view.invalidate();
    }

    /** Decodes the game's images for this tileset off the UI thread, then refreshes palette + map. */
    private void warmArt() {
        if (art == null || art.isReady(tileset)) return;
        final ArtCache a = art;
        final int ts = tileset;
        new Thread(new Runnable() {
            public void run() {
                try { a.warm(ts); } catch (Throwable t) { /* stay on flat colours */ }
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing()) return;
                        buildPalette();
                        view.invalidate();
                        String ti = a.teamInfo();
                        if (!"-".equals(ti)) toast("Sheet warna tim musuh dibaca: " + ti);
                    }
                });
            }
        }).start();
    }

    /** The game re-rolls ids inside its "random variant" groups at load time, so show one entry per group. */
    private TreeSet<Integer> canonTiles(TreeSet<Integer> in) {
        if (art == null) return in;
        int[] g = art.randomGroupStarts(tileset);
        TreeSet<Integer> out = new TreeSet<Integer>();
        for (int id : in) {
            int c = id;
            for (int i = 0; i < 5; i++) if (id >= g[i] && id < g[i + 1]) { c = g[i]; break; }
            out.add(c);
        }
        return out;
    }

    private static int[] toArray(TreeSet<Integer> s) {
        int[] a = new int[s.size()];
        int i = 0;
        for (int v : s) a[i++] = v;
        return a;
    }

    private void addMode(LinearLayout row, String label, final int modeId) {
        Button bt = new Button(this);
        bt.setText(label);
        bt.setTextSize(11);
        bt.setAllCaps(false);
        bt.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setMode(modeId); }
        });
        modeBtns[modeId] = bt;
        row.addView(bt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    }

    private void toggleUnits() {
        boolean on = !view.isShowUnits();
        view.setShowUnits(on);
        btnUnits.setBackgroundColor(on ? 0xFF2E7D32 : 0xFFCCCCCC);
        btnUnits.setTextColor(on ? Color.WHITE : Color.BLACK);
        info.setText(on
                ? view.spawnCount() + " titik spawn unit dari Script Map (ungu = pemain, hijau = musuh). Ketuk sel untuk detail. Hanya dibaca, tidak bisa diedit."
                : "Penanda unit disembunyikan.");
    }

    private void toggleIds() {
        boolean on = !view.isShowIds();
        view.setShowIds(on);
        btnIds.setBackgroundColor(on ? 0xFF2E7D32 : 0xFFCCCCCC);
        btnIds.setTextColor(on ? Color.WHITE : Color.BLACK);
        info.setText(on
                ? "ID tampil: bangunan (angka tipe, P = tipe merah milik pemain; ungu = pemain, hijau = musuh), objek (kotak abu-abu, mulai zoom sedang), tile medan (zoom dekat). Ketuk ID lagi untuk menyembunyikan."
                : "ID disembunyikan.");
    }

    /** Editor for the briefing strings of the map (Windows-1251, ";&" = line break). */
    private void textDialog() {
        final AowMap m = entry.map;
        final List<String> old = m.briefing();
        if (old == null) { toast("Teks briefing peta ini tidak dikenali"); return; }
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), dp(8));
        TextView hint = new TextView(this);
        hint.setText("Teks briefing: " + old.size() + " string, encoding Windows-1251 (Latin dan Rusia). "
                + "Karakter lain disimpan sebagai ?. ;& = baris baru (Enter otomatis diubah jadi ;&). "
                + "Karakter | tidak boleh dipakai.");
        hint.setTextSize(12);
        form.addView(hint);
        final List<EditText> fields = new ArrayList<EditText>();
        for (int i = 0; i < old.size(); i++) {
            TextView label = new TextView(this);
            label.setText("String " + i);
            label.setPadding(0, dp(10), 0, 0);
            form.addView(label);
            EditText et = new EditText(this);
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            et.setTextSize(14);
            et.setText(old.get(i));
            form.addView(et);
            fields.add(et);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(form);
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Text briefing")
                .setView(sv)
                .setPositiveButton("Terapkan", null)      // real handler below: the form stays open when refused
                .setNegativeButton("Batal", null)
                .setNeutralButton("Pesan & pembicara", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        MessageDialog.show(EditorActivity.this, m, view, info);
                    }
                })
                .create();
        dlg.setCanceledOnTouchOutside(false);             // a stray tap must not throw away typed text
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View btn) {
                List<String> now = new ArrayList<String>();
                int changed = 0, lost = 0;
                for (int i = 0; i < fields.size(); i++) {
                    String s = fields.get(i).getText().toString();
                    now.add(s);
                    if (!s.equals(old.get(i))) { changed++; lost += Briefing.unsupported(Briefing.normalize(s)); }
                }
                if (changed == 0) { dlg.dismiss(); return; }
                view.checkpoint();
                String err = m.setBriefing(now);
                if (err != null) { view.discardCheckpoint(); toast(err); return; }
                info.setText(changed + " string teks diubah. Tekan Undo untuk membatalkan."
                        + (lost > 0 ? " " + lost + " karakter di luar Windows-1251 disimpan sebagai ?." : ""));
                dlg.dismiss();
            }
        });
    }

    /** Map summary and loader validation (read only), computed from the current state of the map. */
    private void infoDialog() {
        MapInfo mi = MapInfo.of(entry.file, entry.map);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), dp(8));
        for (String[] r : mi.rows) {
            LinearLayout line = new LinearLayout(this);
            line.setPadding(0, dp(4), 0, dp(4));
            TextView label = new TextView(this);
            label.setText(r[0]);
            label.setTextSize(13);
            line.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f));
            TextView value = new TextView(this);
            value.setText(r[1]);
            value.setTextSize(13);
            value.setTypeface(Typeface.MONOSPACE);
            value.setGravity(Gravity.RIGHT);
            line.addView(value, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 3f));
            form.addView(line);
            View sep = new View(this);
            sep.setBackgroundColor(0x33888888);
            form.addView(sep, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        }
        TextView head = new TextView(this);
        head.setText("Validasi loader: " + mi.count(MapInfo.ERROR) + " error, " + mi.count(MapInfo.WARN) + " peringatan");
        head.setTextSize(15);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setPadding(0, dp(14), 0, dp(2));
        form.addView(head);
        // errors first, then warnings, then the passed checks
        for (int level = MapInfo.ERROR; level >= MapInfo.OK; level--) {
            for (MapInfo.Item item : mi.items) {
                if (item.level != level) continue;
                int fg = level == MapInfo.ERROR ? 0xFFB3261E : level == MapInfo.WARN ? 0xFF8A5300 : 0xFF2E7D32;
                int bg = level == MapInfo.ERROR ? 0xFFFDECEA : level == MapInfo.WARN ? 0xFFFFF4E0 : 0xFFEAF5EA;
                TextView tv = new TextView(this);
                tv.setText((level == MapInfo.ERROR ? "ERROR: " : level == MapInfo.WARN ? "Peringatan: " : "OK: ") + item.text);
                tv.setTextSize(13);
                tv.setTextColor(fg);
                tv.setPadding(dp(10), dp(7), dp(10), dp(7));
                GradientDrawable box = new GradientDrawable();
                box.setColor(bg);
                box.setStroke(dp(1), fg);
                box.setCornerRadius(dp(6));
                tv.setBackground(box);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(6);
                form.addView(tv, lp);
            }
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(form);
        new AlertDialog.Builder(this)
                .setTitle("Info map: " + entry.name)
                .setView(sv)
                .setPositiveButton("Tutup", null)
                .show();
    }

    private Button addBtn(LinearLayout row, String text, View.OnClickListener l) {
        Button bt = new Button(this);
        bt.setText(text);
        bt.setTextSize(11);
        bt.setAllCaps(false);
        bt.setOnClickListener(l);
        row.addView(bt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return bt;
    }

    private void updateTitle() {
        title.setText(entry.name + "  " + entry.map.width + "x" + entry.map.height
                + "  tileset " + entry.map.tileset + "  objek " + entry.map.objects.size()
                + "  bangunan " + entry.map.buildings.size()
                + (roundTrip == 0 ? "  round-trip byte-identik \u2713"
                        : roundTrip == 1 ? "  round-trip isi sama \u2713 (byte berbeda)"
                        : roundTrip == 3 ? "  map baru/salinan, tulis ulang sama \u2713" : "  round-trip BERBEDA \u26a0")
                + listrikTitle());
    }

    /** Peringatan listrik yang tampil di judul selama sebuah sisi masih kekurangan listrik. */
    private String listrikTitle() {
        if (view == null || view.getMap() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int side = 0; side <= 1; side++) {
            int[] pw = Power.balance(view.getMap(), side);
            if (pw[0] < pw[1])
                sb.append("  \u26a0 Listrik ").append(side == 0 ? "Pemain" : "Musuh")
                  .append(" habis (kurang ").append(pw[1] - pw[0]).append(")");
        }
        return sb.toString();
    }

    private void setMode(int m) {
        mode = m;
        view.setMode(m);
        for (int i = 0; i < modeBtns.length; i++) {
            if (modeBtns[i] == null) continue;
            modeBtns[i].setBackgroundColor(i == m ? 0xFF2E7D32 : 0xFFCCCCCC);
            modeBtns[i].setTextColor(i == m ? Color.WHITE : Color.BLACK);
        }
        buildPalette();
        String t;
        switch (m) {
            case MapView.PAN: t = "Geser dengan satu jari, cubit untuk zoom. Ketuk sel untuk info."; break;
            case MapView.PAINT: t = "Pilih tile di atas, lalu sentuh/seret di peta."; break;
            case MapView.OBJ_ADD: t = "Pilih tipe objek, lalu ketuk sel untuk menaruh."; break;
            case MapView.OBJ_DEL: t = "Ketuk sel untuk menghapus objek di sana."; break;
            case MapView.BLD_ADD: t = "Pilih bangunan di atas, lalu ketuk peta untuk menaruhnya. Ungu = pemain, hijau = musuh."; break;
            case MapView.BLD_DEL: t = "Ketuk bangunan untuk menghapusnya. Ketuk sel tembok oranye untuk menghapus tembok per sel."; break;
            case MapView.BLD_MOVE: t = "Sentuh bangunan lalu seret untuk memindahkan (hanya ke posisi yang muat)."; break;
            case MapView.BLD_EDIT: t = "Ketuk bangunan untuk mengubah tipe, posisi, atau grup AI."; break;
            case MapView.FILL: t = "Isi semua sel Terrain: pilih tile di atas, lalu ketuk sel. Semua sel terrain yang menyambung dengan jenis sama ikut terisi."; break;
            case MapView.ERASE: t = "Hapus: ketuk sel untuk menghapus bangunan di sana, atau objek bila tidak ada bangunan."; break;
            case MapView.PATH: t = "Rally Point (titik kumpul unit baru dari Barracks/Factory musuh): pilih grup AI, lalu ketuk sel untuk menambah titik (maks " + AowMap.MAX_PATH_POINTS + " per grup). Ketuk titik yang ada untuk menghapusnya."; break;
            case MapView.ROUTE: t = "Route (jalur serang AI): pilih grup dan route, lalu ketuk sel untuk menambah titik. Titik terakhir = target dekat base pemain. Ketuk titik di route terpilih untuk menghapusnya, ketuk titik route lain untuk memilihnya. Maks " + AowMap.MAX_ROUTES + " route dan " + (AowMap.MAX_ROUTE_BYTES / 2) + " titik per grup."; break;
            case MapView.SCRIPT: t = "Script: ketuk sel kosong untuk menambah event di sana, ketuk penanda untuk mengubahnya. Script jalan berurutan."; break;
            case MapView.ZONE: t = "Zona AI = area tempat AI menaruh dan membangun ulang bangunannya. Ketuk sel kosong untuk zona baru, ketuk zona untuk mengubah atau menghapus. Garis penuh = set 0, putus-putus = set 1; merah/kuning/biru = grup 0/1/2. Maks " + AowMap.MAX_ZONES_PER_LIST + " zona per set dan grup."; break;
            default: t = "Ketuk sel untuk mengambil tile-nya."; break;
        }
        info.setText(t);
    }

    /** Palette cell: game art (or flat colour as fallback) with the id in the corner. */
    /** Palette / group row: reports its scroll position to a {@link ScrollIndicator} placed under it. */
    private static class PaletteScroll extends HorizontalScrollView {
        ScrollIndicator ind;
        PaletteScroll(android.content.Context c) { super(c); }
        private void report() {
            if (ind == null) return;
            View k = getChildAt(0);
            ind.set(k == null ? 0 : k.getWidth(), getScrollX(), getWidth());
        }
        @Override
        protected void onScrollChanged(int l, int t, int ol, int ot) {
            super.onScrollChanged(l, t, ol, ot);
            report();
        }
        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            report();                                   // content width changes when the menu is rebuilt
        }
    }

    /** Thin track + thumb showing which part of the palette row is visible; draws nothing when everything fits. */
    private static class ScrollIndicator extends View {
        private final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rf = new android.graphics.RectF();
        private int range, offset, extent;
        ScrollIndicator(android.content.Context c) { super(c); }
        void set(int content, int scroll, int visible) {
            if (content == range && scroll == offset && visible == extent) return;
            range = content; offset = scroll; extent = visible;
            invalidate();
        }
        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || extent <= 0 || range <= extent) return;
            float rad = h / 2f;
            pt.setColor(0xFFDADADA);
            rf.set(0, 0, w, h);
            c.drawRoundRect(rf, rad, rad, pt);
            float tw = Math.max(h * 3f, w * (extent / (float) range));
            float max = range - extent;
            float tx = (w - tw) * Math.min(1f, Math.max(0f, offset / max));
            pt.setColor(0xFF757575);
            rf.set(tx, 0, tx + tw, h);
            c.drawRoundRect(rf, rad, rad, pt);
        }
    }

    private class Thumb extends View {
        private final ArtCache.Spr spr;
        private final int color, id;
        private final boolean selected, isObj, isBld;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect r = new Rect();

        Thumb(int id, boolean isObj, boolean isBld, boolean selected) {
            super(EditorActivity.this);
            this.id = id; this.isObj = isObj; this.isBld = isBld; this.selected = selected;
            ArtCache.Spr sp = null;
            if (art != null && art.isReady(tileset)) {
                sp = isBld ? art.building(id) : isObj ? art.obj(tileset, id) : art.tile(tileset, id);
            }
            spr = sp;
            color = isBld ? (AowMap.owner(id) == 0 ? 0xFF6A1B9A : 0xFF2E7D32) : Palette.color(isObj ? id + 90 : id);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            c.drawColor(isBld ? (AowMap.owner(id) == 0 ? 0xFF3F2A5C : 0xFF2A5A33) : isObj ? 0xFF4A5A40 : 0xFF303030);
            int ah = isBld ? h - dp(24) : h;       // buildings keep the bottom strip for name + HP
            if (spr != null) {
                float sc = Math.min((w - dp(6)) / (float) spr.w, (ah - dp(6)) / (float) spr.h);
                if (isObj || isBld) sc = Math.min(sc, 2f);
                int dw = Math.max(1, Math.round(spr.w * sc)), dh = Math.max(1, Math.round(spr.h * sc));
                r.set((w - dw) / 2, (ah - dh) / 2, (w - dw) / 2 + dw, (ah - dh) / 2 + dh);
                p.setFilterBitmap(true);
                c.drawBitmap(spr.bmp, null, r, p);
            } else {
                c.drawColor(color);
            }
            p.setTextSize(dp(10));
            p.setStyle(Paint.Style.FILL);
            p.setShadowLayer(dp(2), 0, 0, Color.BLACK);
            p.setColor(Color.WHITE);
            c.drawText(isBld && AowMap.isVirtual(id) ? AowMap.realKind(id) + (AowMap.owner(id) == 0 ? " (P)" : " (M)") : String.valueOf(id), dp(3), dp(11), p);
            if (isBld) {
                p.setTextSize(dp(9));
                c.drawText(AowMap.buildingName(id), dp(3), h - dp(13), p);
                int hp = AowMap.buildingHp(id);
                if (hp > 0) c.drawText("HP " + hp, dp(3), h - dp(3), p);
            }
            p.clearShadowLayer();
            if (selected) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(3));
                p.setColor(0xFF43A047);
                c.drawRect(dp(1), dp(1), w - dp(1), h - dp(1), p);
            }
        }
    }

    private void applyViewSelection() {
        view.setTile(tile);
        view.setObjType(objType);
        view.setBuildingKind(bldKind);
    }

    private void buildPalette() {
        cancelPick();
        palette.removeAllViews();
        if (mode == MapView.PAN) { applyViewSelection(); return; }   // Geser: no palette
        if (mode == MapView.PATH) { buildPathPalette(); applyViewSelection(); return; }
        if (mode == MapView.ROUTE) { buildRoutePalette(); applyViewSelection(); return; }
        if (mode == MapView.SCRIPT) { buildScriptPalette(); applyViewSelection(); return; }
        if (mode == MapView.ZONE) { buildZonePalette(); applyViewSelection(); return; }
        if (mode == MapView.ERASE) { applyViewSelection(); return; }
        if (mode == MapView.OBJ_ADD) {
            Button raw = new Button(this);
            raw.setText("ID 0-95...");
            raw.setTextSize(11);
            raw.setAllCaps(false);
            raw.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { rawObjectDialog(); } });
            palette.addView(raw, new LinearLayout.LayoutParams(dp(84), dp(48)));
        }
        final boolean bldMode = mode >= MapView.BLD_ADD && mode <= MapView.BLD_EDIT;
        final boolean objMode = mode == MapView.OBJ_ADD || mode == MapView.OBJ_DEL;
        int[] ids;
        if (bldMode) {
            ids = AowMap.PALETTE.clone();
        } else {
            ids = objMode ? (showAll ? allObjIds : objIds) : (showAll ? allTileIds : tileIds);
        }
        int sel = bldMode ? bldKind : objMode ? objType : tile;
        for (final int id : ids) {
            Thumb t = new Thumb(id, objMode, bldMode, id == sel);
            t.setAlpha(id == sel ? 1f : 0.8f);
            LinearLayout.LayoutParams lp = bldMode ? new LinearLayout.LayoutParams(dp(104), dp(70))
                    : new LinearLayout.LayoutParams(dp(64), dp(48));
            lp.setMargins(dp(2), dp(2), dp(2), dp(2));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (bldMode) {
                        bldKind = id; view.setBuildingKind(id);
                        int[] fp = AowMap.footprint(id);
                        if (mode != MapView.BLD_ADD) setMode(MapView.BLD_ADD);
                        String ru = AowMap.buildingNameRu(id);
                        int hp = AowMap.buildingHp(id);
                        info.setText(AowMap.kindName(id) + (ru.length() > 0 ? " / " + ru : "") + " ("
                                + (AowMap.owner(id) == 0 ? "pemain" : "musuh")
                                + ", " + fp[0] + "x" + fp[1] + " sel" + (hp > 0 ? ", HP " + hp : "")
                                + "). Ketuk peta untuk menaruh.");
                    } else if (objMode) {
                        objType = id; view.setObjType(id);
                        if (art != null) {
                            int[] fp = art.footprint(tileset, id);
                            info.setText("objek " + id + "  (jejak " + fp[0] + "x" + fp[1] + " sel)");
                        }
                    } else {
                        tile = id; view.setTile(id);
                        if (mode != MapView.PAINT && mode != MapView.FILL) setMode(MapView.PAINT);
                    }
                    buildPalette();
                }
            });
            palette.addView(t, lp);
        }
        applyViewSelection();
    }

    // ------------------------------------------------------------------ path / script / export

    private void rawObjectDialog() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setText(String.valueOf(objType));
        et.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this)
                .setTitle("Tipe objek mentah (0-95)")
                .setView(et)
                .setPositiveButton("Pakai", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int v = Math.max(0, Math.min(95, num(et, objType)));
                        objType = v;
                        view.setObjType(v);
                        buildPalette();
                        info.setText("objek " + v + " dipilih. Ketuk peta untuk menaruh.");
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void buildPathPalette() {
        for (int g = 0; g < 3; g++) {
            final int grp = g;
            Button b = new Button(this);
            b.setAllCaps(false);
            b.setTextSize(11);
            pathBtns[g] = b;
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    view.setPathGroup(grp);
                    refreshToolLabels();
                    info.setText("Rally Point grup " + grp + ": " + entry.map.attackPath(grp).size() + " titik. Ketuk sel untuk menambah.");
                }
            });
            palette.addView(b, new LinearLayout.LayoutParams(dp(112), LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        Button clear = new Button(this);
        clear.setAllCaps(false);
        clear.setTextSize(11);
        clear.setText("Kosongkan grup");
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                AowMap m = entry.map;
                int g = view.getPathGroup();
                if (m.attackPath(g).isEmpty()) { info.setText("Grup " + g + " sudah kosong."); return; }
                view.checkpoint();
                String err = m.setAttackPath(g, new ArrayList<int[]>());
                if (err != null) { view.discardCheckpoint(); info.setText(err); return; }
                view.reload();
                refreshToolLabels();
                info.setText("Semua Rally Point grup " + g + " dihapus.");
            }
        });
        palette.addView(clear, new LinearLayout.LayoutParams(dp(120), LinearLayout.LayoutParams.WRAP_CONTENT));
        refreshToolLabels();
    }

    private void buildRoutePalette() {
        for (int g = 0; g < 3; g++) {
            final int grp = g;
            Button b = new Button(this);
            b.setAllCaps(false);
            b.setTextSize(11);
            routeBtns[g] = b;
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    view.setRouteGroup(grp);
                    refreshToolLabels();
                    int n = entry.map.attackRoutes(grp).size();
                    info.setText("Route serang grup " + grp + ": " + n + " route"
                            + (n == 0 ? ". Ketuk sel untuk membuat route pertama." : ". Ketuk sel untuk menambah titik."));
                }
            });
            palette.addView(b, new LinearLayout.LayoutParams(dp(112), LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        // the route being edited: tap to go to the next one
        btnRouteSel = new Button(this);
        btnRouteSel.setAllCaps(false);
        btnRouteSel.setTextSize(11);
        btnRouteSel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int n = entry.map.attackRoutes(view.getRouteGroup()).size();
                if (n == 0) { info.setText("Grup ini belum punya route. Ketuk sel di peta atau tekan + Route."); return; }
                view.setRouteSel((view.getRouteSel() + 1) % n);
                refreshToolLabels();
                info.setText("Route " + (view.getRouteSel() + 1) + " dari " + n + " dipilih.");
            }
        });
        palette.addView(btnRouteSel, new LinearLayout.LayoutParams(dp(120), LinearLayout.LayoutParams.WRAP_CONTENT));

        Button add = new Button(this);
        add.setAllCaps(false);
        add.setTextSize(11);
        add.setText("+ Route");
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                AowMap m = entry.map;
                int g = view.getRouteGroup();
                List<List<int[]>> rs = m.attackRoutes(g);
                if (!m.scriptEditable()) { info.setText("Data route serang peta ini tidak dikenali"); return; }
                if (rs.size() >= AowMap.MAX_ROUTES) { info.setText("Grup " + g + " sudah punya " + AowMap.MAX_ROUTES + " route (batas game)."); return; }
                view.checkpoint();
                rs.add(new ArrayList<int[]>());
                String err = m.setAttackRoutes(g, rs);
                if (err != null) { view.discardCheckpoint(); info.setText(err); return; }
                view.reload();
                view.setRouteSel(rs.size() - 1);
                refreshToolLabels();
                info.setText("Route " + rs.size() + " dibuat. Ketuk sel di peta untuk menambah titik.");
            }
        });
        palette.addView(add, new LinearLayout.LayoutParams(dp(90), LinearLayout.LayoutParams.WRAP_CONTENT));

        Button del = new Button(this);
        del.setAllCaps(false);
        del.setTextSize(11);
        del.setText("Hapus route");
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                AowMap m = entry.map;
                int g = view.getRouteGroup(), i = view.getRouteSel();
                List<List<int[]>> rs = m.attackRoutes(g);
                if (i >= rs.size()) { info.setText("Tidak ada route yang dipilih."); return; }
                view.checkpoint();
                rs.remove(i);
                String err = m.setAttackRoutes(g, rs);
                if (err != null) { view.discardCheckpoint(); info.setText(err); return; }
                view.reload();
                refreshToolLabels();
                info.setText("Route " + (i + 1) + " grup " + g + " dihapus (" + rs.size() + " route tersisa).");
            }
        });
        palette.addView(del, new LinearLayout.LayoutParams(dp(110), LinearLayout.LayoutParams.WRAP_CONTENT));

        Button clear = new Button(this);
        clear.setAllCaps(false);
        clear.setTextSize(11);
        clear.setText("Kosongkan grup");
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                AowMap m = entry.map;
                int g = view.getRouteGroup();
                if (m.attackRoutes(g).isEmpty()) { info.setText("Grup " + g + " sudah kosong."); return; }
                view.checkpoint();
                String err = m.setAttackRoutes(g, new ArrayList<List<int[]>>());
                if (err != null) { view.discardCheckpoint(); info.setText(err); return; }
                view.reload();
                refreshToolLabels();
                info.setText("Semua route grup " + g + " dihapus. Grup tanpa route tidak pernah menyerang.");
            }
        });
        palette.addView(clear, new LinearLayout.LayoutParams(dp(120), LinearLayout.LayoutParams.WRAP_CONTENT));
        refreshToolLabels();
    }

    private void buildScriptPalette() {
        btnScriptList = new Button(this);
        btnScriptList.setAllCaps(false);
        btnScriptList.setTextSize(11);
        btnScriptList.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showScriptList(); } });
        palette.addView(btnScriptList, new LinearLayout.LayoutParams(dp(170), LinearLayout.LayoutParams.WRAP_CONTENT));
        Button add = new Button(this);
        add.setAllCaps(false);
        add.setTextSize(11);
        add.setText("Tambah event");
        add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { newEventDialog(entry.map.width / 2, entry.map.height / 2); } });
        palette.addView(add, new LinearLayout.LayoutParams(dp(120), LinearLayout.LayoutParams.WRAP_CONTENT));
        refreshToolLabels();
    }

    private void buildZonePalette() {
        btnZoneList = new Button(this);
        btnZoneList.setAllCaps(false);
        btnZoneList.setTextSize(11);
        btnZoneList.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showZoneList(); } });
        palette.addView(btnZoneList, new LinearLayout.LayoutParams(dp(170), LinearLayout.LayoutParams.WRAP_CONTENT));
        Button add = new Button(this);
        add.setAllCaps(false);
        add.setTextSize(11);
        add.setText("Tambah zona");
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                AowMap m = entry.map;
                if (!m.scriptEditable()) { toast("Data zona AI peta ini tidak dikenali"); return; }
                int x = Math.max(0, m.width / 2 - 4), y = Math.max(0, m.height / 2 - 4);
                view.selectZone(-1);
                zoneDialog(-1, new int[]{0, 0, x, y, Math.min(8, m.width - x), Math.min(8, m.height - y)});
            }
        });
        palette.addView(add, new LinearLayout.LayoutParams(dp(120), LinearLayout.LayoutParams.WRAP_CONTENT));
        refreshToolLabels();
    }

    /** Every AI zone in one list: tap one to edit it. */
    private void showZoneList() {
        final AowMap m = entry.map;
        if (!m.scriptEditable()) { toast("Data zona AI peta ini tidak dikenali"); return; }
        final List<int[]> zs = m.aiZones();
        if (zs.isEmpty()) {
            Toast.makeText(this, "Peta ini belum punya zona AI. Ketuk sel di peta atau Tambah zona.", Toast.LENGTH_LONG).show();
            return;
        }
        CharSequence[] items = new CharSequence[zs.size()];
        for (int i = 0; i < zs.size(); i++) items[i] = zoneLabel(i, zs.get(i));
        new AlertDialog.Builder(this)
                .setTitle("Zona AI (" + zs.size() + ")")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        view.selectZone(which);
                        zoneDialog(which, zs.get(which));
                    }
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    /** Keeps the counters on the path / script palette buttons current. */
    private void refreshToolLabels() {
        if (mode == MapView.PATH) {
            for (int g = 0; g < 3; g++) {
                Button b = pathBtns[g];
                if (b == null) continue;
                boolean sel = g == view.getPathGroup();
                b.setText("Grup " + g + " (" + entry.map.attackPath(g).size() + "/" + AowMap.MAX_PATH_POINTS + ")");
                b.setBackgroundColor(sel ? PATH_COLORS[g] : 0xFFCCCCCC);
                b.setTextColor(sel ? Color.WHITE : Color.BLACK);
            }
        } else if (mode == MapView.ROUTE) {
            for (int g = 0; g < 3; g++) {
                Button b = routeBtns[g];
                if (b == null) continue;
                boolean sel = g == view.getRouteGroup();
                b.setText("Grup " + g + " (" + entry.map.attackRoutes(g).size() + "/" + AowMap.MAX_ROUTES + ")");
                b.setBackgroundColor(sel ? ROUTE_COLORS[g] : 0xFFCCCCCC);
                b.setTextColor(sel ? Color.WHITE : Color.BLACK);
            }
            if (btnRouteSel != null) {
                List<List<int[]>> rs = entry.map.attackRoutes(view.getRouteGroup());
                int pts = 0;
                for (List<int[]> r : rs) pts += r.size();
                btnRouteSel.setText(rs.isEmpty() ? "Route -" : "Route " + (view.getRouteSel() + 1) + "/" + rs.size()
                        + " (" + (view.getRouteSel() < rs.size() ? rs.get(view.getRouteSel()).size() : 0) + " titik)");
            }
        } else if (mode == MapView.SCRIPT && btnScriptList != null) {
            btnScriptList.setText("Daftar Script (" + entry.map.script().size() + "/" + AowMap.MAX_EVENTS + ")");
        } else if (mode == MapView.ZONE && btnZoneList != null) {
            btnZoneList.setText("Daftar zona (" + entry.map.aiZones().size() + ")");
        }
    }

    private void showScriptList() {
        final AowMap m = entry.map;
        if (!m.scriptEditable()) { Toast.makeText(this, "Script Map ini tidak dikenali", Toast.LENGTH_LONG).show(); return; }
        final List<int[]> ev = m.script();
        CharSequence[] items = new CharSequence[ev.size()];
        for (int i = 0; i < ev.size(); i++) {
            int[] e = ev.get(i);
            items[i] = "#" + (i + 1) + "  op " + e[0] + "  (" + e[1] + "," + e[2] + ")  a=" + e[3] + "  jeda=" + e[4] + "  grup=" + e[5];
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("Script Map (" + ev.size() + "/" + AowMap.MAX_EVENTS + ")");
        if (ev.isEmpty()) {
            b.setMessage("Belum ada event.");
        } else {
            b.setItems(items, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    saveScriptScroll(((AlertDialog) d).getListView());   // before the list goes away
                    List<int[]> now = m.script();
                    if (which < now.size()) showEventDialog(which, now.get(which), true);
                }
            });
        }
        b.setPositiveButton("Tambah di akhir", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) { newEventDialog(m.width / 2, m.height / 2, true); }
        });
        b.setNegativeButton("Tutup", null);
        final AlertDialog dlg = b.create();
        // remember the scroll position whenever the list closes (item tapped, Tutup, Tambah, back)
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) { saveScriptScroll(dlg.getListView()); }
        });
        dlg.show();
        final ListView lv = dlg.getListView();
        if (lv != null && !ev.isEmpty()) {
            final int pos = Math.max(0, Math.min(scriptListPos, ev.size() - 1)), top = scriptListTop;
            lv.setSelectionFromTop(pos, top);
            lv.post(new Runnable() { public void run() { lv.setSelectionFromTop(pos, top); } });   // again once laid out
        }
    }

    /** Remembers the first visible row of the Script Map list and how far it is scrolled. */
    private void saveScriptScroll(ListView lv) {
        if (lv == null || lv.getChildCount() == 0) return;
        scriptListPos = lv.getFirstVisiblePosition();
        scriptListTop = lv.getChildAt(0).getTop() - lv.getPaddingTop();
    }

    private void newEventDialog(int x, int y) { newEventDialog(x, y, false); }

    /** fromList: opened from the Script Map list, so the list comes back when the dialog closes. */
    private void newEventDialog(int x, int y, boolean fromList) {
        if (entry.map.script().size() >= AowMap.MAX_EVENTS) {
            Toast.makeText(this, "Batas " + AowMap.MAX_EVENTS + " event script tercapai", Toast.LENGTH_LONG).show();
            if (fromList) showScriptList();
            return;
        }
        showEventDialog(-1, new int[]{27, x, y, 32, 0, 0}, fromList);
    }

    @Override
    public void onScriptCell(int x, int y) {
        if (pickDialog != null) { finishPick(x, y); return; }
        final AowMap m = entry.map;
        if (!m.scriptEditable()) { Toast.makeText(this, "Script Map ini tidak dikenali", Toast.LENGTH_LONG).show(); return; }
        final List<int[]> ev = m.script();
        final ArrayList<Integer> here = new ArrayList<Integer>();
        for (int i = 0; i < ev.size(); i++) {
            int[] e = ev.get(i);
            if (MapView.eventHasPlace(e) && e[1] == x && e[2] == y) here.add(i);
        }
        if (here.isEmpty()) { newEventDialog(x, y); return; }
        if (here.size() == 1) { view.selectEvent(here.get(0)); showEventDialog(here.get(0), ev.get(here.get(0))); return; }
        CharSequence[] items = new CharSequence[here.size()];
        for (int k = 0; k < here.size(); k++) {
            int i = here.get(k);
            items[k] = "#" + (i + 1) + "  op " + ev.get(i)[0] + "  a=" + ev.get(i)[3] + "  grup=" + ev.get(i)[5];
        }
        new AlertDialog.Builder(this)
                .setTitle("Event di x=" + x + " y=" + y)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        int i = here.get(which);
                        view.selectEvent(i);
                        showEventDialog(i, ev.get(i));
                    }
                })
                .setNeutralButton("Event baru di sini", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        newEventDialog(ev.get(here.get(0))[1], ev.get(here.get(0))[2]);
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /** Hides the event dialog so the person can tap a map cell; the tap fills X and Y (see finishPick). */
    private void startPick(AlertDialog dlg, EditText fX, EditText fY) {
        if (dlg == null) return;
        pickDialog = dlg; pickX = fX; pickY = fY;
        dlg.hide();
        info.setText("Ketuk sel di peta untuk mengisi X,Y event (tombol Back = batal)");
        toast("Ketuk sel di peta");
    }

    private void finishPick(int x, int y) {
        AlertDialog dlg = pickDialog;
        EditText fx = pickX, fy = pickY;
        pickDialog = null; pickX = null; pickY = null;
        fx.setText(String.valueOf(x));
        fy.setText(String.valueOf(y));
        info.setText("X=" + x + " Y=" + y + " dipilih.");
        dlg.show();
    }

    /** Leaves pick mode without changing X / Y and brings the event dialog back. */
    private void cancelPick() {
        AlertDialog dlg = pickDialog;
        pickDialog = null; pickX = null; pickY = null;
        if (dlg != null) dlg.show();
    }

    /** Add (index = -1) or edit one script event. The script runs strictly in order, so the position matters. */
    private void showEventDialog(final int index, int[] e0) { showEventDialog(index, e0, false); }

    /** fromList: the dialog was opened from the Script Map list; Terapkan, Batal and Hapus then return to that list. */
    private void showEventDialog(final int index, int[] e0, final boolean fromList) {
        final AowMap m = entry.map;
        final int n = m.script().size();
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        TextView hint = new TextView(this);
        hint.setText("Script berjalan berurutan: tiap event menunggu (Jeda x 10 tik) sesudah event sebelumnya. "
                + "Ketuk Op, A, dan Grup untuk memilih dari daftar angka dan namanya. "
                + "Yang bertanda \"arti belum dipastikan\" belum diketahui fungsinya, ubah dengan hati-hati.");
        hint.setTextSize(12);
        form.addView(hint);
        final ChoiceField fOp = new ChoiceField(this, form, "Op (ketuk untuk memilih)", "Pilih Op", e0[0],
                MapScript.OP_MIN, MapScript.OP_MAX, false, new ChoiceField.Source() {
            public int[] values() {
                int[] r = new int[MapScript.OP_MAX - MapScript.OP_MIN + 1];
                for (int i = 0; i < r.length; i++) r[i] = MapScript.OP_MIN + i;
                return r;
            }
            public String label(int v) { return MapScript.opMenuLabel(v); }
        });
        final EditText fX = numField(form, "X", e0[1]);
        final EditText fY = numField(form, "Y", e0[2]);
        final AlertDialog[] self = new AlertDialog[1];
        Button pick = new Button(this);
        pick.setText("Pilih X,Y dari peta");
        pick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startPick(self[0], fX, fY); }
        });
        form.addView(pick);
        // Op 27: what A spawns depends on the side, i.e. on the Grup field that is created below
        final ChoiceField[] grp = new ChoiceField[1];
        final int group0 = e0[5];
        final ChoiceField fA = new ChoiceField(this, form, "A (ketuk untuk memilih: kode unit / parameter)", "Pilih A", e0[3],
                0, 255, true, new ChoiceField.Source() {
            private int group() { return grp[0] != null ? grp[0].get() : group0; }
            public int[] values() { return MapScript.aValues(fOp.get(), m); }
            public String label(int v) { return MapScript.aLabel(fOp.get(), v, group(), m); }
        });
        fOp.setOnChange(new Runnable() { public void run() { fA.refresh(); } });
        final EditText fB = numField(form, "Jeda (x10 tik)", e0[4]);
        final ChoiceField fG = new ChoiceField(this, form, "Grup (ketuk untuk memilih)", "Pilih Grup", e0[5],
                0, 255, true, new ChoiceField.Source() {
            public int[] values() { return MapScript.groupValues(); }
            public String label(int v) { return MapScript.groupLabel(v); }
        });
        grp[0] = fG;
        fG.setOnChange(new Runnable() { public void run() { fA.refresh(); } });
        final int maxPos = index < 0 ? n + 1 : n;
        final EditText fPos = numField(form, "Urutan (1-" + maxPos + ")", index < 0 ? n + 1 : index + 1);
        ScrollView sv = new ScrollView(this);
        sv.addView(form);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(index < 0 ? "Event script baru" : "Event #" + (index + 1) + ": " + MapScript.opName(e0[0]))
                .setView(sv)
                .setPositiveButton("Terapkan", null)      // real handler is set after show(): the form stays open when something is refused
                .setNegativeButton("Batal", null);
        if (index >= 0) {
            b.setNeutralButton("Hapus", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    List<int[]> ev = m.script();
                    if (index >= ev.size()) return;
                    ev.remove(index);
                    view.checkpoint();
                    String err = m.setScript(ev);
                    if (err != null) { view.discardCheckpoint(); toast(err); return; }
                    view.reload();
                    view.selectEvent(-1);
                    refreshToolLabels();
                    info.setText("Event #" + (index + 1) + " dihapus.");
                }
            });
        }
        final AlertDialog dlg = b.create();
        self[0] = dlg;
        if (fromList) {
            dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
                public void onDismiss(DialogInterface d) { showScriptList(); }
            });
        }
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View btn) {
                final int[] v = {fOp.get(), num(fX, 0), num(fY, 0), fA.get(), num(fB, 0), fG.get()};
                final int pos = num(fPos, maxPos);
                if (v[0] < 20 || v[0] > 39) { toast("Op harus 20-39"); return; }
                for (int k = 1; k < 6; k++) if (v[k] < 0 || v[k] > 255) { toast("X, Y, A, Jeda, Grup harus 0-255"); return; }
                if ((v[0] == 27 || v[0] == 24) && (v[1] >= m.width || v[2] >= m.height)) { toast("Posisi di luar peta"); return; }
                if (pos < 1 || pos > maxPos) { toast("Urutan harus 1-" + maxPos); return; }
                final int j = pos - 1;
                boolean occupied = index < 0 ? j < n : j != index;
                if (!occupied) { commitEvent(dlg, m, index, v, j, false); return; }

                // the chosen Urutan already belongs to another event: ask what to do with it
                List<int[]> now = m.script();
                int[] other = now.get(j);
                String who = "Event #" + pos + " saat ini: op " + other[0] + " (" + other[1] + "," + other[2] + ") a=" + other[3] + ".\n\n";
                String msg;
                if (index >= 0) {
                    msg = who + "GANTI = tukar tempat: event #" + pos + " pindah ke #" + (index + 1) + ", event ini jadi #" + pos + ". Urutan lain tidak berubah.\n\n"
                            + "GESER = event ini jadi #" + pos + ", event lain ikut bergeser: "
                            + (j < index ? "#" + pos + " dan seterusnya sampai #" + index + " jadi +1."
                                         : "#" + (index + 2) + " sampai #" + pos + " jadi -1.");
                } else {
                    msg = who + "GANTI = event #" + pos + " yang lama dihapus, diganti event baru ini.\n\n"
                            + "GESER = event baru disisipkan di #" + pos + ", event #" + pos + " dan seterusnya jadi +1.";
                }
                new AlertDialog.Builder(EditorActivity.this)
                        .setTitle("Urutan " + pos + " sudah dipakai")
                        .setMessage(msg)
                        .setPositiveButton("Geser", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d2, int w2) { commitEvent(dlg, m, index, v, j, false); }
                        })
                        .setNegativeButton("Ganti", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d2, int w2) { commitEvent(dlg, m, index, v, j, true); }
                        })
                        .setNeutralButton("Batal", null)
                        .show();
            }
        });
    }

    /**
     * Writes an edited / new script event at 0-based position {@code j}. index = -1 for a new event.
     * Without {@code swap}: the event is inserted at j and the others shift (Geser). With {@code swap}: an edited event
     * trades places with the event at j (Ganti); a new event replaces the event at j.
     */
    private void commitEvent(AlertDialog dlg, AowMap m, int index, int[] v, int j, boolean swap) {
        List<int[]> ev = m.script();
        if (index < 0) {
            if (swap && j < ev.size()) ev.set(j, v); else ev.add(Math.min(j, ev.size()), v);
        } else if (index >= ev.size()) {
            toast("Event sudah berubah, buka lagi dari daftar script");
            return;
        } else if (j == index) {
            ev.set(index, v);
        } else if (swap) {
            int[] other = ev.get(j);
            ev.set(index, other);
            ev.set(j, v);
        } else {
            ev.remove(index);
            ev.add(j, v);
        }
        view.checkpoint();
        String err = m.setScript(ev);
        if (err != null) { view.discardCheckpoint(); toast(err); return; }
        view.reload();
        view.selectEvent(j);
        refreshToolLabels();
        info.setText(MapView.describeEvent(j, v));
        dlg.dismiss();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    // ------------------------------------------------------------------ listrik

    @Override
    public void onMapChanged() { cekListrik(); }

    /**
     * Memberi notifikasi saat listrik sebuah sisi habis (pembangkit lebih kecil dari pemakaian) dan saat kembali cukup.
     * Hanya notifikasi: bangunan tetap bisa dipasang dan tidak dikunci.
     */
    private void cekListrik() {
        if (view == null || view.getMap() == null) return;
        AowMap cur = view.getMap();
        for (int side = 0; side <= 1; side++) {
            int[] pw = Power.balance(cur, side);
            boolean habis = pw[0] < pw[1];
            if (habis == listrikHabis[side]) continue;
            listrikHabis[side] = habis;
            String pihak = side == 0 ? "Pemain" : "Musuh";
            if (habis) {
                toast("Listrik " + pihak + " habis: pembangkit " + pw[0] + ", pemakaian " + pw[1]
                        + " (kurang " + (pw[1] - pw[0]) + "). Bangunan tetap bisa dipasang.");
            } else {
                toast("Listrik " + pihak + " cukup lagi: pembangkit " + pw[0] + ", pemakaian " + pw[1] + ".");
            }
        }
        if (title != null) updateTitle();   // the warning line stays on the title until power is enough
    }

    /** Writes the current map as a raw map file (same bytes the JAR would contain for it). */
    private void exportMap() {
        if (ccIdx >= 0) {                      // misi campaign: tidak ada file, tulis byte peta kembali ke misi
            boolean ok = saveToMission();
            if (closeAfterExport) {
                closeAfterExport = false;
                if (ok) closeEditor();
            }
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        i.putExtra(Intent.EXTRA_TITLE, entry.file);
        startActivityForResult(i, REQ_EXPORT);
    }

    /** PNG: menyimpan seluruh gambar map sesuai tampilan aktif (lapisan ID / Unit / Route / Zone / Script yang menyala ikut tergambar). */
    private void exportPng() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/png");
        String base = entry.name == null ? "map" : entry.name.replaceAll("[^\\p{L}\\p{N} ._-]", "").trim();
        if (base.length() == 0) base = "map";
        i.putExtra(Intent.EXTRA_TITLE, base + ".png");
        startActivityForResult(i, REQ_PNG);
    }

    private void writePng(final Uri uri) {
        final android.graphics.Bitmap bmp = view.renderFull(12000000L);   // digambar di UI thread (cat dipakai bersama), dikompres di thread lain
        if (bmp == null) { toast("Gagal membuat gambar PNG (memori kurang)."); return; }
        new Thread(new Runnable() {
            public void run() {
                String msg;
                try {
                    OutputStream out = getContentResolver().openOutputStream(uri);
                    try {
                        if (!bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("kompres PNG gagal");
                    } finally {
                        out.close();
                    }
                    msg = "PNG tersimpan (" + bmp.getWidth() + "x" + bmp.getHeight() + " px).";
                } catch (Exception ex) {
                    msg = "Gagal menyimpan PNG: " + ex;
                }
                bmp.recycle();
                final String m = msg;
                runOnUiThread(new Runnable() { public void run() { toast(m); } });
            }
        }).start();
    }

    /** Proyek sumber gambar dan tabel blokir: untuk misi campaign, JAR yang dibuka bila ada (mod boleh mengganti gambar). */
    private JarProject gameSource() {
        return (ccIdx >= 0 && Session.project != null) ? Session.project : project;
    }

    /** The game's walkability tables: from the opened jar, else the copies bundled with the app. */
    private Passability passability() {
        return Session.passability(gameSource());
    }

    /**
     * Menulis byte peta yang sedang diedit kembali ke misi Custom Campaign (ccIdx). Ukuran di atas batas game tetap
     * disimpan (agar kerja tidak hilang) tetapi diberi peringatan; layar Custom Campaign menandainya merah dan
     * penulisan ke JAR menolaknya. Mengembalikan false bila gagal.
     */
    private boolean saveToMission() {
        aowtool.CustomCampaign cc = Session.campaign;
        if (cc == null || ccIdx < 0 || ccIdx >= cc.size()) { toast("Misi tidak ditemukan; perubahan tidak tersimpan."); return false; }
        byte[] bytes;
        try {
            bytes = mapBytes();
        } catch (RuntimeException ex) {
            toast("Gagal menyiapkan map: " + ex);
            return false;
        }
        cc.missions.get(ccIdx).setMapFile(bytes);
        cc.dirty = true;
        savedSnapshot = bytes;
        int len = bytes.length - 2;
        if (len > aowtool.CustomCampaign.MAX_MAP_LEN)
            toast("Misi " + (ccIdx + 1) + " tersimpan, tetapi peta " + len + " B melebihi batas "
                    + aowtool.CustomCampaign.MAX_MAP_LEN + " B. Kurangi objek/bangunan/skrip sebelum menulis ke JAR.");
        else
            toast("Misi " + (ccIdx + 1) + " tersimpan (" + len + "/" + aowtool.CustomCampaign.MAX_MAP_LEN + " B).");
        return true;
    }

    private byte[] mapBytes() {
        Passability pass = passability();
        if (pass != null) entry.map.syncPassability(pass);
        return entry.map.toBytes();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PNG) {
            if (res == RESULT_OK && data != null && data.getData() != null) writePng(data.getData());
            return;
        }
        if (req != REQ_EXPORT) return;
        if (res != RESULT_OK || data == null || data.getData() == null) { closeAfterExport = false; return; }
        final Uri uri = data.getData();
        final byte[] bytes;
        try {
            bytes = mapBytes();
        } catch (RuntimeException ex) {
            toast("Gagal menyiapkan map: " + ex);
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                String msg;
                try {
                    OutputStream out = getContentResolver().openOutputStream(uri);
                    out.write(bytes);
                    out.close();
                    savedSnapshot = bytes;
                    msg = "File map tersimpan (" + bytes.length + " byte).";
                    if (closeAfterExport) {
                        closeAfterExport = false;
                        runOnUiThread(new Runnable() { public void run() { closeEditor(); } });
                    }
                } catch (Exception ex) {
                    closeAfterExport = false;
                    msg = "Gagal menyimpan file map: " + ex;
                }
                final String m = msg;
                runOnUiThread(new Runnable() { public void run() { toast(m); } });
            }
        }).start();
    }

    // ------------------------------------------------------------------ random generator

    private CheckBox check(LinearLayout parent, String label, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setChecked(on);
        parent.addView(c);
        return c;
    }

    /** A labelled slider min..max; read it back with value(bar, min). */
    private SeekBar slider(LinearLayout parent, final String label, final String unit, final int min, int max, int value) {
        final TextView tv = new TextView(this);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(Math.max(min, Math.min(max, value)) - min);
        tv.setText(label + ": " + (bar.getProgress() + min) + unit);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                tv.setText(label + ": " + (progress + min) + unit);
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        parent.addView(tv);
        parent.addView(bar);
        return bar;
    }

    private static int value(SeekBar bar, int min) { return bar.getProgress() + min; }

    private RadioButton[] choices(LinearLayout parent, String[] labels, int selected) {
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton[] out = new RadioButton[labels.length];
        for (int i = 0; i < labels.length; i++) {
            out[i] = new RadioButton(this);
            out[i].setId(View.generateViewId());
            out[i].setText(labels[i]);
            group.addView(out[i]);
        }
        group.check(out[selected].getId());
        parent.addView(group);
        return out;
    }

    /** An indented block of settings that is only visible while its check box is on. */
    private LinearLayout section(LinearLayout parent, CheckBox owner) {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), 0, 0, dp(6));
        box.setVisibility(owner.isChecked() ? View.VISIBLE : View.GONE);
        owner.setTag(box);                                // a later listener on the same checkbox must keep toggling the section
        owner.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) { box.setVisibility(on ? View.VISIBLE : View.GONE); }
        });
        parent.addView(box);
        return box;
    }

    private void randomDialog() {
        final Passability pass = passability();
        if (pass == null) { toast("JAR ini tidak punya data d0/ml, fitur acak tidak bisa dipakai"); return; }
        if (!entry.map.structured) { toast("Format peta ini tidak dikenali"); return; }
        final int[] visible = view.visibleCells();
        RandomGen.Options last = genLast;
        if (last == null) {
            last = new RandomGen.Options();
            last.objects = true;
            int enemy = entry.map.countOwner(1);
            if (enemy > 0) last.buildingCount = enemy;
        }

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), 0);
        TextView hint = new TextView(this);
        hint.setText("Centang yang mau diacak. Titik spawn unit dan area yang tadinya tersambung dijaga tetap bisa dilewati. "
                + "Hasilnya bisa dibatalkan dengan Undo.");
        hint.setTextSize(12);
        form.addView(hint);

        final CheckBox cDesigned = check(form, "Tata letak terencana (seperti peta buatan tangan)", last.designed);
        TextView designedHint = new TextView(this);
        designedHint.setText("Merencanakan jalan antar basis, hutan berumpun, dan bangunan berbaris. River: sungai dengan tempat "
                + "menyeberang, kolam, dan punggung batu. Mountain: bingkai dan punggung gunung, danau berbingkai gunung, "
                + "lembah dengan jalan rapi. Forest: serba hijau, rumpun-rumpun pohon tersebar merata di seluruh peta dengan celah sempit berkelok, pesisir dan danau, "
                + "padang terbuka di sekitar basis. Desert: pasir coklat, punggung batu, pohon mati jarang, oasis kecil. Matikan untuk acak murni seperti versi lama.");
        designedHint.setTextSize(12);
        designedHint.setPadding(dp(24), 0, 0, dp(6));
        form.addView(designedHint);
        final RadioButton[] layout = choices(form, new String[]{"River", "Mountain", "Forest", "Desert"}, last.layout);
        final CheckBox cSwitch = check(form, "Desert / Forest: pindah peta ke tileset 1 (tanah coklat besar)", genSwitch);
        for (RadioButton rb : layout) rb.setEnabled(cDesigned.isChecked());
        cDesigned.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) { for (RadioButton rb : layout) rb.setEnabled(on); }
        });

        final CheckBox cTerrain = check(form, "Terrain (rumput, tanah, air)", last.terrain);
        LinearLayout s1 = section(form, cTerrain);
        final SeekBar sWater = slider(s1, "Air", "%", 0, 40, last.water);
        final SeekBar sDirt = slider(s1, "Tanah", "%", 0, 40, last.dirt);

        final CheckBox cObjects = check(form, "Objek (hutan, gunung, pohon)", last.objects);
        LinearLayout s2 = section(form, cObjects);
        final SeekBar sForest = slider(s2, "Hutan", "%", 0, 80, last.forest);
        final SeekBar sRock = slider(s2, "Gunung / batu", "%", 0, 20, last.rock);
        final CheckBox cReplaceObj = check(s2, "Hapus objek lama dulu", last.replaceObjects);

        // The tileset switch only works for Desert and Forest with terrain and objects (old objects replaced); Undo brings the old tileset back.
        final Runnable switchState = new Runnable() {
            public void run() {
                boolean on = cDesigned.isChecked() && (layout[3].isChecked() || layout[2].isChecked()) && cTerrain.isChecked() && cObjects.isChecked() && cReplaceObj.isChecked();
                cSwitch.setEnabled(on);
            }
        };
        CompoundButton.OnCheckedChangeListener switchListener = new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) {
                if (b.getTag() instanceof View) ((View) b.getTag()).setVisibility(on ? View.VISIBLE : View.GONE);
                switchState.run();
            }
        };
        cDesigned.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) { for (RadioButton rb : layout) rb.setEnabled(on); switchState.run(); }
        });
        for (RadioButton rb : layout) rb.setOnCheckedChangeListener(switchListener);
        cTerrain.setOnCheckedChangeListener(switchListener);
        cObjects.setOnCheckedChangeListener(switchListener);
        cReplaceObj.setOnCheckedChangeListener(switchListener);
        switchState.run();

        final CheckBox cBuildings = check(form, "Bangunan", last.buildings);
        LinearLayout s3 = section(form, cBuildings);
        final RadioButton[] side = choices(s3, new String[]{"Pemain", "Musuh"}, last.side);
        final SeekBar sCount = slider(s3, "Jumlah", "", 1, AowMap.MAX_PER_OWNER, last.buildingCount);
        final CheckBox cReplaceBld = check(s3, "Ganti bangunan lama pihak ini (tembok tetap)", last.replaceBuildings);
        final CheckBox cEnemyTypes = check(s3, "Campur bangunan tipe pemain untuk musuh: Infantry Center, Vehicle Factory, Generator, Battle Bunker, Missile Turret (hanya sisi Musuh; produksi unit memakai patch produksi AI yang dipasang otomatis saat Simpan JAR)", last.enemyPlayerTypes);
        final CheckBox cVisible = check(s3, "Hanya di area yang terlihat di layar (x " + visible[0] + "-"
                + (visible[0] + visible[2] - 1) + ", y " + visible[1] + "-" + (visible[1] + visible[3] - 1) + ")", genVisibleOnly);

        final CheckBox cPaths = check(form, "Rally Point + Route musuh", last.paths);
        LinearLayout s4 = section(form, cPaths);
        TextView pathHint = new TextView(this);
        pathHint.setText("Titik ini tempat berkumpul unit baru dari Barracks/Factory musuh. Hanya grup yang punya Barracks/Factory yang diubah.");
        pathHint.setTextSize(12);
        s4.addView(pathHint);
        final SeekBar sPoints = slider(s4, "Titik per grup", "", 1, AowMap.MAX_PATH_POINTS, last.pathPoints);
        final RadioButton[] dist = choices(s4, new String[]{"Dekat", "Sedang", "Maju"}, last.pathDistance);

        TextView gapHint = new TextView(this);
        gapHint.setText("Bangunan dan titik kumpul pasukan musuh tidak ditaruh lebih dekat dari jarak ini ke bangunan dan spawn "
                + "pemain (0 = tanpa batas). Kalau areanya terlalu sempit, jarak diturunkan otomatis (paling rendah "
                + RandomGen.MIN_SAFE_GAP + " sel).");
        gapHint.setTextSize(12);
        gapHint.setPadding(0, dp(10), 0, 0);
        form.addView(gapHint);
        final SeekBar sGap = slider(form, "Jarak aman musuh dari pemain", " sel", 0, 40, last.safeGap);

        TextView seedLabel = new TextView(this);
        seedLabel.setText("Seed (kosongkan = acak baru; isi angka yang sama untuk hasil yang sama)");
        form.addView(seedLabel);
        final EditText fSeed = new EditText(this);
        fSeed.setInputType(InputType.TYPE_CLASS_NUMBER);
        form.addView(fSeed);

        ScrollView sv = new ScrollView(this);
        sv.addView(form);
        new AlertDialog.Builder(this)
                .setTitle("Acak peta")
                .setView(sv)
                .setPositiveButton("Acak", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        RandomGen.Options o = new RandomGen.Options();
                        o.designed = cDesigned.isChecked();
                        o.layout = layout[3].isChecked() ? RandomGen.Options.DESERT : layout[2].isChecked() ? RandomGen.Options.FOREST : layout[1].isChecked() ? RandomGen.Options.MOUNTAIN : RandomGen.Options.RIVER;
                        o.terrain = cTerrain.isChecked();
                        o.objects = cObjects.isChecked();
                        genSwitch = cSwitch.isChecked();
                        o.switchTileset = cSwitch.isEnabled() && genSwitch;
                        o.buildings = cBuildings.isChecked();
                        o.paths = cPaths.isChecked();
                        o.water = value(sWater, 0);
                        o.dirt = value(sDirt, 0);
                        o.forest = value(sForest, 0);
                        o.rock = value(sRock, 0);
                        o.replaceObjects = cReplaceObj.isChecked();
                        o.side = side[0].isChecked() ? 0 : 1;
                        o.buildingCount = value(sCount, 1);
                        o.replaceBuildings = cReplaceBld.isChecked();
                        o.enemyPlayerTypes = cEnemyTypes.isChecked();
                        o.pathPoints = value(sPoints, 1);
                        o.pathDistance = dist[0].isChecked() ? 0 : dist[2].isChecked() ? 2 : 1;
                        o.safeGap = value(sGap, 0);
                        genVisibleOnly = cVisible.isChecked();
                        if (o.buildings && genVisibleOnly) {
                            if (visible[2] < 5 || visible[3] < 5) { toast("Area yang terlihat terlalu kecil, perkecil zoom dulu"); return; }
                            o.area = visible;
                        }
                        String s = fSeed.getText().toString().trim();
                        o.seed = new Random().nextInt(1000000);
                        if (s.length() > 0) {
                            try { o.seed = Long.parseLong(s); } catch (NumberFormatException e) { toast("Seed terlalu besar"); return; }
                        }
                        genLast = o;
                        runRandom(o, pass);
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /** Generates on a copy off the UI thread, then applies the result as one undo step. */
    private void runRandom(final RandomGen.Options o, final Passability pass) {
        final AowMap work = entry.map.copy();
        final AowMap spare = o.terrain ? entry.map.copy() : null;   // second try when the first result is too big for the game
        final int tilesetBefore = entry.map.tileset;
        final AlertDialog busy = new AlertDialog.Builder(this).setMessage("Mengacak peta...").setCancelable(false).show();
        new Thread(new Runnable() {
            public void run() {
                String report = null, error = null, note = "";
                AowMap result = work;
                try {
                    report = RandomGen.generate(work, pass, o);
                    // Terrain makes almost one run per cell (about 2 bytes each); a big map can pass the game's buffer (20000 bytes) and
                    // the game then loses the script, zones and briefing. Try again with look-alike ground tiles merged (same seed, same layout).
                    if (spare != null && work.toBytes().length > AowMap.MAX_FILE_BYTES) {
                        o.compactTiles = true;
                        try {
                            report = RandomGen.generate(spare, pass, o);
                            result = spare;
                            note = "\nTile rumput/tanah sejenis digabung supaya peta muat di batas game.";
                        } finally {
                            o.compactTiles = false;
                        }
                    }
                    int size = result.toBytes().length;
                    if (size > AowMap.MAX_FILE_BYTES)
                        note += "\nPERINGATAN: ukuran peta " + size + " byte, melewati batas game " + AowMap.MAX_FILE_BYTES
                                + " byte. Kurangi Hutan / Air / Tanah, lalu acak lagi.";
                } catch (IllegalStateException e) {
                    error = e.getMessage();
                } catch (RuntimeException e) {
                    error = e.toString();
                }
                final String ok = report, bad = error, extra = note;
                final AowMap done = result;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        busy.dismiss();
                        if (bad != null) {
                            info.setText("Gagal mengacak: " + bad);
                            toast("Gagal mengacak: " + bad);
                            return;
                        }
                        view.applyGenerated(done);
                        syncTileset();
                        if (entry.map.tileset != tilesetBefore) toast("Tileset peta diganti ke " + entry.map.tileset + ". Undo mengembalikannya.");
                        updateTitle();
                        refreshToolLabels();
                        cekListrik();
                        info.setText(ok + extra + "\nSeed " + o.seed + ". Tekan Undo untuk membatalkan, atau Acak lagi untuk hasil lain.");
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------------ building dialog

    private ScrollView scrolling(View content) {
        ScrollView sv = new ScrollView(this);
        sv.addView(content);
        return sv;
    }

    private EditText numField(LinearLayout parent, String label, int value) {
        TextView tv = new TextView(this);
        tv.setText(label);
        parent.addView(tv);
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setText(String.valueOf(value));
        et.setSelectAllOnFocus(true);
        parent.addView(et);
        return et;
    }

    private static int num(EditText et, int def) {
        try { return Integer.parseInt(et.getText().toString().trim()); } catch (NumberFormatException e) { return def; }
    }

    @Override
    public void onBuilding(final int index) {
        final AowMap m = entry.map;
        if (index < 0 || index >= m.buildings.size()) return;
        final int[] b = m.buildings.get(index);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        TextView hint = new TextView(this);
        hint.setText("Ketuk Tipe untuk memilih dari daftar. Grup AI 0-2 menentukan zona/gelombang AI yang memakai bangunan ini.");
        hint.setTextSize(12);
        form.addView(hint);
        final int dk = AowMap.displayKind(b);
        final int dg = AowMap.groupOf(b);
        final ChoiceField fKind = new ChoiceField(this, form, "Tipe (ketuk untuk memilih)", "Pilih Tipe", dk,
                0, 255, false, new ChoiceField.Source() {
            public int[] values() { return AowMap.PALETTE; }      // the same types as the Build+ palette
            public String label(int v) { return AowMap.kindMenuLabel(v); }
        });
        final EditText fX = numField(form, "X", b[1]);
        final EditText fY = numField(form, "Y", b[2]);
        final EditText fG = numField(form, "Grup AI (0-2)", dg);
        new AlertDialog.Builder(this)
                .setTitle((AowMap.isWall(b[0]) ? "Tembok #" : "Bangunan #") + index + "  " + AowMap.footprint(dk)[0] + "x" + AowMap.footprint(dk)[1])
                .setView(scrolling(form))
                .setPositiveButton("Terapkan", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int k = fKind.get(), x = num(fX, b[1]), y = num(fY, b[2]), g = num(fG, dg);
                        if (g < 0 || g > 2) { Toast.makeText(EditorActivity.this, "Grup AI harus 0-2", Toast.LENGTH_LONG).show(); return; }
                        boolean moved = k != dk || x != b[1] || y != b[2];
                        if (moved) {
                            String why = m.checkBuilding(k, x, y, index);
                            if (why != null) { Toast.makeText(EditorActivity.this, why, Toast.LENGTH_LONG).show(); return; }
                        }
                        if (!moved && g == dg) return;
                        view.checkpoint();
                        // a UI kind 100..114 is stored as kind 0..14 + the owner-flip flag in the group byte
                        b[0] = AowMap.realKind(k); b[1] = x; b[2] = y;
                        int flip = k == dk ? b[3] & AowMap.OWNER_FLIP : AowMap.isVirtual(k) ? AowMap.OWNER_FLIP : 0;
                        b[3] = g | flip;
                        view.select(index);
                        info.setText(MapView.describeBuilding(b));
                        cekListrik();
                    }
                })
                .setNeutralButton("Hapus", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        view.checkpoint();
                        m.buildings.remove(index);
                        view.select(-1);
                        updateTitle();
                        cekListrik();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ------------------------------------------------------------------ AI zone dialogs

    private static String zoneLabel(int i, int[] z) {
        return "#" + (i + 1) + "  Set " + z[0] + "  Grup " + z[1] + "  x=" + z[2] + " y=" + z[3] + "  " + z[4] + "x" + z[5];
    }

    @Override
    public void onZoneCell(final int x, final int y) {
        final AowMap m = entry.map;
        if (!m.scriptEditable()) { toast("Data zona AI peta ini tidak dikenali"); return; }
        final List<int[]> zs = m.aiZones();
        final ArrayList<Integer> here = new ArrayList<Integer>();
        for (int i = 0; i < zs.size(); i++) {
            int[] z = zs.get(i);
            if (x >= z[2] && x < z[2] + z[4] && y >= z[3] && y < z[3] + z[5]) here.add(i);
        }
        final int[] fresh = new int[]{0, 0, x, y, Math.min(8, m.width - x), Math.min(8, m.height - y)};
        if (here.isEmpty()) { view.selectZone(-1); zoneDialog(-1, fresh); return; }
        CharSequence[] items = new CharSequence[here.size() + 1];
        for (int k = 0; k < here.size(); k++) items[k] = zoneLabel(here.get(k), zs.get(here.get(k)));
        items[here.size()] = "+ Zona baru di x=" + x + " y=" + y;
        new AlertDialog.Builder(this)
                .setTitle("Zona AI di x=" + x + " y=" + y)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which >= here.size()) { view.selectZone(-1); zoneDialog(-1, fresh); return; }
                        int i = here.get(which);
                        view.selectZone(i);
                        zoneDialog(i, zs.get(i));
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /** Add (index < 0) or edit zone {set, group, x, y, w, h}; Hapus removes it. */
    private void zoneDialog(final int index, final int[] z0) {
        final AowMap m = entry.map;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        TextView hint = new TextView(this);
        hint.setText("Zona = area tempat AI memilih sel acak untuk menaruh bangunan baru atau pengganti. Tiap grup AI punya dua set zona "
                + "(set dipilih menurut kategori bangunan); peta bawaan umumnya memakai satu persegi di set 0 dan 1-3 persegi di set 1. "
                + "Maks " + AowMap.MAX_ZONES_PER_LIST + " zona per set dan grup; zona harus di dalam peta (" + m.width + "x" + m.height + ").");
        hint.setTextSize(12);
        form.addView(hint);
        final ChoiceField fSet = new ChoiceField(this, form, "Set (ketuk untuk memilih)", "Pilih Set", z0[0],
                0, 1, false, new ChoiceField.Source() {
            public int[] values() { return new int[]{0, 1}; }
            public String label(int v) { return "Set " + v + (v == 0 ? " (bawaan: satu persegi per grup)" : " (bawaan: 1-3 persegi per grup)"); }
        });
        final ChoiceField fGroup = new ChoiceField(this, form, "Grup AI (ketuk untuk memilih)", "Pilih Grup AI", z0[1],
                0, 2, false, new ChoiceField.Source() {
            public int[] values() { return new int[]{0, 1, 2}; }
            public String label(int v) { return "Grup " + v + (v == 0 ? " (merah)" : v == 1 ? " (kuning)" : " (biru)"); }
        });
        final EditText fX = numField(form, "X", z0[2]);
        final EditText fY = numField(form, "Y", z0[3]);
        final EditText fW = numField(form, "Lebar", z0[4]);
        final EditText fH = numField(form, "Tinggi", z0[5]);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(index < 0 ? "Zona AI baru" : "Zona AI " + zoneLabel(index, z0).split("  ")[0])
                .setView(scrolling(form))
                .setPositiveButton("Terapkan", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int[] nz = new int[]{fSet.get(), fGroup.get(), num(fX, z0[2]), num(fY, z0[3]), num(fW, z0[4]), num(fH, z0[5])};
                        List<int[]> zs = m.aiZones();
                        if (index >= 0 && index < zs.size()) zs.set(index, nz); else zs.add(nz);
                        view.checkpoint();
                        String err = m.setAiZones(zs);
                        if (err != null) { view.discardCheckpoint(); toast(err); return; }
                        view.reload();
                        List<int[]> now = m.aiZones();
                        int sel = -1;
                        for (int i = 0; i < now.size(); i++) if (java.util.Arrays.equals(now.get(i), nz)) sel = i;
                        view.selectZone(sel);
                        refreshToolLabels();
                        info.setText(sel >= 0 ? "Zona " + zoneLabel(sel, nz) : "Zona disimpan.");
                    }
                })
                .setNegativeButton("Batal", null);
        if (index >= 0) {
            b.setNeutralButton("Hapus", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    List<int[]> zs = m.aiZones();
                    if (index >= zs.size()) return;
                    zs.remove(index);
                    view.checkpoint();
                    String err = m.setAiZones(zs);
                    if (err != null) { view.discardCheckpoint(); toast(err); return; }
                    view.reload();
                    view.selectZone(-1);
                    refreshToolLabels();
                    info.setText("Zona #" + (index + 1) + " dihapus (" + zs.size() + " zona tersisa).");
                }
            });
        }
        b.show();
    }

    /** True when the map (or its name) differs from what the editor opened with, or from the last saved file in direct mode. */
    private boolean hasUnsavedEdits() {
        try {
            if (direct) {
                return savedSnapshot != null && !java.util.Arrays.equals(savedSnapshot, entry.map.toBytes());
            }
            if (Session.snapEntry != entry || Session.snapMap == null) return false;
            if (Session.snapName != null && !Session.snapName.equals(entry.name)) return true;
            return !java.util.Arrays.equals(Session.snapMap.toBytes(), entry.map.toBytes());
        } catch (RuntimeException ex) {
            return true;
        }
    }

    /** Forgets the opening snapshot and closes the editor. */
    private void closeEditor() {
        if (Session.snapEntry == entry) {
            Session.snapEntry = null;
            Session.snapMap = null;
            Session.snapName = null;
        }
        finish();
    }

    /** Throws away every edit made in this editor session (restores the map and name from the opening snapshot). */
    private void discardEdits() {
        if (!direct && Session.snapEntry == entry && Session.snapMap != null) {
            entry.map.restoreFrom(Session.snapMap);
            if (Session.snapName != null) entry.name = Session.snapName;
        }
    }

    /** Done: misi Custom Campaign langsung tersimpan ke daftar misi (tanpa tanya); selain itu sama dengan Back. */
    private void done() {
        if (ccIdx >= 0) {
            if (hasUnsavedEdits() && !saveToMission()) return;
            closeEditor();
            return;
        }
        leave();
    }

    /** Done / Back: when there are changes, ask whether to keep them instead of keeping them silently. */
    private void leave() {
        if (!hasUnsavedEdits()) { closeEditor(); return; }
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("Simpan perubahan?");
        if (ccIdx >= 0) {
            b.setMessage("Peta Misi " + (ccIdx + 1) + " sudah diubah. Simpan perubahan ke Custom Campaign?")
                    .setPositiveButton("Simpan", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { closeAfterExport = true; exportMap(); }
                    });
        } else if (direct) {
            b.setMessage("Perubahan di map ini belum disimpan sebagai file. Simpan sebelum keluar?")
                    .setPositiveButton("Simpan", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { closeAfterExport = true; exportMap(); }
                    });
        } else {
            b.setMessage("Map ini sudah diubah. Simpan perubahan ke proyek?")
                    .setPositiveButton("Simpan", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { closeEditor(); }
                    });
        }
        b.setNegativeButton("Buang", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { discardEdits(); closeEditor(); }
                })
                .setNeutralButton("Batal", null)
                .show();
    }

    @Override
    public void onBackPressed() {
        if (pickDialog != null) { cancelPick(); return; }
        leave();
    }

    private void rename() {
        final EditText et = new EditText(this);
        et.setText(entry.name);
        new AlertDialog.Builder(this)
                .setTitle("Nama map (maks 24, ASCII)")
                .setView(et)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        StringBuilder sb = new StringBuilder();
                        String s = et.getText().toString();
                        for (int i = 0; i < s.length() && sb.length() < 24; i++) {
                            char c = s.charAt(i);
                            sb.append(c >= 32 && c < 127 ? c : '?');
                        }
                        if (sb.toString().trim().length() > 0) entry.name = sb.toString().trim();
                        updateTitle();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    @Override
    public void onPick(int t) {
        tile = t;
        setMode(MapView.PAINT);
    }

    @Override
    public void onInfo(String text) {
        info.setText(text);
        updateTitle();
        refreshToolLabels();
    }
}
