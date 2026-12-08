package com.aowmaps;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;

import aowtool.JarProject;
import aowtool.Passability;

/**
 * Holds the opened projects between the two screens, and the game files bundled with the app.
 *
 * Bundled files (assets/game): i0 (tile / object / building sheets), d0 + ml (the tables that map tile ids and
 * object types to those sheets), and maps/ (the 15 stock maps with their maps.idx). They come from
 * AoW2_GL_Final.jar, so the editor can draw the map and edit it with no JAR opened at all.
 */
final class Session {
    /** The opened game JAR (list of maps, "Simpan JAR"). */
    static JarProject project;
    /** The map opened with "Edit map langsung" (one map, no JAR). Kept apart so it never replaces {@link #project}. */
    static JarProject direct;

    /**
     * Custom Campaign yang sedang diedit (dari cc/c JAR yang dibuka, dari proyek .aowcc, atau baru). Null = belum ada.
     * Statis supaya bertahan antara layar utama, layar Custom Campaign, dan canvas editor peta.
     */
    static aowtool.CustomCampaign campaign;

    /**
     * Semua campaign (Editor Stage 5, multi campaign). {@link #campaign} selalu menunjuk campaign ke-{@link #campaignIdx}
     * di sini (atau null bila kumpulan kosong), jadi layar edit misi dan canvas tidak perlu tahu ada banyak campaign.
     */
    static aowtool.CampaignSet campaigns;
    static int campaignIdx;

    /** Kumpulan campaign; dibuat (satu campaign kosong) bila belum ada. */
    static aowtool.CampaignSet set() {
        if (campaigns == null) {
            campaigns = new aowtool.CampaignSet();
            // campaign yang mungkin sudah dibuat oleh kode lama lewat Session.campaign dipakai sebagai campaign 1
            campaigns.items.add(new aowtool.CampaignSet.Entry("", campaign != null ? campaign : new aowtool.CustomCampaign()));
            campaignIdx = 0;
            campaign = campaigns.items.get(0).cc;
        }
        return campaigns;
    }

    /** Pilih campaign idx sebagai yang diedit layar misi. */
    static void select(int idx) {
        aowtool.CampaignSet s = set();
        if (s.items.isEmpty()) { campaignIdx = 0; campaign = null; return; }
        if (idx < 0) idx = 0;
        if (idx >= s.items.size()) idx = s.items.size() - 1;
        campaignIdx = idx;
        campaign = s.items.get(idx).cc;
    }

    /** Ganti seluruh kumpulan (muat JAR / proyek) dan pilih campaign pertama. */
    static void setCampaigns(aowtool.CampaignSet s) {
        campaigns = s;
        select(0);
    }

    /** Ganti isi campaign yang sedang diedit (Muat proyek / Muat ulang dari JAR / Campaign baru) tanpa mengubah nama dan urutan. */
    static void replaceCurrent(aowtool.CustomCampaign c) {
        aowtool.CampaignSet s = set();
        if (s.items.isEmpty()) s.items.add(new aowtool.CampaignSet.Entry("", c));
        else s.items.get(Math.min(campaignIdx, s.items.size() - 1)).cc = c;
        select(campaignIdx);
    }

    /**
     * State of the map being edited as it was when the editor opened it, so "Buang" can undo every edit.
     * Static so it survives the editor being recreated (e.g. screen rotation).
     */
    static JarProject.Entry snapEntry;
    static aowtool.AowMap snapMap;
    static String snapName;

    private static Context appCtx;
    private static final HashMap<String, byte[]> bundled = new HashMap<String, byte[]>();
    private static byte[] artKey;
    private static ArtCache art;

    private Session() {}

    static void init(Context c) {
        if (appCtx == null) appCtx = c.getApplicationContext();
    }

    /** A file bundled under assets/game/ (e.g. "i0", "maps/map1"), or null when it is missing. */
    static synchronized byte[] bundled(String name) {
        byte[] b = bundled.get(name);
        if (b != null) return b;
        if (appCtx == null) return null;
        try {
            InputStream in = appCtx.getAssets().open("game/" + name);
            try {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                b = bo.toByteArray();
            } finally {
                in.close();
            }
            bundled.put(name, b);
            return b;
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * {i0, d0, ml} for drawing: the JAR's own when it has all three (a mod may change the art), otherwise the
     * copies bundled with the app. Null only if the app itself lacks them.
     */
    static byte[][] gameFiles(JarProject p) {
        if (p != null) {
            byte[] i0 = p.resource("i0"), d0 = p.resource("d0"), ml = p.resource("ml");
            if (i0 != null && d0 != null && ml != null) return new byte[][]{i0, d0, ml};
        }
        byte[] i0 = bundled("i0"), d0 = bundled("d0"), ml = bundled("ml");
        if (i0 != null && d0 != null && ml != null) return new byte[][]{i0, d0, ml};
        return null;
    }

    /** Game artwork for this project (null if it could not be decoded). */
    static synchronized ArtCache art(JarProject p) {
        byte[][] g = gameFiles(p);
        if (g == null) return null;
        if (art == null || artKey != g[0]) {
            artKey = g[0];
            art = ArtCache.create(g[0], g[1], g[2]);
        }
        return art;
    }

    /** Walkability tables for this project (JAR's own, else bundled), or null. */
    static Passability passability(JarProject p) {
        byte[][] g = gameFiles(p);
        if (g == null) return null;
        try {
            return new Passability(g[1], g[2]);
        } catch (IOException ex) {
            return null;
        }
    }
}
