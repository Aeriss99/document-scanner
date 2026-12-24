package io.github.aeriss99.docscanner;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Penulis PDF kecil: tiap halaman berisi satu gambar JPEG. Bisa dikunci kata sandi (AES-128). */
public final class TulisPdf {
    private static final double A4_PENDEK = 595.28, A4_PANJANG = 841.89;

    private final OutputStream out;
    private long posisi = 0;
    private final List<Long> letak = new ArrayList<Long>();
    private final List<Integer> halaman = new ArrayList<Integer>();

    private byte[] kunci, id, nilaiO, nilaiU;

    public TulisPdf(OutputStream out) throws IOException { this(out, null); }

    public TulisPdf(OutputStream out, String sandi) throws IOException {
        this.out = out;
        letak.add(0L); // objek 1: katalog
        letak.add(0L); // objek 2: daftar halaman
        if (sandi != null && !sandi.isEmpty()) siapkanKunci(sandi);
        tulis("%PDF-1.6\n%\u00e2\u00e3\u00cf\u00d3\n");
    }

    // Standard security handler, V4 R4 (ISO 32000-1, bagian 7.6)
    private static final int IZIN = -4;
    private static final int[] GANJAL = {0x28, 0xBF, 0x4E, 0x5E, 0x4E, 0x75, 0x8A, 0x41, 0x64, 0x00, 0x4E, 0x56, 0xFF, 0xFA, 0x01, 0x08,
            0x2E, 0x2E, 0x00, 0xB6, 0xD0, 0x68, 0x3E, 0x80, 0x2F, 0x0C, 0xA9, 0xFE, 0x64, 0x53, 0x69, 0x7A};

    private void siapkanKunci(String sandi) throws IOException {
        try {
            id = new byte[16];
            new SecureRandom().nextBytes(id);
            byte[] s = sandi.getBytes("ISO-8859-1"), p = new byte[32], g = new byte[32];
            for (int i = 0; i < 32; i++) { g[i] = (byte) GANJAL[i]; p[i] = i < s.length ? s[i] : (byte) GANJAL[i - Math.min(32, s.length)]; }
            byte[] k = md5(p);
            for (int i = 0; i < 50; i++) k = md5(k);
            nilaiO = berlapis(k, p);
            byte[] izin = {(byte) IZIN, (byte) (IZIN >> 8), (byte) (IZIN >> 16), (byte) (IZIN >> 24)};
            k = md5(p, nilaiO, izin, id);
            for (int i = 0; i < 50; i++) k = md5(k);
            kunci = k;
            nilaiU = java.util.Arrays.copyOf(berlapis(kunci, md5(g, id)), 32);
        } catch (GeneralSecurityException e) { throw new IOException(e.getMessage()); }
    }

    private static byte[] berlapis(byte[] kunci, byte[] isi) {
        for (int i = 0; i < 20; i++) {
            byte[] k = kunci.clone();
            for (int j = 0; j < k.length; j++) k[j] ^= i;
            isi = rc4(k, isi);
        }
        return isi;
    }

    private static byte[] rc4(byte[] k, byte[] isi) {
        int[] s = new int[256];
        for (int i = 0; i < 256; i++) s[i] = i;
        for (int i = 0, j = 0; i < 256; i++) { j = (j + s[i] + (k[i % k.length] & 255)) & 255; int t = s[i]; s[i] = s[j]; s[j] = t; }
        byte[] o = new byte[isi.length];
        for (int n = 0, i = 0, j = 0; n < o.length; n++) {
            i = (i + 1) & 255; j = (j + s[i]) & 255;
            int t = s[i]; s[i] = s[j]; s[j] = t;
            o[n] = (byte) (isi[n] ^ s[(s[i] + s[j]) & 255]);
        }
        return o;
    }

    private static byte[] md5(byte[]... bagian) throws GeneralSecurityException {
        MessageDigest m = MessageDigest.getInstance("MD5");
        for (byte[] b : bagian) m.update(b);
        return m.digest();
    }

