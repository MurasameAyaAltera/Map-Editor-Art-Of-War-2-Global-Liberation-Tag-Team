package com.aowmaps;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewConfiguration;
import android.view.View;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import aowtool.AowMap;
import aowtool.MapScript;

/**
 * Pan/zoom view that paints the map with the game's own artwork (cells are 30x20 like in the game)
 * and lets you paint terrain, place decoration objects and place / move / delete / edit buildings.
 * Unit spawns of the map script can be shown as read-only markers. Falls back to flat colours when
 * the jar's art could not be decoded.
 */
public class MapView extends View {
    public static final int PAN = 0, PAINT = 1, OBJ_ADD = 2, OBJ_DEL = 3, PICK = 4,
            BLD_ADD = 5, BLD_DEL = 6, BLD_MOVE = 7, BLD_EDIT = 8,
            FILL = 9, ERASE = 10, PATH = 11, SCRIPT = 12, ROUTE = 13, ZONE = 14;
    public static final int MODE_COUNT = 15;

    public interface Listener {
        void onPick(int tile);
        void onInfo(String text);
        /** BLD_EDIT: the person tapped building {@code index} (already selected). */
        void onBuilding(int index);
        /** SCRIPT mode: the person tapped cell (x,y); the activity shows the add / edit dialog. */
        void onScriptCell(int x, int y);
        /** ZONE mode: the person tapped cell (x,y); the activity shows the zone list / dialog. */
        void onZoneCell(int x, int y);
        /** The map may have changed (after a touch): the activity checks power per side. */
        void onMapChanged();
    }

    private static final float ASPECT = 2f / 3f;      // cell height / width (20/30)
    private static final float MIN_CELL = 3f, MAX_CELL = 120f;
    private static final int MAX_BITMAP_CELLS = 7000;  // above this, tiles are drawn as their average colour
    private static final int PLAYER_COLOR = 0xFFBA68C8, ENEMY_COLOR = 0xFF66BB6A;   // purple player / green enemy (modded sprites)

    private AowMap map;
    private ArtCache art;
    private Listener listener;
    private int mode = PAN;
    private int tile = 0, objType = 0, bldKind = 0, bldGroup = 0;
    private boolean showUnits = false;
    private boolean showIds = false;                   // ID labels of buildings / objects / tiles already on the map
    private int selected = -1;                         // selected building index
    private int moving = -1, grabX, grabY;             // BLD_MOVE state
    private List<int[]> spawns = new ArrayList<int[]>();
    private int pathGroup = 0;                         // PATH mode (Rally Point): AI group whose waypoints are edited
    private int routeGroup = 0, routeSel = 0;          // ROUTE mode: AI group and the route (0-based) being edited
    private int selEvent = -1;                         // SCRIPT mode: event index to highlight
    /** Attack path waypoints {x,y} per AI group (iJ), and the script events {op,x,y,a,b,group}; see reload(). */
    private List<List<int[]>> paths = new ArrayList<List<int[]>>();
    private List<int[]> events = new ArrayList<int[]>();
    /** Attack-wave routes (bO/bM/bN): per AI group a list of routes, each a list of waypoints {x,y}. */
    private List<List<List<int[]>>> routes = new ArrayList<List<List<int[]>>>();
    private static final int[] ROUTE_COLORS = {0xFFE53935, 0xFFEC407A, 0xFF42A5F5};
    /** AI zones {set,group,x,y,w,h} (hC): where the AI places and rebuilds its buildings; see reload(). */
    private List<int[]> zones = new ArrayList<int[]>();
    private int selZone = -1;                          // ZONE mode: zone index to highlight
    private static final int[] ZONE_COLORS = {0xFFE53935, 0xFFFDD835, 0xFF42A5F5};   // group 0 / 1 / 2 (not purple / green)
    private static final int[] PATH_COLORS = {0xFFFFEE58, 0xFF26C6DA, 0xFFFF7043};   // not purple / green, so they never look like a side

    private float cell = 12f, offX = 0f, offY = 0f;    // cell = width of one cell in pixels
    private boolean fitted = false;
    private float lastX, lastY;
    private boolean multi = false;
    /**
     * One-finger action (build, paint, delete...) that has not run yet. It runs when the finger is lifted or has moved
     * past the touch slop; a second finger cancels it, so a two-finger pan / zoom never changes the map.
     */
    private boolean pending = false;
    private float downX, downY;
    private final float slop;

    private final Paint fill = new Paint();
    private final Paint line = new Paint();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint();
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint idBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint idTx = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint idOut = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect dst = new Rect();
    private final ArrayList<int[]> visible = new ArrayList<int[]>();
    private final ArrayList<int[]> visibleB = new ArrayList<int[]>();
    /** Wall zones {group,x,y,w,h} the game fills with walls; they are not in the building list. */
    private List<int[]> wallZones = new ArrayList<int[]>();
    private final Comparator<int[]> byRow = new Comparator<int[]>() {
        public int compare(int[] a, int[] b) { return a[2] != b[2] ? a[2] - b[2] : a[1] - b[1]; }
    };
    private final ScaleGestureDetector scaler;

    // Cached terrain + object layer: while the whole map fits in CACHE_MAX_PIX pixels it is painted once into a bitmap
    // and a pan only moves that bitmap (a pinch scales it), instead of drawing thousands of tile sprites every frame.
    private static final long CACHE_MAX_PIX = 4500000L;
    private static final int CACHE_PAD = 5;               // cells of margin: object sprites stick out of the map edge
    private Bitmap cache;
    private float cacheCell;
    private int cachePadX, cachePadY, cacheKey;
    private boolean cacheFailed = false;

    private static class Snap {
        int[] tiles;
        ArrayList<int[]> objs = new ArrayList<int[]>();
        ArrayList<int[]> blds = new ArrayList<int[]>();
        byte[] rest;
        boolean[] forced;
        int tileset;          // a generated Desert map can move to another tileset; Undo / Redo bring it back
    }
    private final ArrayList<Snap> undo = new ArrayList<Snap>();
    private final ArrayList<Snap> redo = new ArrayList<Snap>();

