import aowtool.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Dumps every picture the editor draws from the bundled game files: raw sheets, tiles, objects, buildings.
 *  usage: ExtractAssets <folder with i0, d0, ml> <output folder> */
public class ExtractAssets {
    public static void main(String[] a) throws Exception {
        String src = a[0], out = a[1];
        byte[] i0 = Files.readAllBytes(Paths.get(src, "i0")), d0 = Files.readAllBytes(Paths.get(src, "d0")), ml = Files.readAllBytes(Paths.get(src, "ml"));
        Art.Png dec = new Art.Png() {
            public int[] decode(byte[] d, int off, int len, int[] wh) throws IOException {
                BufferedImage im = ImageIO.read(new ByteArrayInputStream(d, off, len));
                wh[0] = im.getWidth(); wh[1] = im.getHeight();
                int[] px = new int[wh[0] * wh[1]];
                im.getRGB(0, 0, wh[0], wh[1], px, 0, wh[0]);
                return px;
            }
        };
        // raw sheets: i0 = { u24 length, PNG } ..., entry 2k = colour sheet k, entry 2k+1 = its alpha mask
        new File(out, "sheets").mkdirs();
        int p = 0, n = 0;
        while (p + 3 <= i0.length) {
            int len = ((i0[p] & 255) << 16) | ((i0[p + 1] & 255) << 8) | (i0[p + 2] & 255);
            p += 3;
            if (len < 0 || p + len > i0.length) break;
            if (len == 0) { n++; continue; }          // empty entry (sheet without a mask, or unused)
            String name = String.format("sheet_%02d_%s.png", n / 2, n % 2 == 0 ? "color" : "mask");
            Files.write(Paths.get(out, "sheets", name), java.util.Arrays.copyOfRange(i0, p, p + len));
            p += len; n++;
        }
        Art art = new Art(i0, d0, ml, dec);
        int tiles = 0, objs = 0, blds = 0;
        for (int ts = 0; ts < art.tilesetCount(); ts++) {
            new File(out, "tiles/tileset" + ts).mkdirs();
            new File(out, "objects/tileset" + ts).mkdirs();
            for (int t = 0; t < art.tileCount(ts); t++) if (write(art.tile(ts, t), out + "/tiles/tileset" + ts + "/tile_" + String.format("%03d", t) + ".png")) tiles++;
            for (int o = 0; o < art.objectCount(ts); o++) if (write(art.object(ts, o), out + "/objects/tileset" + ts + "/obj_" + String.format("%03d", o) + ".png")) objs++;
        }
        new File(out, "buildings").mkdirs();
        for (int k = 0; k < 15; k++) {
            if (write(art.kindImage(k, false), out + "/buildings/kind_" + String.format("%02d", k) + "_player.png")) blds++;
            if (write(art.kindImage(k, true), out + "/buildings/kind_" + String.format("%02d", k) + "_enemy.png")) blds++;
        }
        System.out.println("sheets " + n + ", tiles " + tiles + ", objects " + objs + ", buildings " + blds);
    }
    static boolean write(Art.Img im, String f) throws IOException {
        if (im == null) return false;
        BufferedImage b = new BufferedImage(im.w, im.h, BufferedImage.TYPE_INT_ARGB);
        b.setRGB(0, 0, im.w, im.h, im.px, 0, im.w);
        ImageIO.write(b, "png", new File(f));
        return true;
    }
}
