import io.github.aeriss99.docscanner.Mesin;
import io.github.aeriss99.docscanner.TulisPdf;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import javax.imageio.ImageIO;

/** Pakai: java TesMesin foto.jpg folderHasil */
public class TesMesin {
    public static void main(String[] a) throws Exception {
        BufferedImage f = ImageIO.read(new File(a[0]));
        int w = f.getWidth(), h = f.getHeight();
        int[] px = f.getRGB(0, 0, w, h, null, 0, w);
        float[] q = Mesin.cariSudut(px, w, h);
        System.out.println("sudut " + java.util.Arrays.toString(q));
        int[] u = Mesin.ukuranHasil(q, 2339);
        int[] lurus = Mesin.luruskan(px, w, h, q, u[0], u[1]);
        String[] nama = {"murni", "bersih", "asli", "abu", "hitamputih"};
        TulisPdf pdf = new TulisPdf(new BufferedOutputStream(new FileOutputStream(a[1] + "/hasil.pdf")));
        for (int m = 0; m < nama.length; m++) {
            long t = System.currentTimeMillis();
            int[] r = Mesin.saring(lurus, u[0], u[1], m);
            System.out.println(nama[m] + " " + (System.currentTimeMillis() - t) + " ms");
            BufferedImage o = new BufferedImage(u[0], u[1], BufferedImage.TYPE_INT_RGB);
            o.setRGB(0, 0, u[0], u[1], r, 0, u[0]);
            File j = new File(a[1] + "/" + nama[m] + ".jpg");
            ImageIO.write(o, "jpg", j);
            pdf.tambah(Files.readAllBytes(j.toPath()), u[0], u[1]);
        }
        pdf.tutup();
    }
}
