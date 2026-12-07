import aowtool.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/** args: assetdir mapN out.png seed key=val ...  (terrain objects buildings paths style layout(0 river,1 mountain,2 forest,3 desert) switch(1 = desert moves to tileset 1) water dirt forest rock count side) */
public class GenRender {
    static void draw(Art art, AowMap m, String out, int scale) throws Exception {
        BufferedImage img = new BufferedImage(m.width * 30, m.height * 20, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        for (int y = 0; y < m.height; y++) for (int x = 0; x < m.width; x++) {
            Art.Img t = art.tile(m.tileset, m.get(x, y));
            if (t == null) continue;
            BufferedImage b = new BufferedImage(t.w, t.h, BufferedImage.TYPE_INT_ARGB);
            b.setRGB(0, 0, t.w, t.h, t.px, 0, t.w);
            g.drawImage(b, x * 30 - t.ox, y * 20 - t.oy, null);
        }
        List<int[]> objs = new ArrayList<int[]>(m.objects);
        Collections.sort(objs, new Comparator<int[]>() { public int compare(int[] p, int[] q) { return p[2] != q[2] ? p[2] - q[2] : p[1] - q[1]; } });
        for (int[] o : objs) {
            Art.Img t = art.object(m.tileset, o[0]);
            if (t == null) continue;
            BufferedImage b = new BufferedImage(t.w, t.h, BufferedImage.TYPE_INT_ARGB);
            b.setRGB(0, 0, t.w, t.h, t.px, 0, t.w);
            g.drawImage(b, o[1] * 30 - t.ox, o[2] * 20 - t.oy, null);
        }
        List<int[]> blds = new ArrayList<int[]>(m.buildings);
        Collections.sort(blds, new Comparator<int[]>() { public int compare(int[] p, int[] q) { return p[2] != q[2] ? p[2] - q[2] : p[1] - q[1]; } });
        for (int[] bd : blds) {
            Art.Img t = art.kindImage(bd[0]);
            int[] fp = AowMap.footprint(bd[0]);
            g.setColor(AowMap.ownerOf(bd) == 0 ? new Color(160, 60, 255, 90) : new Color(60, 255, 90, 90));
            g.fillRect(bd[1] * 30, bd[2] * 20, fp[0] * 30, fp[1] * 20);
            if (t == null) continue;
            BufferedImage b = new BufferedImage(t.w, t.h, BufferedImage.TYPE_INT_ARGB);
            b.setRGB(0, 0, t.w, t.h, t.px, 0, t.w);
            g.drawImage(b, bd[1] * 30 - t.ox, bd[2] * 20 - t.oy, null);
        }
        g.setColor(Color.YELLOW);
        for (int[] sp : m.spawns()) g.fillOval(sp[0] * 30 + 8, sp[1] * 20 + 4, 14, 14);
        for (int gi = 0; gi < 3; gi++) {
            g.setColor(new Color[]{Color.CYAN, Color.ORANGE, Color.MAGENTA}[gi]);
            for (int[] p : m.attackPath(gi)) g.drawOval(p[0] * 30 + 5, p[1] * 20 + 2, 20, 16);
        }
        g.dispose();
        BufferedImage sm = new BufferedImage(img.getWidth() / scale, img.getHeight() / scale, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = sm.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.drawImage(img, 0, 0, sm.getWidth(), sm.getHeight(), null);
        ImageIO.write(sm, "png", new File(out));
    }

    public static void main(String[] a) throws Exception {
        String dir = a[0];
        Art.Png dec = new Art.Png() {
            public int[] decode(byte[] d, int off, int len, int[] wh) throws IOException {
                BufferedImage im = ImageIO.read(new ByteArrayInputStream(d, off, len));
                wh[0] = im.getWidth(); wh[1] = im.getHeight();
                int[] px = new int[wh[0] * wh[1]];
                im.getRGB(0, 0, wh[0], wh[1], px, 0, wh[0]);
                return px;
            }
        };
        byte[] d0 = Files.readAllBytes(Paths.get(dir, "d0")), ml = Files.readAllBytes(Paths.get(dir, "ml"));
        Art art = new Art(Files.readAllBytes(Paths.get(dir, "i0")), d0, ml, dec);
        Passability pass = new Passability(d0, ml);
        AowMap m = AowMap.parse(Files.readAllBytes(Paths.get(dir, a[1])));
        RandomGen.Options o = new RandomGen.Options();
        o.seed = Long.parseLong(a[3]);
        int scale = 2;
        for (int i = 4; i < a.length; i++) {
            String[] kv = a[i].split("=");
            int v = Integer.parseInt(kv[1]);
            if (kv[0].equals("terrain")) o.terrain = v != 0;
            else if (kv[0].equals("objects")) o.objects = v != 0;
            else if (kv[0].equals("buildings")) o.buildings = v != 0;
            else if (kv[0].equals("paths")) o.paths = v != 0;
            else if (kv[0].equals("water")) o.water = v;
            else if (kv[0].equals("dirt")) o.dirt = v;
            else if (kv[0].equals("forest")) o.forest = v;
            else if (kv[0].equals("rock")) o.rock = v;
            else if (kv[0].equals("count")) o.buildingCount = v;
            else if (kv[0].equals("side")) o.side = v;
            else if (kv[0].equals("scale")) scale = v;
            else if (kv[0].equals("layout")) o.layout = v;
            else if (kv[0].equals("switch")) o.switchTileset = v != 0;
            else if (kv[0].equals("style")) { try { RandomGen.Options.class.getField("designed").setBoolean(o, v != 0); } catch (NoSuchFieldException e) { } }
        }
        long t = System.currentTimeMillis();
        String rep = RandomGen.generate(m, pass, o);
        System.out.println(rep + "\n(" + (System.currentTimeMillis() - t) + " ms)");
        int blocked = 0;
        AowMap c = m.copy(); c.syncPassability(pass);
        for (int y = 0; y < c.height; y++) for (int x = 0; x < c.width; x++) if (c.isBlocked(x, y)) blocked++;
        System.out.println("blocked " + 100 * blocked / (c.width * c.height) + "%");
        draw(art, m, a[2], scale);
    }
}
