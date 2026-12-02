import aowtool.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Renders every building kind twice (player sheets / enemy sheets) so the team colours of a modded jar can be checked. */
public class TeamSheet {
    public static void main(String[] a) throws Exception {
        String jar = a[0]; String out = a[1];
        Art.Png dec = new Art.Png() {
            public int[] decode(byte[] d, int off, int len, int[] wh) throws IOException {
                BufferedImage im = ImageIO.read(new ByteArrayInputStream(d, off, len));
                wh[0] = im.getWidth(); wh[1] = im.getHeight();
                int[] px = new int[wh[0] * wh[1]];
                im.getRGB(0, 0, wh[0], wh[1], px, 0, wh[0]);
                return px;
            }
        };
        Art art = new Art(Files.readAllBytes(Paths.get(jar, "i0")), Files.readAllBytes(Paths.get(jar, "d0")),
                Files.readAllBytes(Paths.get(jar, "ml")), dec);
        System.out.println("pasangan sheet pemain->musuh: " + art.enemySheetInfo());
        int[] kinds = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 25, 26};
        int cell = 130;
        BufferedImage sheet = new BufferedImage(kinds.length * cell / 2 + cell, 2 * cell + 20, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(70, 90, 60)); g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        for (int row = 0; row < 2; row++) {
            for (int i = 0; i < kinds.length; i++) {
                int k = kinds[i];
                Art.Img im = art.kindImage(k, row == 1);
                int cx = (i % 10) * cell, cy = row * (cell + 10) + (i / 10) * 0;
                if (i >= 10) { cx = (i - 10) * cell; cy = row * (cell + 10) + 0; }
                // two rows of kinds per team
            }
        }
        // simple layout: team rows x kinds columns (wrap at 10)
        sheet = new BufferedImage(10 * cell, 4 * cell, BufferedImage.TYPE_INT_ARGB);
        g = sheet.createGraphics();
        g.setColor(new Color(70, 90, 60)); g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        for (int team = 0; team < 2; team++) for (int i = 0; i < kinds.length; i++) {
            int k = kinds[i];
            Art.Img im = art.kindImage(k, team == 1);
            int cx = (i % 10) * cell, cy = (team * 2 + i / 10) * cell;
            g.setColor(Color.WHITE);
            g.drawString((team == 0 ? "P " : "E ") + k, cx + 3, cy + 12);
            if (im == null) continue;
            BufferedImage b = new BufferedImage(im.w, im.h, BufferedImage.TYPE_INT_ARGB);
            b.setRGB(0, 0, im.w, im.h, im.px, 0, im.w);
            double sc = Math.min(1.0, Math.min((cell - 6.0) / im.w, (cell - 20.0) / im.h));
            g.drawImage(b, cx + 3, cy + 16, (int) (im.w * sc), (int) (im.h * sc), null);
        }
        ImageIO.write(sheet, "png", new File(out));
        System.out.println("ok");
    }
}