    private byte[] sandikan(byte[] isi, int objek) throws IOException {
        if (kunci == null) return isi;
        try {
            byte[] k = md5(kunci, new byte[]{(byte) objek, (byte) (objek >> 8), (byte) (objek >> 16), 0, 0, 0x73, 0x41, 0x6C, 0x54});
            byte[] iv = new byte[16];
            new SecureRandom().nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(k, "AES"), new IvParameterSpec(iv));
            byte[] h = c.doFinal(isi), o = java.util.Arrays.copyOf(iv, 16 + h.length);
            System.arraycopy(h, 0, o, 16, h.length);
            return o;
        } catch (GeneralSecurityException e) { throw new IOException(e.getMessage()); }
    }

    private static String heksa(byte[] b) {
        StringBuilder s = new StringBuilder("<");
        for (byte x : b) s.append(String.format(Locale.US, "%02X", x & 255));
        return s.append(">").toString();
    }

    public void tambah(byte[] jpeg, int w, int h) throws IOException { tambah(jpeg, w, h, 0, false); }

    /** lebarMm > 0: gambar dicetak pada lebar nyata itu. diA4: taruh di tengah lembar A4, selain itu halaman seukuran gambar. */
    public void tambah(byte[] jpeg, int w, int h, double lebarMm, boolean diA4) throws IOException {
        boolean rebah = w > h;
        double pw = rebah ? A4_PANJANG : A4_PENDEK, ph = rebah ? A4_PENDEK : A4_PANJANG;
        double k = Math.min(pw / w, ph / h), gw = w * k, gh = h * k;
        // Gambar yang rasionya jauh dari A4 dipasang di halaman seukuran gambarnya sendiri.
        if (gw < pw * 0.93 || gh < ph * 0.93) { pw = gw; ph = gh; }
        if (lebarMm > 0) {
            gw = lebarMm * 72 / 25.4;
            gh = gw * h / w;
            pw = diA4 ? A4_PENDEK : gw;
            ph = diA4 ? A4_PANJANG : gh;
        }
        int gambar = mulai();
        jpeg = sandikan(jpeg, gambar);
        tulis("<</Type/XObject/Subtype/Image/Width " + w + "/Height " + h
                + "/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length " + jpeg.length + ">>\nstream\n");
        out.write(jpeg);
        posisi += jpeg.length;
        tulis("\nendstream\nendobj\n");
        String isi = String.format(Locale.US, "q %.2f 0 0 %.2f %.2f %.2f cm /G Do Q", gw, gh, (pw - gw) / 2, (ph - gh) / 2);
        int konten = mulai();
        byte[] k2 = sandikan(isi.getBytes("ISO-8859-1"), konten);
        tulis("<</Length " + k2.length + ">>\nstream\n");
        out.write(k2);
        posisi += k2.length;
        tulis("\nendstream\nendobj\n");
        halaman.add(mulai());
        tulis(String.format(Locale.US, "<</Type/Page/Parent 2 0 R/MediaBox[0 0 %.2f %.2f]", pw, ph)
                + "/Resources<</XObject<</G " + gambar + " 0 R>>>>/Contents " + konten + " 0 R>>\nendobj\n");
    }

    public void tutup() throws IOException {
        letak.set(0, posisi);
        tulis("1 0 obj\n<</Type/Catalog/Pages 2 0 R>>\nendobj\n");
        letak.set(1, posisi);
        StringBuilder anak = new StringBuilder();
        for (int o : halaman) anak.append(o).append(" 0 R ");
        tulis("2 0 obj\n<</Type/Pages/Count " + halaman.size() + "/Kids[" + anak + "]>>\nendobj\n");
        String kunciPdf = "";
        if (kunci != null) {
            int o = mulai();
            tulis("<</Filter/Standard/V 4/R 4/Length 128/P " + IZIN + "/O" + heksa(nilaiO) + "/U" + heksa(nilaiU)
                    + "/CF<</StdCF<</AuthEvent/DocOpen/CFM/AESV2/Length 16>>>>/StmF/StdCF/StrF/StdCF>>\nendobj\n");
            kunciPdf = "/Encrypt " + o + " 0 R/ID[" + heksa(id) + heksa(id) + "]";
        }
        long tabel = posisi;
        StringBuilder x = new StringBuilder("xref\n0 " + (letak.size() + 1) + "\n0000000000 65535 f \n");
        for (long l : letak) x.append(String.format(Locale.US, "%010d 00000 n \n", l));
        tulis(x + "trailer\n<</Size " + (letak.size() + 1) + "/Root 1 0 R" + kunciPdf + ">>\nstartxref\n" + tabel + "\n%%EOF\n");
        out.flush();
    }

    private int mulai() throws IOException {
        letak.add(posisi);
        int id = letak.size();
        tulis(id + " 0 obj\n");
        return id;
    }

    private void tulis(String s) throws IOException {
        byte[] b = s.getBytes("ISO-8859-1");
        out.write(b);
        posisi += b.length;
    }
}