    public MapView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setColor(0x33000000);
        text.setColor(0xFFFFFFFF);
        text.setTextAlign(Paint.Align.CENTER);
        idTx.setColor(0xFFFFFFFF);
        idTx.setTextAlign(Paint.Align.CENTER);
        idTx.setFakeBoldText(true);
        idOut.setColor(0xFF000000);
        idOut.setTextAlign(Paint.Align.CENTER);
        idOut.setFakeBoldText(true);
        idOut.setStyle(Paint.Style.STROKE);
        dot.setColor(0xFFFFEB3B);
        box.setStyle(Paint.Style.STROKE);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float f = d.getScaleFactor();
                float nc = Math.max(MIN_CELL, Math.min(MAX_CELL, cell * f));
                f = nc / cell;
                offX = d.getFocusX() - (d.getFocusX() - offX) * f;
                offY = d.getFocusY() - (d.getFocusY() - offY) * f;
                cell = nc;
                invalidate();
                return true;
            }

            @Override
            public void onScaleEnd(ScaleGestureDetector d) { invalidate(); }   // rebuild the cached terrain layer at the final zoom
        });
    }

    public void setMap(AowMap m) {
        map = m;
        fitted = false;
        selected = -1;
        moving = -1;
        undo.clear();
        redo.clear();
        reload();
        requestLayout();
        invalidate();
    }

    /** Re-reads everything that lives in the map's script section (spawns, wall zones, attack paths, events). */
    public void reload() {
        spawns = map == null ? new ArrayList<int[]>() : map.spawns();
        wallZones = map == null ? new ArrayList<int[]>() : map.wallZones();
        paths = new ArrayList<List<int[]>>();
        for (int g = 0; g < 3; g++) paths.add(map == null ? new ArrayList<int[]>() : map.attackPath(g));
        events = map == null ? new ArrayList<int[]>() : map.script();
        zones = map == null ? new ArrayList<int[]>() : map.aiZones();
        if (selZone >= zones.size()) selZone = -1;
        routes = new ArrayList<List<List<int[]>>>();
        for (int g = 0; g < 3; g++) routes.add(map == null ? new ArrayList<List<int[]>>() : map.attackRoutes(g));
        if (routeSel >= routes.get(routeGroup).size()) routeSel = Math.max(0, routes.get(routeGroup).size() - 1);
        invalidate();
    }

    public void setPathGroup(int g) { pathGroup = Math.max(0, Math.min(2, g)); invalidate(); }
    public int getPathGroup() { return pathGroup; }
    public void setRouteGroup(int g) {
        routeGroup = Math.max(0, Math.min(2, g));
        routeSel = Math.max(0, Math.min(routeSel, routes.get(routeGroup).size() - 1));
        invalidate();
    }
    public int getRouteGroup() { return routeGroup; }
    public void setRouteSel(int i) { routeSel = Math.max(0, Math.min(i, Math.max(0, routes.get(routeGroup).size() - 1))); invalidate(); }
    public int getRouteSel() { return routeSel; }
    public void selectEvent(int i) { selEvent = i; invalidate(); }
    public void selectZone(int i) { selZone = i; invalidate(); }

    public AowMap getMap() { return map; }
    public int spawnCount() { return spawns.size(); }
    public void setArt(ArtCache a) { art = a; invalidate(); }
    public void setListener(Listener l) { listener = l; }
    public void setMode(int m) { mode = m; moving = -1; invalidate(); }
    public void setTile(int t) { tile = t; }
    public void setObjType(int t) { objType = t; }
    public void setBuildingKind(int k) { bldKind = k; }
    public void setBuildingGroup(int g) { bldGroup = g; }
    public void setShowUnits(boolean on) { showUnits = on; invalidate(); }
    public boolean isShowUnits() { return showUnits; }
    public void setShowIds(boolean on) { showIds = on; invalidate(); }
    public boolean isShowIds() { return showIds; }
    public int getSelected() { return selected; }

    public void select(int index) {
        selected = map != null && index >= 0 && index < map.buildings.size() ? index : -1;
        invalidate();
    }

    public void zoom(float factor) {
        float nc = Math.max(MIN_CELL, Math.min(MAX_CELL, cell * factor));
        float f = nc / cell;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        offX = cx - (cx - offX) * f;
        offY = cy - (cy - offY) * f;
        cell = nc;
        invalidate();
    }

    private Snap snapshot() {
        Snap s = new Snap();
        s.tiles = map.tiles.clone();
        for (int[] o : map.objects) s.objs.add(o.clone());
        for (int[] b : map.buildings) s.blds.add(b.clone());
        s.rest = map.rest.clone();
        s.forced = map.forced == null ? null : map.forced.clone();
        s.tileset = map.tileset;
        return s;
    }

    private void restore(Snap s) {
        map.tileset = s.tileset;
        System.arraycopy(s.tiles, 0, map.tiles, 0, s.tiles.length);
        map.objects.clear();
        map.objects.addAll(s.objs);
        map.buildings.clear();
        map.buildings.addAll(s.blds);
        map.rest = s.rest.clone();
        map.forced = s.forced == null ? null : s.forced.clone();
        selected = -1;
        moving = -1;
        reload();
    }

    public boolean undo() {
        if (undo.isEmpty() || map == null) return false;
        redo.add(snapshot());
        restore(undo.remove(undo.size() - 1));
        return true;
    }

    public boolean redo() {
        if (redo.isEmpty() || map == null) return false;
        undo.add(snapshot());
        restore(redo.remove(redo.size() - 1));
        return true;
    }

    /** Saves the current state so the next change can be undone (also used by the dialogs). */
    public void checkpoint() {
        if (map == null) return;
        undo.add(snapshot());
        redo.clear();
        if (undo.size() > 25) undo.remove(0);
    }

    /** Drops the newest undo snapshot (a change that was refused after checkpoint()). */
    public void discardCheckpoint() {
        if (!undo.isEmpty()) undo.remove(undo.size() - 1);
    }

    /** Takes over the content of a generated copy of the map, as one undoable step. */
    public void applyGenerated(AowMap r) {
        if (map == null) return;
        checkpoint();
        Snap s = new Snap();
        s.tiles = r.tiles;
        s.objs.addAll(r.objects);
        s.blds.addAll(r.buildings);
        s.rest = r.rest;
        s.forced = r.forced;
        s.tileset = r.tileset;
        restore(s);
    }

    /** The map cells currently on screen as {x, y, w, h}. */
    public int[] visibleCells() {
        if (map == null) return new int[]{0, 0, 1, 1};
        float cw = cell, chh = cell * ASPECT;
        int x0 = Math.max(0, (int) Math.ceil(-offX / cw - 0.5f));
        int y0 = Math.max(0, (int) Math.ceil(-offY / chh - 0.5f));
        int x1 = Math.min(map.width, (int) Math.floor((getWidth() - offX) / cw + 0.5f));
        int y1 = Math.min(map.height, (int) Math.floor((getHeight() - offY) / chh + 0.5f));
        return new int[]{x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0)};
    }

    /** Zooms and centres so the whole map is visible. */
    public void fit() {
        if (map == null || getWidth() <= 0 || getHeight() <= 0) return;
        float ch = (float) getHeight() / map.height;
        cell = Math.max(MIN_CELL, Math.min((float) getWidth() / map.width, ch / ASPECT));
        offX = (getWidth() - cell * map.width) / 2f;
        offY = (getHeight() - cell * ASPECT * map.height) / 2f;
        fitted = true;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (map != null && !fitted && w > 0 && h > 0) {
            float ch = (float) h / map.height;
            cell = Math.max(MIN_CELL, Math.min((float) w / map.width, ch / ASPECT));
            offX = (w - cell * map.width) / 2f;
            offY = (h - cell * ASPECT * map.height) / 2f;
            fitted = true;
        }
    }

    private boolean buildingMode() { return mode >= BLD_ADD && mode <= BLD_EDIT; }

    /** Cheap fingerprint of everything the cached layer shows (tileset, terrain, objects, art state). */
    private int staticKey(int ts, boolean useArt) {
        int h = ts * 31 + map.width * 17 + map.height + (useArt ? 7 : 0);
        int[] t = map.tiles;
        for (int i = 0; i < t.length; i++) h = h * 31 + t[i];
        for (int[] o : map.objects) h = h * 31 + ((o[0] << 16) | (o[1] << 8) | o[2]);
        return h * 31 + map.objects.size();
    }

    private void rebuildCache(float cw, int key, int ts) {
        final float chh = cw * ASPECT;
        int padX = Math.round(CACHE_PAD * cw), padY = Math.round(CACHE_PAD * chh);
        int w = Math.round(map.width * cw) + 2 * padX, h = Math.round(map.height * chh) + 2 * padY;
        try {
            if (cache == null || cache.getWidth() != w || cache.getHeight() != h) {
                if (cache != null) cache.recycle();
                cache = null;
                cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            } else {
                cache.eraseColor(0);
            }
        } catch (OutOfMemoryError e) {
            cache = null;
            cacheFailed = true;
            return;
        }
        Canvas cc = new Canvas(cache);
        paintStatic(cc, padX, padY, cw, 0, 0, map.width, map.height, true);
        cacheCell = cw; cachePadX = padX; cachePadY = padY; cacheKey = key;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (cache != null) { cache.recycle(); cache = null; }
    }

    @Override
    protected void onDraw(Canvas c) {
        if (map == null) { c.drawColor(0xFF222222); return; }
        if (!fitted && getWidth() > 0) onSizeChanged(getWidth(), getHeight(), 0, 0);
        drawAll(c, getWidth(), getHeight(), false);
    }

    /**
     * PNG export: renders the WHOLE map exactly as the editor shows it now (terrain, objects, buildings, and whichever of
     * ID / Unit / Route / R-Point / Script / Zone overlays are active) into a new bitmap, independent of zoom and pan.
     * Cell width is 30 px (native sprite size) and shrinks only when the image would exceed maxPix pixels.
     * Returns null when there is no map or memory is short. Call on the UI thread (shares the paint objects).
     */
    public Bitmap renderFull(long maxPix) {
        if (map == null) return null;
        final int pad = 3;                                  // cells of margin: sprites stick out of the map edge
        float cw = 30f;
        while (cw > 4f && (long) Math.round((map.width + 2 * pad) * cw)
                * Math.round((map.height + 2 * pad) * cw * ASPECT) > maxPix) cw -= 1f;
        final float chh = cw * ASPECT;
        int w = Math.round((map.width + 2 * pad) * cw), h = Math.round((map.height + 2 * pad) * chh);
        Bitmap bmp;
        try {
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError e) {
            return null;
        }
        float sCell = cell, sOffX = offX, sOffY = offY;
        try {
            cell = cw; offX = pad * cw; offY = pad * chh;
            drawAll(new Canvas(bmp), w, h, true);
        } finally {
            cell = sCell; offX = sOffX; offY = sOffY;
            invalidate();
        }
        return bmp;
    }

    private int drawW, drawH;                               // size of the surface being drawn (the view, or the export bitmap)

    private void drawAll(Canvas c, int vw, int vh, boolean export) {
        c.drawColor(0xFF222222);
        drawW = vw; drawH = vh;

        final float cw = cell, chh = cell * ASPECT;
        final int ts = map.tileset;
        final boolean useArt = art != null && art.isReady(ts);
        int x0 = Math.max(0, (int) Math.floor(-offX / cw));
        int y0 = Math.max(0, (int) Math.floor(-offY / chh));
        int x1 = Math.min(map.width, (int) Math.ceil((vw - offX) / cw));
        int y1 = Math.min(map.height, (int) Math.ceil((vh - offY) / chh));
        final float s = cw / 30f;

        long pix = (long) Math.round((map.width + 2 * CACHE_PAD) * cw) * Math.round((map.height + 2 * CACHE_PAD) * chh);
        boolean drawn = false;
        if (!export && useArt && !cacheFailed && pix <= CACHE_MAX_PIX) {
            int key = staticKey(ts, useArt);
            // during a pinch keep scaling the old bitmap; rebuild once the gesture is over (onScaleEnd)
            if (cache == null || key != cacheKey || (cacheCell != cw && !scaler.isInProgress())) rebuildCache(cw, key, ts);
            if (cache != null) {
                float f = cw / cacheCell;
                float l = offX - cachePadX * f, t = offY - cachePadY * f;
                dst.set(Math.round(l), Math.round(t), Math.round(l + cache.getWidth() * f), Math.round(t + cache.getHeight() * f));
                bmpPaint.setFilterBitmap(cacheCell != cw);
                c.drawBitmap(cache, null, dst, bmpPaint);
                drawn = true;
            }
        }
        if (!drawn) {
            final boolean bitmaps = useArt && (export || (long) (x1 - x0) * (y1 - y0) <= MAX_BITMAP_CELLS);
            paintStatic(c, offX, offY, cw, x0, y0, x1, y1, bitmaps);
        }

        if (mode == OBJ_ADD || mode == OBJ_DEL) {
            for (int[] o : map.objects) {
                if (o[1] < x0 - 5 || o[1] > x1 || o[2] < y0 - 4 || o[2] > y1) continue;
                float l = offX + o[1] * cw, t = offY + o[2] * chh;
                c.drawCircle(l + cw / 2f, t + chh / 2f, Math.max(2f, chh * 0.13f), dot);
            }
        }
        bmpPaint.setFilterBitmap(cw < 30f);

        drawBuildings(c, x0, y0, x1, y1, cw, chh, s, useArt);
        if (showIds) drawIds(c, x0, y0, x1, y1, cw, chh);
        if (showUnits) drawSpawns(c, x0, y0, x1, y1, cw, chh);
        if (mode == PATH || showUnits) drawPaths(c, cw, chh);
        if (mode == ROUTE || showUnits) drawRoutes(c, cw, chh);
        if (mode == SCRIPT) drawEvents(c, x0, y0, x1, y1, cw, chh);
        if (mode == ZONE) drawZones(c, cw, chh);
    }

    /** Terrain, grid and decoration objects of cells x0..x1 / y0..y1, with cell (0,0) at (ox, oy) on the given canvas. */
    private void paintStatic(Canvas c, float ox, float oy, float cw, int x0, int y0, int x1, int y1, boolean bitmaps) {
        final float chh = cw * ASPECT;
        final int ts = map.tileset;
        final boolean useArt = art != null && art.isReady(ts);
        final float s = cw / 30f;
        bmpPaint.setFilterBitmap(cw < 30f);

        // terrain
        for (int y = y0; y < y1; y++) {
            int ct = Math.round(oy + y * chh), cb = Math.round(oy + (y + 1) * chh);
            for (int x = x0; x < x1; x++) {
                int cl = Math.round(ox + x * cw), cr = Math.round(ox + (x + 1) * cw);
                int id = map.tiles[y * map.width + x];
                ArtCache.Spr t = useArt ? art.tile(ts, id) : null;
                if (t != null && bitmaps) {
                    dst.set(cl - Math.round(t.ox * s), ct - Math.round(t.oy * s),
                            cr + Math.round((t.w - t.ox - 30) * s), cb + Math.round((t.h - t.oy - 20) * s));
                    c.drawBitmap(t.bmp, null, dst, bmpPaint);
                } else {
                    fill.setColor(t != null ? t.avg : Palette.color(id));
                    c.drawRect(cl, ct, cr, cb, fill);
                }
            }
        }
        if (cw >= 20f) {
            for (int x = x0; x <= x1; x++) {
                float px = ox + x * cw;
                c.drawLine(px, oy + y0 * chh, px, oy + y1 * chh, line);
            }
            for (int y = y0; y <= y1; y++) {
                float py = oy + y * chh;
                c.drawLine(ox + x0 * cw, py, ox + x1 * cw, py, line);
            }
        }

        // objects: sprites reach up to ~4 cells right and ~3.5 cells down from their anchor cell
        visible.clear();
        for (int[] o : map.objects) {
            if (o[1] >= x0 - 5 && o[1] <= x1 && o[2] >= y0 - 4 && o[2] <= y1) visible.add(o);
        }
        Collections.sort(visible, byRow);
        text.setTextSize(Math.max(8f, cw * 0.38f));
        for (int[] o : visible) {
            float l = ox + o[1] * cw, t = oy + o[2] * chh;
            ArtCache.Spr sp = useArt ? art.obj(ts, o[0]) : null;
            if (sp != null) {
                int dl = Math.round(l - sp.ox * s), dt = Math.round(t - sp.oy * s);
                dst.set(dl, dt, dl + Math.max(1, Math.round(sp.w * s)), dt + Math.max(1, Math.round(sp.h * s)));
                c.drawBitmap(sp.bmp, null, dst, bmpPaint);
            } else if (o[1] >= x0 && o[1] < x1 && o[2] >= y0 && o[2] < y1) {
                // art unavailable or invisible object: coloured marker like before
                fill.setColor(0xFF000000);
                c.drawRect(l + cw * 0.2f, t + chh * 0.2f, l + cw * 0.8f, t + chh * 0.8f, fill);
                fill.setColor(Palette.color(o[0] + 90));
                c.drawRect(l + cw * 0.28f, t + chh * 0.28f, l + cw * 0.72f, t + chh * 0.72f, fill);
                if (cw >= 18f) c.drawText(String.valueOf(o[0]), l + cw / 2f, t + chh * 0.66f, text);
            }
        }
    }

    /** One ID label: dark outlined white text, optionally on a coloured pill, centred on (cx, cy). */
    private void idLabel(Canvas c, String s, float cx, float cy, float size, int bg) {
        idTx.setTextSize(size);
        idOut.setTextSize(size);
        idOut.setStrokeWidth(Math.max(2f, size * 0.22f));
        float base = cy + size * 0.35f;
        if (bg != 0) {
            float w = idTx.measureText(s) + size * 0.5f;
            idBg.setColor(bg);
            c.drawRoundRect(cx - w / 2f, cy - size * 0.62f, cx + w / 2f, cy + size * 0.62f, size * 0.3f, size * 0.3f, idBg);
        }
        c.drawText(s, cx, base, idOut);
        c.drawText(s, cx, base, idTx);
    }

    /**
     * ID labels of what is already on the map: buildings (type number as in the palette, "P" = red-type building owned
     * by the player; tinted purple / green by owner) at any zoom, decoration objects (type id at the anchor cell) from
     * a medium zoom, and terrain tile ids (bottom-left of each cell) when zoomed in close.
     */
    private void drawIds(Canvas c, int x0, int y0, int x1, int y1, float cw, float chh) {
        if (cw >= 28f) {
            float size = Math.max(9f, Math.min(cw * 0.32f, 18f));
            for (int y = y0; y < y1; y++) {
                for (int x = x0; x < x1; x++) {
                    idLabel(c, String.valueOf(map.tiles[y * map.width + x]),
                            offX + (x + 0.5f) * cw, offY + (y + 1f) * chh - size * 0.75f, size, 0);
                }
            }
        }
        if (cw >= 9f) {
            float size = Math.max(9f, Math.min(cw * 0.5f, 22f));
            for (int[] o : map.objects) {
                if (o[1] < x0 - 1 || o[1] > x1 || o[2] < y0 - 1 || o[2] > y1) continue;
                idLabel(c, String.valueOf(o[0]), offX + (o[1] + 0.5f) * cw, offY + (o[2] + 0.5f) * chh, size, 0xCC37474F);
            }
        }
        float size = Math.max(10f, Math.min(cw * 0.8f, 30f));
        for (int[] b : map.buildings) {
            int[] f = AowMap.footprint(b[0]);
            if (b[1] + f[0] < x0 - 1 || b[1] > x1 + 1 || b[2] + f[1] < y0 - 1 || b[2] > y1 + 1) continue;
            int dk = AowMap.displayKind(b);
            String label = AowMap.isVirtual(dk) ? AowMap.realKind(dk) + (AowMap.owner(dk) == 0 ? "P" : "M") : String.valueOf(dk);
            int bg = AowMap.ownerOf(b) == 0 ? 0xDD6A1B9A : 0xDD2E7D32;
            idLabel(c, label, offX + (b[1] + f[0] / 2f) * cw, offY + (b[2] + f[1] / 2f) * chh, size, bg);
        }
    }

    /** Attack paths: one polyline per AI group with numbered waypoints (the selected group is drawn stronger). */
    private void drawPaths(Canvas c, float cw, float chh) {
        text.setTextSize(Math.max(8f, Math.min(cw, chh * 1.4f) * 0.6f));
        for (int g = 0; g < paths.size(); g++) {
            List<int[]> pts = paths.get(g);
            boolean sel = mode == PATH && g == pathGroup;
            int col = PATH_COLORS[g];
            int alpha = mode == PATH && !sel ? 0x88000000 : 0xFF000000;
            pp.setStyle(Paint.Style.STROKE);
            pp.setStrokeWidth(Math.max(sel ? 3f : 2f, cw * (sel ? 0.14f : 0.09f)));
            pp.setColor((col & 0x00FFFFFF) | alpha);
            for (int k = 0; k + 1 < pts.size(); k++) {
                int[] a = pts.get(k), b = pts.get(k + 1);
                c.drawLine(offX + (a[0] + 0.5f) * cw, offY + (a[1] + 0.5f) * chh,
                        offX + (b[0] + 0.5f) * cw, offY + (b[1] + 0.5f) * chh, pp);
            }
            float r = Math.max(4f, Math.min(cw, chh * 1.5f) * (sel ? 0.5f : 0.4f));
            for (int k = 0; k < pts.size(); k++) {
                int[] a = pts.get(k);
                float cx = offX + (a[0] + 0.5f) * cw, cy = offY + (a[1] + 0.5f) * chh;
                pp.setStyle(Paint.Style.FILL);
                pp.setColor((col & 0x00FFFFFF) | alpha);
                c.drawCircle(cx, cy, r, pp);
                pp.setStyle(Paint.Style.STROKE);
                pp.setStrokeWidth(Math.max(1.5f, cw * 0.06f));
                pp.setColor(0xFFFFFFFF);
                c.drawCircle(cx, cy, r, pp);
                if (r >= 7f) c.drawText(String.valueOf(k + 1), cx, cy + r * 0.35f, text);
            }
        }
    }

    /**
     * Attack-wave routes (Route): every route of every AI group as a polyline with numbered waypoints. The route being
     * edited is drawn strongest; the last waypoint (the target near the player's base) is a square.
     */
    private void drawRoutes(Canvas c, float cw, float chh) {
        text.setTextSize(Math.max(8f, Math.min(cw, chh * 1.4f) * 0.6f));
        for (int g = 0; g < routes.size(); g++) {
            int col = ROUTE_COLORS[g];
            List<List<int[]>> rs = routes.get(g);
            for (int ri = 0; ri < rs.size(); ri++) {
                List<int[]> pts = rs.get(ri);
                boolean sel = mode == ROUTE && g == routeGroup && ri == routeSel;
                boolean dim = mode == ROUTE && !(g == routeGroup);
                int alpha = sel ? 0xFF000000 : dim ? 0x55000000 : 0xAA000000;
                pp.setStyle(Paint.Style.STROKE);
                pp.setStrokeWidth(Math.max(sel ? 3f : 2f, cw * (sel ? 0.14f : 0.08f)));
                pp.setColor((col & 0x00FFFFFF) | alpha);
                for (int k = 0; k + 1 < pts.size(); k++) {
                    int[] a = pts.get(k), b = pts.get(k + 1);
                    c.drawLine(offX + (a[0] + 0.5f) * cw, offY + (a[1] + 0.5f) * chh,
                            offX + (b[0] + 0.5f) * cw, offY + (b[1] + 0.5f) * chh, pp);
                }
                float r = Math.max(4f, Math.min(cw, chh * 1.5f) * (sel ? 0.45f : 0.32f));
                for (int k = 0; k < pts.size(); k++) {
                    int[] a = pts.get(k);
                    float cx = offX + (a[0] + 0.5f) * cw, cy = offY + (a[1] + 0.5f) * chh;
                    pp.setStyle(Paint.Style.FILL);
                    pp.setColor((col & 0x00FFFFFF) | alpha);
                    if (k == pts.size() - 1 && pts.size() > 1) c.drawRect(cx - r, cy - r, cx + r, cy + r, pp);
                    else c.drawCircle(cx, cy, r, pp);
                    pp.setStyle(Paint.Style.STROKE);
                    pp.setStrokeWidth(Math.max(1.5f, cw * 0.06f));
                    pp.setColor(sel ? 0xFFFFFFFF : 0xAAFFFFFF);
                    if (k == pts.size() - 1 && pts.size() > 1) c.drawRect(cx - r, cy - r, cx + r, cy + r, pp);
                    else c.drawCircle(cx, cy, r, pp);
                    if (r >= 7f) {
                        // first waypoint shows the route number, the others their order inside the route
                        String lbl = k == 0 ? "R" + (ri + 1) : String.valueOf(k + 1);
                        c.drawText(lbl, cx, cy + r * 0.35f, text);
                    }
                }
            }
        }
    }

    /**
     * AI zones (Zone): every rectangle of every AI group, tinted by group (red / yellow / blue). Set 0 has a solid outline,
     * set 1 a dashed one; the label shows set, group and the zone number. The zone being edited is drawn strongest.
     */
    private void drawZones(Canvas c, float cw, float chh) {
        text.setTextSize(Math.max(9f, Math.min(cw, chh * 1.4f) * 0.55f));
        final int vw = drawW, vh = drawH;
        for (int i = 0; i < zones.size(); i++) {
            int[] z = zones.get(i);
            float l = offX + z[2] * cw, t = offY + z[3] * chh, r = offX + (z[2] + z[4]) * cw, b = offY + (z[3] + z[5]) * chh;
            if (r < 0 || b < 0 || l > vw || t > vh) continue;
            int col = ZONE_COLORS[Math.max(0, Math.min(2, z[1]))] & 0x00FFFFFF;
            boolean sel = i == selZone;
            pp.setStyle(Paint.Style.FILL);
            pp.setColor(col | (sel ? 0x55000000 : z[0] == 0 ? 0x30000000 : 0x20000000));
            c.drawRect(l, t, r, b, pp);
            pp.setStyle(Paint.Style.STROKE);
            pp.setStrokeWidth(Math.max(sel ? 3f : 2f, cw * (sel ? 0.12f : 0.07f)));
            pp.setColor(col | 0xFF000000);
            if (z[0] == 1) pp.setPathEffect(new DashPathEffect(new float[]{cw * 0.6f + 4f, cw * 0.4f + 3f}, 0f));
            c.drawRect(l, t, r, b, pp);
            pp.setPathEffect(null);
            String lbl = "S" + z[0] + " G" + z[1] + " #" + (i + 1);
            float tw = text.measureText(lbl);
            if (tw + 8f <= r - l && text.getTextSize() + 6f <= b - t) {
                float cx = (l + r) / 2f, ty = t + text.getTextSize() + 3f;
                pp.setStyle(Paint.Style.FILL);
                pp.setColor(0xAA000000);
                c.drawRect(cx - tw / 2f - 4f, ty - text.getTextSize(), cx + tw / 2f + 4f, ty + 4f, pp);
                c.drawText(lbl, cx, ty, text);
            }
        }
    }

    /** True for events whose x,y mean a place on the map (spawn, start camera, or any other op with real coordinates). */
    public static boolean eventHasPlace(int[] e) {
        if (e[0] == 27 || e[0] == 24) return true;
        return (e[1] != 0 || e[2] != 0) && !(e[1] == 100 && e[2] == 100);
    }

    /** Script events with a position, numbered in execution order. */
    private void drawEvents(Canvas c, int x0, int y0, int x1, int y1, float cw, float chh) {
        text.setTextSize(Math.max(8f, Math.min(cw, chh * 1.4f) * 0.6f));
        for (int i = 0; i < events.size(); i++) {
            int[] e = events.get(i);
            if (!eventHasPlace(e) || e[1] >= map.width || e[2] >= map.height) continue;
            if (e[1] < x0 - 1 || e[1] > x1 || e[2] < y0 - 1 || e[2] > y1) continue;
            float cx = offX + (e[1] + 0.5f) * cw, cy = offY + (e[2] + 0.5f) * chh;
            float r = Math.max(5f, Math.min(cw, chh * 1.5f) * 0.5f);
            int col = e[0] == 27 ? (MapScript.isPlayerGroup(e[5]) ? 0xFF7B1FA2 : 0xFF2E7D32) : e[0] == 24 ? 0xFFF9A825 : 0xFF6D4C41;
            pp.setStyle(Paint.Style.FILL);
            pp.setColor(col);
            if (e[0] == 27) c.drawCircle(cx, cy, r, pp); else c.drawRect(cx - r, cy - r * 0.8f, cx + r, cy + r * 0.8f, pp);
            pp.setStyle(Paint.Style.STROKE);
            pp.setStrokeWidth(Math.max(i == selEvent ? 3f : 1.5f, cw * (i == selEvent ? 0.12f : 0.06f)));
            pp.setColor(i == selEvent ? 0xFFFFEB3B : 0xFFFFFFFF);
            if (e[0] == 27) c.drawCircle(cx, cy, r, pp); else c.drawRect(cx - r, cy - r * 0.8f, cx + r, cy + r * 0.8f, pp);
            if (r >= 7f) c.drawText(String.valueOf(i + 1), cx, cy + r * 0.35f, text);
        }
    }

    private void drawBuildings(Canvas c, int x0, int y0, int x1, int y1, float cw, float chh, float s, boolean useArt) {
        visibleB.clear();
        for (int i = 0; i < map.buildings.size(); i++) {
            int[] b = map.buildings.get(i);
            int[] f = AowMap.footprint(b[0]);
            if (b[1] + f[0] >= x0 - 1 && b[1] <= x1 + 1 && b[2] + f[1] >= y0 - 1 && b[2] <= y1 + 6) {
                // displayKind maps every flipped building to a virtual 100..114 id, which already encodes the owner,
                // so its group byte must NOT carry the flip again
                int dk = AowMap.displayKind(b);
                int g = AowMap.isVirtual(dk) ? AowMap.groupOf(b) : b[3];
                visibleB.add(new int[]{dk, b[1], b[2], g, i});
            }
        }
        // wall zones: one pseudo building (kind 25 = enemy wall) per cell, index -2 = not selectable
        for (int[] z : wallZones) {
            for (int yy = z[2]; yy < z[2] + z[4]; yy++) {
                if (yy < y0 - 1 || yy > y1 + 1) continue;
                for (int xx = z[1]; xx < z[1] + z[3]; xx++) {
                    if (xx < x0 - 1 || xx > x1 + 1) continue;
                    visibleB.add(new int[]{25, xx, yy, z[0], -2});
                }
            }
        }
        Collections.sort(visibleB, byRow);
        final boolean showBox = buildingMode();
        box.setStrokeWidth(Math.max(1.5f, cw * 0.08f));
        for (int[] b : visibleB) {
            int[] f = AowMap.footprint(b[0]);
            float l = offX + b[1] * cw, t = offY + b[2] * chh;
            float r = l + f[0] * cw, bt = t + f[1] * chh;
            ArtCache.Spr sp = useArt ? art.building(b) : null;
            if (sp != null) {
                int dl = Math.round(l - sp.ox * s), dt = Math.round(t - sp.oy * s);
                dst.set(dl, dt, dl + Math.max(1, Math.round(sp.w * s)), dt + Math.max(1, Math.round(sp.h * s)));
                c.drawBitmap(sp.bmp, null, dst, bmpPaint);
            } else {
                fill.setColor(AowMap.ownerOf(b) == 0 ? 0xFF6A1B9A : 0xFF2E7D32);
                c.drawRect(l, t, r, bt, fill);
                text.setTextSize(Math.max(8f, cw * 0.6f));
                c.drawText(String.valueOf(AowMap.realKind(b[0])), (l + r) / 2f, (t + bt) / 2f + cw * 0.2f, text);
            }
            if (b[4] == -2) {
                if (showBox) {
                    box.setColor(0xFFFFA726);
                    c.drawRect(l, t, r, bt, box);
                }
            } else if (showBox || b[4] == selected) {
                boolean sel = b[4] == selected;
                box.setColor(sel ? 0xFFFFEB3B : (AowMap.ownerOf(b) == 0 ? PLAYER_COLOR : ENEMY_COLOR));
                if (sel) box.setStrokeWidth(Math.max(3f, cw * 0.14f));
                c.drawRect(l, t, r, bt, box);
                box.setStrokeWidth(Math.max(1.5f, cw * 0.08f));
            }
        }
    }

    private void drawSpawns(Canvas c, int x0, int y0, int x1, int y1, float cw, float chh) {
        text.setTextSize(Math.max(8f, Math.min(cw, chh * 1.4f) * 0.7f));
        for (int[] sp : spawns) {
            if (sp[0] < x0 - 1 || sp[0] > x1 || sp[1] < y0 - 1 || sp[1] > y1) continue;
            float cx = offX + (sp[0] + 0.5f) * cw, cy = offY + (sp[1] + 0.5f) * chh;
            float r = Math.max(4f, Math.min(cw, chh * 1.5f) * 0.5f);
            fill.setColor(MapScript.isPlayerGroup(sp[4]) ? 0xCC7B1FA2 : 0xCC2E7D32);
            c.drawCircle(cx, cy, r, fill);
            box.setColor(0xFFFFFFFF);
            c.drawCircle(cx, cy, r, box);
            c.drawText("U", cx, cy + r * 0.35f, text);
        }
    }

    // ------------------------------------------------------------------ info text

    private String objectsAt(int cx, int cy) {
        StringBuilder sb = new StringBuilder();
        for (int[] o : map.objects) {
            if (o[1] == cx && o[2] == cy) sb.append(sb.length() == 0 ? "" : ",").append(o[0]);
        }
        return sb.length() == 0 ? "" : "  objek=" + sb;
    }

    public static String describeBuilding(int[] b) {
        int k = AowMap.displayKind(b);           // 100..107 = player-type owned by the enemy (hijau), 108..114 = red-type owned by the player (ungu)
        int[] f = AowMap.footprint(k);
        int hp = AowMap.buildingHp(k);
        return AowMap.kindName(k) + " (" + (AowMap.ownerOf(b) == 0 ? "pemain" : "musuh") + ", "
                + f[0] + "x" + f[1] + (hp > 0 ? ", HP " + hp : "") + ") di x=" + b[1] + " y=" + b[2] + ", grup " + AowMap.groupOf(b);
    }

    public static String describeSpawn(int[] sp) {
        return "Spawn unit (skrip) di x=" + sp[0] + " y=" + sp[1] + ", kode " + sp[2] + ", jeda " + sp[3]
                + ", " + (MapScript.isPlayerGroup(sp[4]) ? "pihak pemain" : "pihak musuh") + (sp[4] >= 128 ? " (unit jenis " + (MapScript.isPlayerGroup(sp[4]) ? "musuh/merah" : "pemain/biru") + ")" : "") + " (grup " + sp[4] + ")";
    }

    public static String describeEvent(int index, int[] e) {
        return "Skrip #" + (index + 1) + ": op " + e[0] + " (" + MapScript.opName(e[0]) + ") x=" + e[1] + " y=" + e[2]
                + " a=" + e[3] + " jeda=" + e[4] + " grup=" + e[5];
    }

    private String extraInfo(int cx, int cy) {
        StringBuilder sb = new StringBuilder();
        int bi = map.buildingAt(cx, cy);
        if (bi >= 0) sb.append("\n").append(describeBuilding(map.buildings.get(bi)));
        for (int[] z : wallZones) {
            if (cx >= z[1] && cx < z[1] + z[3] && cy >= z[2] && cy < z[2] + z[4])
                sb.append("\nZona tembok musuh (grup ").append(z[0]).append(") x=").append(z[1]).append(" y=").append(z[2])
                  .append(" ").append(z[3]).append("x").append(z[4]).append(" - game mengisinya dengan tembok (hapus lewat Bangun-)");
        }
        if (showUnits) {
            for (int[] sp : spawns) if (sp[0] == cx && sp[1] == cy) sb.append("\n").append(describeSpawn(sp));
        }
        for (int g = 0; g < paths.size(); g++) {
            List<int[]> pts = paths.get(g);
            for (int k = 0; k < pts.size(); k++)
                if (pts.get(k)[0] == cx && pts.get(k)[1] == cy)
                    sb.append("\nRally Point grup ").append(g).append(" titik #").append(k + 1);
        }
        for (int g = 0; g < routes.size(); g++) {
            List<List<int[]>> rs = routes.get(g);
            for (int ri = 0; ri < rs.size(); ri++) {
                List<int[]> pts = rs.get(ri);
                for (int k = 0; k < pts.size(); k++)
                    if (pts.get(k)[0] == cx && pts.get(k)[1] == cy)
                        sb.append("\nRoute serang grup ").append(g).append(" route ").append(ri + 1).append(" titik #").append(k + 1)
                          .append(k == pts.size() - 1 && pts.size() > 1 ? " (target)" : "");
            }
        }
        for (int i = 0; i < events.size(); i++) {
            int[] e = events.get(i);
            if (eventHasPlace(e) && e[1] == cx && e[2] == cy) sb.append("\n").append(describeEvent(i, e));
        }
        return sb.toString();
    }

    private void say(String s) { if (listener != null) listener.onInfo(s); }

    // ------------------------------------------------------------------ touch

    private int cellX(float px) { return (int) Math.floor((px - offX) / cell); }
    private int cellY(float py) { return (int) Math.floor((py - offY) / (cell * ASPECT)); }

    private void apply(float px, float py, boolean down) {
        if (map == null) return;
        int cx = cellX(px), cy = cellY(py);
        if (cx < 0 || cy < 0 || cx >= map.width || cy >= map.height) return;
        if (listener != null && (down || !buildingMode())) {
            say("x=" + cx + " y=" + cy + "  tile=" + map.get(cx, cy) + objectsAt(cx, cy) + extraInfo(cx, cy));
        }
        switch (mode) {
            case PAINT:
                if (map.get(cx, cy) != tile) { map.set(cx, cy, tile); invalidate(); }
                break;
            case OBJ_ADD: {
                boolean exists = false;
                for (int[] o : map.objects) if (o[1] == cx && o[2] == cy && o[0] == objType) { exists = true; break; }
                if (!exists) { map.addObject(objType, cx, cy); invalidate(); }
                break;
            }
            case OBJ_DEL:
                if (map.removeObjectsAt(cx, cy) > 0) invalidate();
                break;
            case PICK:
                tile = map.get(cx, cy);
                if (listener != null) listener.onPick(tile);
                break;
            case BLD_ADD:
                if (down) addBuildingAt(cx, cy);
                break;
            case BLD_DEL:
                if (down) {
                    int bi = map.buildingAt(cx, cy);
                    if (bi >= 0) {
                        String d = describeBuilding(map.buildings.get(bi));
                        map.buildings.remove(bi);
                        selected = -1;
                        invalidate();
                        say("Dihapus: " + d);
                    } else if (removeWallZoneAt(cx, cy)) {
                        selected = -1;
                    } else {
                        say("Tidak ada bangunan di x=" + cx + " y=" + cy);
                    }
                }
                break;
            case BLD_MOVE:
                if (down) {
                    int bi = map.buildingAt(cx, cy);
                    if (bi >= 0) {
                        moving = bi;
                        selected = bi;
                        grabX = cx - map.buildings.get(bi)[1];
                        grabY = cy - map.buildings.get(bi)[2];
                        say(describeBuilding(map.buildings.get(bi)) + "\nSeret untuk memindahkan.");
                    } else {
                        moving = -1;
                    }
                    invalidate();
                } else if (moving >= 0 && moving < map.buildings.size()) {
                    int[] b = map.buildings.get(moving);
                    int nx = cx - grabX, ny = cy - grabY;
                    if ((nx != b[1] || ny != b[2]) && map.checkBuilding(AowMap.displayKind(b), nx, ny, moving) == null) {
                        b[1] = nx;
                        b[2] = ny;
                        say(describeBuilding(b));
                        invalidate();
                    }
                }
                break;
            case BLD_EDIT:
                if (down) {
                    select(map.buildingAt(cx, cy));
                    if (selected < 0) say("Tidak ada bangunan di x=" + cx + " y=" + cy);
                }
                break;
            case FILL:
                if (down) floodFill(cx, cy);
                break;
            case ERASE:
                if (down) eraseAt(cx, cy);
                break;
            case PATH:
                if (down) togglePathPoint(cx, cy);
                break;
            case ROUTE:
                if (down) toggleRoutePoint(cx, cy);
                break;
            case SCRIPT:
                if (down && listener != null) listener.onScriptCell(cx, cy);
                break;
            case ZONE:
                if (down && listener != null) listener.onZoneCell(cx, cy);
                break;
            default:
                break;
        }
    }

    private int canon(int id, int[] gs) {
        for (int i = 0; i + 1 < gs.length && i < 5; i++) if (id >= gs[i] && id < gs[i + 1]) return gs[i];
        return id;
    }

    /** Isi (ember): paints every connected cell (4 directions) that has the same terrain as the touched one. */
    private void floodFill(int sx, int sy) {
        int w = map.width, h = map.height;
        int[] gs = art != null ? art.randomGroupStarts(map.tileset) : new int[0];
        int target = canon(map.tiles[sy * w + sx], gs);
        if (canon(tile, gs) == target) { say("Area ini sudah memakai tile tersebut."); return; }
        checkpoint();
        ArrayDeque<Integer> st = new ArrayDeque<Integer>();
        st.push(sy * w + sx);
        int n = 0;
        while (!st.isEmpty()) {
            int i = st.pop();
            if (canon(map.tiles[i], gs) != target) continue;
            map.tiles[i] = tile & 255;
            n++;
            int x = i % w, y = i / w;
            if (x > 0) st.push(i - 1);
            if (x < w - 1) st.push(i + 1);
            if (y > 0) st.push(i - w);
            if (y < h - 1) st.push(i + w);
        }
        say("Isi: " + n + " sel diubah menjadi tile " + tile + ".");
        invalidate();
    }

    /** Hapus: removes the building at the cell, or else the top-most decoration object whose footprint covers it. */
    private void eraseAt(int cx, int cy) {
        int bi = map.buildingAt(cx, cy);
        if (bi >= 0) {
            checkpoint();
            String d = describeBuilding(map.buildings.get(bi));
            map.buildings.remove(bi);
            selected = -1;
            say("Dihapus: " + d);
            invalidate();
            return;
        }
        boolean useArt = art != null && art.isReady(map.tileset);
        int best = -1;
        for (int i = 0; i < map.objects.size(); i++) {
            int[] o = map.objects.get(i);
            int[] f = useArt ? art.footprint(map.tileset, o[0]) : new int[]{1, 1};
            if (cx >= o[1] && cx < o[1] + f[0] && cy >= o[2] && cy < o[2] + f[1]) {
                if (best < 0 || o[2] >= map.objects.get(best)[2]) best = i;
            }
        }
        if (best >= 0) {
            checkpoint();
            int[] o = map.objects.remove(best);
            say("Dihapus: objek " + o[0] + " di x=" + o[1] + " y=" + o[2]);
            invalidate();
            return;
        }
        if (removeWallZoneAt(cx, cy)) return;
        say("Tidak ada objek / bangunan di x=" + cx + " y=" + cy);
    }

    /** Removes just the touched cell from the built-in wall zone covering it. True when a zone covered the cell. */
    private boolean removeWallZoneAt(int cx, int cy) {
        for (int[] z : wallZones) {
            if (cx >= z[1] && cx < z[1] + z[3] && cy >= z[2] && cy < z[2] + z[4]) {
                if (map.removeWallCell(z, cx, cy)) {
                    say("Dihapus: tembok zona (grup " + z[0] + ") di x=" + cx + " y=" + cy);
                    reload();
                } else {
                    say("Tembok zona ini tidak bisa dihapus (data peta tidak dikenali atau terlalu banyak zona).");
                }
                return true;
            }
        }
        return false;
    }

    /** Rally Point (titik kumpul): touching a point of the selected group removes it, any other cell appends one. */
    private void togglePathPoint(int cx, int cy) {
        if (!map.scriptEditable()) { say("Data Rally Point peta ini tidak dikenali, tidak bisa diedit."); return; }
        List<int[]> pts = map.attackPath(pathGroup);
        for (int i = 0; i < pts.size(); i++) {
            if (pts.get(i)[0] == cx && pts.get(i)[1] == cy) {
                checkpoint();
                pts.remove(i);
                map.setAttackPath(pathGroup, pts);
                reload();
                say("Rally Point #" + (i + 1) + " grup " + pathGroup + " dihapus (" + pts.size() + " titik tersisa).");
                return;
            }
        }
        if (pts.size() >= AowMap.MAX_PATH_POINTS) {
            say("Grup " + pathGroup + " sudah punya " + AowMap.MAX_PATH_POINTS
                    + " titik (batas game). Ketuk titik yang ada untuk menghapusnya.");
            return;
        }
        checkpoint();
        pts.add(new int[]{cx, cy});
        String err = map.setAttackPath(pathGroup, pts);
        if (err != null) {
            undo.remove(undo.size() - 1);
            say(err);
            return;
        }
        reload();
        say("Rally Point #" + pts.size() + " grup " + pathGroup + " di x=" + cx + " y=" + cy + ".");
    }

    /**
     * Route (jalur serang AI): touching a waypoint of the selected route removes it; touching a waypoint of another route
     * of the same group selects that route; any other cell appends a waypoint to the selected route (a first route is
     * created when the group has none).
     */
    private void toggleRoutePoint(int cx, int cy) {
        if (!map.scriptEditable()) { say("Data route serang peta ini tidak dikenali, tidak bisa diedit."); return; }
        List<List<int[]>> rs = map.attackRoutes(routeGroup);
        if (routeSel < rs.size()) {
            List<int[]> cur = rs.get(routeSel);
            for (int i = 0; i < cur.size(); i++) {
                if (cur.get(i)[0] == cx && cur.get(i)[1] == cy) {
                    checkpoint();
                    cur.remove(i);
                    String err = map.setAttackRoutes(routeGroup, rs);
                    if (err != null) { undo.remove(undo.size() - 1); say(err); return; }
                    reload();
                    say("Titik #" + (i + 1) + " route " + (routeSel + 1) + " grup " + routeGroup + " dihapus (" + cur.size() + " titik tersisa).");
                    return;
                }
            }
        }
        for (int ri = 0; ri < rs.size(); ri++) {
            if (ri == routeSel) continue;
            for (int[] q : rs.get(ri)) {
                if (q[0] == cx && q[1] == cy) {
                    routeSel = ri;
                    invalidate();
                    say("Route " + (ri + 1) + " grup " + routeGroup + " dipilih (" + rs.get(ri).size() + " titik).");
                    return;
                }
            }
        }
        boolean created = false;
        if (rs.isEmpty()) { rs.add(new ArrayList<int[]>()); routeSel = 0; created = true; }
        if (routeSel >= rs.size()) routeSel = rs.size() - 1;
        int total = 0;
        for (List<int[]> r : rs) total += r.size();
        if (total * 2 + 2 > AowMap.MAX_ROUTE_BYTES) {
            say("Grup " + routeGroup + " sudah memakai " + total + " titik (batas game " + (AowMap.MAX_ROUTE_BYTES / 2)
                    + " titik per grup). Ketuk titik untuk menghapusnya.");
            return;
        }
        checkpoint();
        rs.get(routeSel).add(new int[]{cx, cy});
        String err = map.setAttackRoutes(routeGroup, rs);
        if (err != null) { undo.remove(undo.size() - 1); say(err); return; }
        reload();
        say((created ? "Route 1 dibuat. " : "") + "Titik #" + rs.get(routeSel).size() + " route " + (routeSel + 1)
                + " grup " + routeGroup + " di x=" + cx + " y=" + cy + ".");
    }

    /** Puts the chosen building kind with the touched cell near its centre. */
    private void addBuildingAt(int cx, int cy) {
        int[] f = AowMap.footprint(bldKind);
        int x = Math.max(0, Math.min(map.width - f[0], cx - (f[0] - 1) / 2));
        int y = Math.max(0, Math.min(map.height - f[1], cy - (f[1] - 1) / 2));
        String[] err = new String[1];
        int idx = map.addBuilding(bldKind, x, y, bldGroup, err);
        if (idx < 0) {
            say("Tidak bisa menaruh bangunan: " + err[0]);
        } else {
            selected = idx;
            say(describeBuilding(map.buildings.get(idx)));
            invalidate();
        }
    }

    private boolean changesMapOnDown() {
        return mode == PAINT || mode == OBJ_ADD || mode == OBJ_DEL || mode == BLD_ADD || mode == BLD_DEL
                || mode == BLD_MOVE;
    }

    /** Runs the one-finger action started by the last ACTION_DOWN (see {@link #pending}). */
    private void firePending() {
        if (!pending) return;
        pending = false;
        if (changesMapOnDown()) {
            // moving only changes something once a building is grabbed, but a spare snapshot is harmless
            if (mode != BLD_MOVE || (map != null && map.buildingAt(cellX(downX), cellY(downY)) >= 0)) checkpoint();
        }
        apply(downX, downY, true);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);
        int pc = e.getPointerCount();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                multi = false;
                lastX = e.getX();
                lastY = e.getY();
                downX = lastX;
                downY = lastY;
                pending = true;            // do nothing yet: this may be the first finger of a two-finger pan / zoom
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                pending = false;           // second finger: cancel the waiting action
                multi = true;
                moving = -1;
                lastX = centroidX(e, -1);
                lastY = centroidY(e, -1);
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                int skip = e.getActionIndex();
                lastX = centroidX(e, skip);
                lastY = centroidY(e, skip);
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (pc >= 2 || mode == PAN) {
                    // one-finger Geser: ignore finger jitter inside the touch slop so a plain tap still shows cell info
                    if (pc < 2 && pending && Math.hypot(e.getX() - downX, e.getY() - downY) <= slop) break;
                    pending = false;
                    float cx = centroidX(e, -1), cy = centroidY(e, -1);
                    offX += cx - lastX;
                    offY += cy - lastY;
                    lastX = cx;
                    lastY = cy;
                    invalidate();
                } else if (!multi) {
                    if (pending && Math.hypot(e.getX() - downX, e.getY() - downY) > slop) firePending();
                    if (!pending && mode != PICK && mode != BLD_ADD && mode != BLD_DEL && mode != BLD_EDIT
                            && mode != FILL && mode != ERASE && mode != PATH && mode != ROUTE && mode != SCRIPT && mode != ZONE) {
                        apply(e.getX(), e.getY(), false);
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
                if (!multi) firePending();      // a plain tap
                pending = false;
                if (listener != null) listener.onMapChanged();
                if (mode == BLD_EDIT && !multi && selected >= 0 && listener != null) listener.onBuilding(selected);
                moving = -1;
                break;
            case MotionEvent.ACTION_CANCEL:
                pending = false;
                moving = -1;
                break;
            default:
                break;
        }
        return true;
    }

    private static float centroidX(MotionEvent e, int skip) {
        float s = 0; int n = 0;
        for (int i = 0; i < e.getPointerCount(); i++) if (i != skip) { s += e.getX(i); n++; }
        return n == 0 ? 0 : s / n;
    }

    private static float centroidY(MotionEvent e, int skip) {
        float s = 0; int n = 0;
        for (int i = 0; i < e.getPointerCount(); i++) if (i != skip) { s += e.getY(i); n++; }
        return n == 0 ? 0 : s / n;
    }
}
