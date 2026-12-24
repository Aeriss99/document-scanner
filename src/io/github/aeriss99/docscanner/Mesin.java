package io.github.aeriss99.docscanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Mesin pengolah gambar. Murni Java (tanpa kelas Android), jadi bisa dites di laptop.
 * Semua gambar berupa int[] ARGB, baris demi baris.
 */
public final class Mesin {
    private Mesin() {}

    public static final int MURNI = 0, BERSIH = 1, ASLI = 2, ABU = 3, HITAM_PUTIH = 4;

    // ---------------------------------------------------------------- deteksi tepi

    /** Mencari 4 sudut kertas: kiri-atas, kanan-atas, kanan-bawah, kiri-bawah (x,y berurutan). */
    public static float[] cariSudut(int[] px, int w, int h) {
        float[] q = cariKertas(px, w, h);
        if (q != null) return java.util.Arrays.copyOf(q, 8);
        float mx = w * 0.06f, my = h * 0.06f;
        return new float[]{mx, my, w - mx, my, w - mx, h - my, mx, h - my};
    }

    /** Seperti cariSudut, tetapi null kalau kertas tidak ditemukan. Angka ke-9 = keyakinan 0..1. */
    public static float[] cariKertas(int[] px, int w, int h) {
        float skala = Math.max(1f, Math.max(w, h) / 360f);
        int sw = Math.max(8, Math.round(w / skala)), sh = Math.max(8, Math.round(h / skala));
        int[] k = perkecil(px, w, h, sw, sh);
        int n = sw * sh;
        float[] terbaik = null;
        for (int mode = 0; mode < 5; mode++) {
            int[] v = new int[n];
            boolean terang = mode < 3;
            if (terang) for (int i = 0; i < n; i++) {
                int r = k[i] >> 16 & 255, g = k[i] >> 8 & 255, b = k[i] & 255;
                int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
                if (mode == 0) v[i] = (r * 3 + g * 6 + b) / 10;
                else if (mode == 1) v[i] = 255 - (mx == 0 ? 0 : (mx - mn) * 255 / mx);
                else v[i] = b;
            }
            if (terang) v = kotakBlur(v, sw, sh, 1); else v = tanpaTepi(k, sw, sh, mode == 3 ? 0.13f : 0.22f);
            float[] q = segiEmpatTerbesar(v, sw, sh, terang ? otsu(v) : 127);
            if (q != null && (terbaik == null || q[8] > terbaik[8])) terbaik = q;
        }
        if (terbaik == null) return null;
        for (int i = 0; i < 4; i++) {
            terbaik[i * 2] = Math.max(0, Math.min(w - 1, (terbaik[i * 2] + 0.5f) * w / sw));
            terbaik[i * 2 + 1] = Math.max(0, Math.min(h - 1, (terbaik[i * 2 + 1] + 0.5f) * h / sh));
        }
        return terbaik;
    }

    /**
     * Sudut kertas sering membulat atau tertekuk. Tiap sisi dicocokkan ulang dengan garis lurus
     * dari titik tepi di bagian tengahnya, lalu sudut diambil dari perpotongan garis.
     */
    private static void haluskan(float[] q, List<int[]> tepi, int w, int h) {
        double diag = Math.hypot(w, h);
        double[][] g = new double[4][];
        for (int s = 0; s < 4; s++) {
            int t = (s + 1) % 4;
            double ax = q[s * 2], ay = q[s * 2 + 1], dx = q[t * 2] - ax, dy = q[t * 2 + 1] - ay, pj = Math.hypot(dx, dy);
            if (pj < diag * 0.08) return;
            dx /= pj; dy /= pj;
            double geser = 0, putar = 0; // garis: jarak tegak lurus = geser + putar * posisi
            double batas = diag * 0.03;
            for (int ulang = 0; ulang < 4; ulang++) {
                double n = 0, sx = 0, sy = 0, sxx = 0, sxy = 0;
                for (int[] p : tepi) {
                    double u = (p[0] - ax) * dx + (p[1] - ay) * dy, v = -(p[0] - ax) * dy + (p[1] - ay) * dx;
                    if (u < pj * 0.10 || u > pj * 0.90 || Math.abs(v - geser - putar * u) > batas) continue;
                    n++; sx += u; sy += v; sxx += u * u; sxy += u * v;
                }
                double pen = n * sxx - sx * sx;
                if (n < 12 || pen < 1e-6) break;
                putar = (n * sxy - sx * sy) / pen;
                geser = (sy - putar * sx) / n;
                batas = Math.max(1.6, batas * 0.55);
            }
            double px = ax - dy * geser, py = ay + dx * geser, vx = dx - dy * putar, vy = dy + dx * putar;
            g[s] = new double[]{px, py, vx, vy};
        }
        float[] b = new float[8];
        for (int s = 0; s < 4; s++) {
            double[] a = g[(s + 3) % 4], c = g[s];
            double pen = a[2] * c[3] - a[3] * c[2];
            if (Math.abs(pen) < 1e-6) return;
            double t = ((c[0] - a[0]) * c[3] - (c[1] - a[1]) * c[2]) / pen;
            b[s * 2] = (float) (a[0] + a[2] * t);
            b[s * 2 + 1] = (float) (a[1] + a[3] * t);
            if (Math.hypot(b[s * 2] - q[s * 2], b[s * 2 + 1] - q[s * 2 + 1]) > diag * 0.07) return;
        }
        System.arraycopy(b, 0, q, 0, 8);
    }

    /**
     * 255 di bidang rata, 0 di tepi yang tegas. Perubahan dihitung relatif terhadap terang setempat,
     * jadi kertas yang setengahnya kena bayangan tetap satu bidang.
     */
    private static int[] tanpaTepi(int[] k, int w, int h, float ambang) {
        int[][] c = new int[3][w * h];
        for (int i = 0; i < k.length; i++) { c[0][i] = k[i] >> 16 & 255; c[1][i] = k[i] >> 8 & 255; c[2][i] = k[i] & 255; }
        for (int i = 0; i < 3; i++) c[i] = kotakBlur(c[i], w, h, 1);
        int[] o = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int x0 = Math.max(0, x - 1), x1 = Math.min(w - 1, x + 1), y0 = Math.max(0, y - 1), y1 = Math.min(h - 1, y + 1);
            float g = 0;
            for (int i = 0; i < 3; i++) {
                float a = c[i][y * w + x0], b = c[i][y * w + x1], d = c[i][y0 * w + x], e = c[i][y1 * w + x];
                g = Math.max(g, Math.max(Math.abs(a - b) / (Math.max(a, b) + 24), Math.abs(d - e) / (Math.max(d, e) + 24)));
            }
            o[y * w + x] = g > ambang ? 0 : 255;
        }
        return o;
    }

    private static float[] segiEmpatTerbesar(int[] v, int w, int h, int batas) {
        int n = w * h;
        int[] label = new int[n], antre = new int[n];
        int id = 0;
        float[] terbaik = null;
        for (int s = 0; s < n; s++) {
            if (label[s] != 0 || v[s] <= batas) continue;
            id++;
            int a = 0, z = 0;
            antre[z++] = s;
            label[s] = id;
            while (a < z) {
                int p = antre[a++], x = p % w, y = p / w;
                if (x > 0 && label[p - 1] == 0 && v[p - 1] > batas) { label[p - 1] = id; antre[z++] = p - 1; }
                if (x < w - 1 && label[p + 1] == 0 && v[p + 1] > batas) { label[p + 1] = id; antre[z++] = p + 1; }
                if (y > 0 && label[p - w] == 0 && v[p - w] > batas) { label[p - w] = id; antre[z++] = p - w; }
                if (y < h - 1 && label[p + w] == 0 && v[p + w] > batas) { label[p + w] = id; antre[z++] = p + w; }
            }
            if (z < n * 0.06) continue;
            float[] q = bentuk(label, id, w, h);
            if (q != null && (terbaik == null || q[8] > terbaik[8])) terbaik = q;
        }
        return terbaik;
    }

    /** Segi empat yang paling pas untuk satu bidang, atau null kalau bentuknya bukan segi empat. */
    private static float[] bentuk(int[] label, int idBesar, int w, int h) {
        int n = w * h, isiBaris = 0, isiKolom = 0;
        List<int[]> tepi = new ArrayList<int[]>();
        for (int y = 0; y < h; y++) {
            int kiri = -1, kanan = -1;
            for (int x = 0; x < w; x++) if (label[y * w + x] == idBesar) { if (kiri < 0) kiri = x; kanan = x; }
            if (kiri >= 0) isiBaris += kanan - kiri + 1;
            if (kiri >= 0) { tepi.add(new int[]{kiri, y}); if (kanan != kiri) tepi.add(new int[]{kanan, y}); }
        }
        for (int x = 0; x < w; x++) {
            int atas = -1, bawah = -1;
            for (int y = 0; y < h; y++) if (label[y * w + x] == idBesar) { if (atas < 0) atas = y; bawah = y; }
            if (atas >= 0) isiKolom += bawah - atas + 1;
            if (atas >= 0) { tepi.add(new int[]{x, atas}); if (bawah != atas) tepi.add(new int[]{x, bawah}); }
        }
        List<int[]> lambung = lambung(new ArrayList<int[]>(tepi));
        // Sederhanakan lambung: buang titik yang sumbangan luasnya paling kecil.
        while (lambung.size() > 22) {
            int buang = 0;
            double kecil = Double.MAX_VALUE;
            for (int i = 0; i < lambung.size(); i++) {
                int m = lambung.size();
                double l = luas3(lambung.get((i + m - 1) % m), lambung.get(i), lambung.get((i + 1) % m));
                if (l < kecil) { kecil = l; buang = i; }
            }
            lambung.remove(buang);
        }
        int m = lambung.size();
        if (m < 4) return null;
        double maks = 0;
        int[] pil = null;
        for (int a = 0; a < m - 3; a++) for (int b = a + 1; b < m - 2; b++)
            for (int c = b + 1; c < m - 1; c++) for (int d = c + 1; d < m; d++) {
                double l = luas3(lambung.get(a), lambung.get(b), lambung.get(c))
                         + luas3(lambung.get(a), lambung.get(c), lambung.get(d));
                if (l > maks) { maks = l; pil = new int[]{a, b, c, d}; }
            }
        if (pil == null || maks < n * 0.10) return null;
        double luas = Math.min(isiBaris, isiKolom), isi = Math.min(luas / maks, maks / luas);
        // Bidang yang menyentuh hampir semua tepi foto kemungkinan besar latar, bukan kertas.
        double penalti = maks > n * 0.97 ? 0.5 : 1;
        float[] q = new float[9];
        int[][] t = new int[4][];
        for (int i = 0; i < 4; i++) t[i] = lambung.get(pil[i]);
        urutkan(t);
        for (int i = 0; i < 4; i++) { q[i * 2] = t[i][0]; q[i * 2 + 1] = t[i][1]; }
        q[8] = (float) (isi * isi * isi * penalti * (0.6 + 0.4 * maks / n));
        if (isi < 0.75) return null;
        haluskan(q, tepi, w, h);
        // Sisi yang menempel di tepi foto bukan bukti adanya tepi kertas.
        float mx = Math.max(2.5f, w * 0.015f), my = Math.max(2.5f, h * 0.015f);
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            boolean x = q[i * 2] < mx && q[j * 2] < mx || q[i * 2] > w - 1 - mx && q[j * 2] > w - 1 - mx;
            boolean y = q[i * 2 + 1] < my && q[j * 2 + 1] < my || q[i * 2 + 1] > h - 1 - my && q[j * 2 + 1] > h - 1 - my;
            if (x || y) q[8] *= 0.72f;
        }
        return q;
    }

    private static void urutkan(int[][] t) {
        double cx = 0, cy = 0;
        for (int[] p : t) { cx += p[0] / 4.0; cy += p[1] / 4.0; }
        final double fx = cx, fy = cy;
        Arrays.sort(t, new Comparator<int[]>() {
            public int compare(int[] a, int[] b) {
                return Double.compare(Math.atan2(a[1] - fy, a[0] - fx), Math.atan2(b[1] - fy, b[0] - fx));
            }
        });
        int mulai = 0;
        for (int i = 1; i < 4; i++) if (t[i][0] + t[i][1] < t[mulai][0] + t[mulai][1]) mulai = i;
        int[][] s = new int[4][];
        for (int i = 0; i < 4; i++) s[i] = t[(mulai + i) % 4];
        System.arraycopy(s, 0, t, 0, 4);
    }

    private static double luas3(int[] a, int[] b, int[] c) {
        return Math.abs((double) (b[0] - a[0]) * (c[1] - a[1]) - (double) (c[0] - a[0]) * (b[1] - a[1])) / 2;
    }

    private static long silang(int[] o, int[] a, int[] b) {
        return (long) (a[0] - o[0]) * (b[1] - o[1]) - (long) (a[1] - o[1]) * (b[0] - o[0]);
    }

    private static List<int[]> lambung(List<int[]> p) {
        Collections.sort(p, new Comparator<int[]>() {
            public int compare(int[] a, int[] b) { return a[0] != b[0] ? a[0] - b[0] : a[1] - b[1]; }
        });
        int n = p.size(), k = 0;
        int[][] H = new int[2 * n + 2][];
        for (int i = 0; i < n; i++) { while (k >= 2 && silang(H[k - 2], H[k - 1], p.get(i)) <= 0) k--; H[k++] = p.get(i); }
        for (int i = n - 2, t = k + 1; i >= 0; i--) { while (k >= t && silang(H[k - 2], H[k - 1], p.get(i)) <= 0) k--; H[k++] = p.get(i); }
        List<int[]> r = new ArrayList<int[]>();
        for (int i = 0; i < k - 1; i++) r.add(H[i]);
        return r;
    }

    private static int otsu(int[] v) {
        int[] hist = new int[256];
        for (int a : v) hist[a]++;
        double total = 0;
        for (int i = 0; i < 256; i++) total += (double) i * hist[i];
        double jum = 0, maks = -1;
        int bobot = 0, hasil = 127;
        for (int i = 0; i < 256; i++) {
            bobot += hist[i];
            if (bobot == 0) continue;
            int lain = v.length - bobot;
            if (lain == 0) break;
            jum += (double) i * hist[i];
            double d = jum / bobot - (total - jum) / lain, s = d * d * bobot * lain;
            if (s > maks) { maks = s; hasil = i; }
        }
        return hasil;
    }

    // ---------------------------------------------------------------- luruskan perspektif

    /** Ukuran hasil yang pas untuk 4 sudut; rasio yang mendekati A4 dibulatkan ke A4. */
    public static int[] ukuranHasil(float[] q, int sisiPanjang) {
        double lebar = (jarak(q, 0, 1) + jarak(q, 3, 2)) / 2, tinggi = (jarak(q, 1, 2) + jarak(q, 0, 3)) / 2;
        double rasio = Math.max(lebar, tinggi) / Math.max(1, Math.min(lebar, tinggi));
        if (Math.abs(rasio - 1.4142) < 0.20) rasio = 1.4142;
        int panjang = sisiPanjang, pendek = Math.max(1, (int) Math.round(sisiPanjang / rasio));
        return lebar > tinggi ? new int[]{panjang, pendek} : new int[]{pendek, panjang};
    }

    private static double jarak(float[] q, int a, int b) {
        return Math.hypot(q[a * 2] - q[b * 2], q[a * 2 + 1] - q[b * 2 + 1]);
    }

    public static int[] luruskan(int[] px, int w, int h, float[] q, int ow, int oh) {
        // Homografi dari persegi satuan ke 4 sudut.
        double x0 = q[0], y0 = q[1], x1 = q[2], y1 = q[3], x2 = q[4], y2 = q[5], x3 = q[6], y3 = q[7];
        double dx1 = x1 - x2, dx2 = x3 - x2, sx = x0 - x1 + x2 - x3;
        double dy1 = y1 - y2, dy2 = y3 - y2, sy = y0 - y1 + y2 - y3;
        double den = dx1 * dy2 - dx2 * dy1;
        if (Math.abs(den) < 1e-6) den = 1e-6;
        double g = (sx * dy2 - dx2 * sy) / den, hh = (dx1 * sy - sx * dy1) / den;
        double a = x1 - x0 + g * x1, b = x3 - x0 + hh * x3, d = y1 - y0 + g * y1, e = y3 - y0 + hh * y3;
        int[] out = new int[ow * oh];
        for (int y = 0; y < oh; y++) {
            double v = (y + 0.5) / oh;
            for (int x = 0; x < ow; x++) {
                double u = (x + 0.5) / ow, z = g * u + hh * v + 1;
                out[y * ow + x] = ambil(px, w, h, (float) ((a * u + b * v + x0) / z), (float) ((d * u + e * v + y0) / z));
            }
        }
        return out;
    }

    private static int ambil(int[] px, int w, int h, float fx, float fy) {
        if (fx < 0) fx = 0; if (fy < 0) fy = 0;
        if (fx > w - 1.001f) fx = w - 1.001f; if (fy > h - 1.001f) fy = h - 1.001f;
        int x = (int) fx, y = (int) fy, i = y * w + x;
        int p = (int) ((fx - x) * 256), r = (int) ((fy - y) * 256);
        int c0 = px[i], c1 = px[i + 1], c2 = px[i + w], c3 = px[i + w + 1];
        int k0 = (256 - p) * (256 - r), k1 = p * (256 - r), k2 = (256 - p) * r, k3 = p * r;
        int R = ((c0 >> 16 & 255) * k0 + (c1 >> 16 & 255) * k1 + (c2 >> 16 & 255) * k2 + (c3 >> 16 & 255) * k3) >> 16;
        int G = ((c0 >> 8 & 255) * k0 + (c1 >> 8 & 255) * k1 + (c2 >> 8 & 255) * k2 + (c3 >> 8 & 255) * k3) >> 16;
        int B = ((c0 & 255) * k0 + (c1 & 255) * k1 + (c2 & 255) * k2 + (c3 & 255) * k3) >> 16;
        return 0xff000000 | R << 16 | G << 8 | B;
    }

    // ---------------------------------------------------------------- filter

    public static int[] saring(int[] px, int w, int h, int mode) {
        if (mode == ASLI) return px.clone();
        int[] m = murni(px, w, h, mode == BERSIH || mode == HITAM_PUTIH);
        if (mode == MURNI || mode == BERSIH) return m;
        for (int i = 0; i < m.length; i++) {
            int c = m[i];
            int y = ((c >> 16 & 255) * 77 + (c >> 8 & 255) * 150 + (c & 255) * 29) >> 8;
            if (mode == HITAM_PUTIH) y = y < 200 ? 0 : 255;
            m[i] = 0xff000000 | y * 0x010101;
        }
        return m;
    }

    /**
     * Kertas jadi putih, tulisan pekat, warna logo dan cap tetap.
     * Biasa ("Murni") mempertahankan goresan tipis seperti garis buku dan pensil; kuat ("Bersih") membuangnya.
     * Caranya: perkirakan cahaya yang jatuh di kertas (termasuk bayangan), lalu bagi foto dengan cahaya itu.
     */
    static int[] murni(int[] px, int w, int h, boolean kuat) {
        int n = w * h;
        float skala = Math.max(1f, Math.max(w, h) / 420f);
        int sw = Math.max(4, Math.round(w / skala)), sh = Math.max(4, Math.round(h / skala));
        // Ambil titik terang tiap petak, supaya tulisan tidak ikut terhitung sebagai bayangan.
        int[][] latar = petakTerang(px, w, h, sw, sh);
        int besar = Math.max(3, Math.round(Math.max(sw, sh) * 0.055f)), kecil = Math.max(2, Math.round(Math.max(sw, sh) * 0.012f));
        int[][] luas = new int[3][], rinci = new int[3][];
        for (int c = 0; c < 3; c++) {
            luas[c] = geserMaks(geserMaks(latar[c], sw, sh, besar, true), sw, sh, besar, false);
            rinci[c] = geserMaks(geserMaks(latar[c], sw, sh, kecil, true), sw, sh, kecil, false);
        }
        // Bidang gelap yang warnanya netral = bayangan, ikuti bentuknya. Bidang berwarna atau hitam pekat = logo, cap, foto.
        int[] yakin = new int[sw * sh];
        for (int i = 0; i < yakin.length; i++) {
            float a = (float) rinci[0][i] / Math.max(1, luas[0][i]), b = (float) rinci[1][i] / Math.max(1, luas[1][i]), d = (float) rinci[2][i] / Math.max(1, luas[2][i]);
            float mx = Math.max(a, Math.max(b, d)), mn = Math.min(a, Math.min(b, d));
            float netral = 1 - langkah(0.10f, 0.22f, (mx - mn) / Math.max(0.01f, mx));
            yakin[i] = Math.round(255 * netral * langkah(0.22f, 0.36f, mx));
        }
        yakin = geserMaks(yakin, sw, sh, 2, false);
        for (int c = 0; c < 3; c++) {
            int[] t = new int[sw * sh];
            for (int i = 0; i < t.length; i++) t[i] = (rinci[c][i] * yakin[i] + luas[c][i] * (255 - yakin[i])) / 255;
            latar[c] = kotakBlur(kotakBlur(t, sw, sh, 1), sw, sh, 1);
        }
        int[] out = new int[n];
        float ax = (float) sw / w, ay = (float) sh / h;
        for (int y = 0; y < h; y++) {
            float fy = Math.max(0, Math.min(sh - 1.001f, (y + 0.5f) * ay - 0.5f));
            int iy = (int) fy;
            float ty = fy - iy;
            for (int x = 0; x < w; x++) {
                float fx = Math.max(0, Math.min(sw - 1.001f, (x + 0.5f) * ax - 0.5f));
                int ix = (int) fx, i = iy * sw + ix;
                float tx = fx - ix;
                int c = px[y * w + x];
                float R = bagi(c >> 16 & 255, latar[0], i, sw, tx, ty);
                float G = bagi(c >> 8 & 255, latar[1], i, sw, tx, ty);
                float B = bagi(c & 255, latar[2], i, sw, tx, ty);
                out[y * w + x] = nada(R, G, B, kuat);
            }
        }
        if (kuat) bersihkanBintik(out, w, h); else redamBintik(out, w, h);
        bersihkanPinggir(out, w, h);
        // Pinggiran tipis sering berisi sisa meja atau bayangan, jadi diputihkan.
        int t = Math.max(1, Math.round(Math.min(w, h) * 0.008f));
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
            if (x < t || y < t || x >= w - t || y >= h - t) out[y * w + x] = 0xffffffff;
        return out;
    }

    private static float bagi(int v, int[] bg, int i, int sw, float tx, float ty) {
        float a = bg[i] + (bg[i + 1] - bg[i]) * tx, b = bg[i + sw] + (bg[i + sw + 1] - bg[i + sw]) * tx;
        float l = Math.max(24f, a + (b - a) * ty), k = v / l;
        return k > 1 ? 1 : k;
    }

    private static int nada(float r, float g, float b, boolean kuat) {
        float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), warna = mx - mn;
        // Pudar atau abu-abu tipis = kertas. Warna jelas = cap, logo, tinta.
        float jenuh = langkah(0.14f, 0.30f, warna);
        float lum = 0.299f * r + 0.587f * g + 0.114f * b;
        float netral = kuat ? langkah(0.30f, 0.80f, lum) : lengkung(lum);
        float R = campur(netral, langkahLurus(0.12f, 0.90f, r), jenuh);
        float G = campur(netral, langkahLurus(0.12f, 0.90f, g), jenuh);
        float B = campur(netral, langkahLurus(0.12f, 0.90f, b), jenuh);
        return 0xff000000 | (int) (R * 255 + .5f) << 16 | (int) (G * 255 + .5f) << 8 | (int) (B * 255 + .5f);
    }

    /** Pekat untuk tinta, lembut untuk goresan tipis, putih untuk kertas. */
    private static float lengkung(float l) {
        float t = langkahLurus(0.28f, 0.945f, l);
        return t < 0.70f ? 0.82f * langkah(0f, 1.05f, t) / langkah(0f, 1.05f, 0.70f) * 0.94f : campur(0.77f, 1f, (t - 0.70f) / 0.30f);
    }

    private static float campur(float a, float b, float t) { return a + (b - a) * t; }

    private static float langkahLurus(float a, float b, float x) {
        float t = (x - a) / (b - a);
        return t < 0 ? 0 : t > 1 ? 1 : t;
    }

    private static float langkah(float a, float b, float x) {
        float t = langkahLurus(a, b, x);
        return t * t * (3 - 2 * t);
    }

    /** Meredam bintik kertas yang sangat pucat, tanpa menyentuh goresan yang bersambung. */
    private static void redamBintik(int[] p, int w, int h) {
        int[] s = p.clone();
        for (int y = 2; y < h - 2; y++) for (int x = 2; x < w - 2; x++) {
            int i = y * w + x, g = s[i] >> 8 & 255;
            if (g == 255 || g < 200) continue;
            int mendatar = 0, tegak = 0, kotak = 0;
            for (int k = -2; k <= 2; k++) { mendatar += s[i + k] >> 8 & 255; tegak += s[i + k * w] >> 8 & 255; }
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) kotak += s[i + dy * w + dx] >> 8 & 255;
            if (Math.min(mendatar, tegak) > 5 * 243 && kotak > 9 * 240) p[i] = 0xffffffff;
        }
    }

    /** Memutihkan bidang gelap netral yang menempel di tepi: sisa meja, lipatan jilid, sudut kertas yang membulat. */
    private static void bersihkanPinggir(int[] p, int w, int h) {
        int c = Math.max(4, Math.max(w, h) / 300), gw = (w + c - 1) / c, gh = (h + c - 1) / c;
        boolean[] gelap = new boolean[gw * gh], kena = new boolean[gw * gh];
        for (int gy = 0; gy < gh; gy++) for (int gx = 0; gx < gw; gx++) {
            int jum = 0, n = 0, warna = 0;
            for (int y = gy * c; y < Math.min(h, gy * c + c); y++) for (int x = gx * c; x < Math.min(w, gx * c + c); x++) {
                int v = p[y * w + x], r = v >> 16 & 255, g = v >> 8 & 255, b = v & 255;
                jum += g; n++;
                warna += Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
            }
            gelap[gy * gw + gx] = jum < n * 170 && warna < n * 40;
        }
        int lebar = Math.max(2, Math.round(Math.min(gw, gh) * 0.07f));
        int[] antre = new int[gw * gh];
        int z = 0;
        for (int i = 0; i < gelap.length; i++) {
            int x = i % gw, y = i / gw;
            if (gelap[i] && (x < 2 || y < 2 || x >= gw - 2 || y >= gh - 2)) { kena[i] = true; antre[z++] = i; }
        }
        for (int a = 0; a < z; a++) {
            int x = antre[a] % gw, y = antre[a] / gw;
            for (int d = 0; d < 4; d++) {
                int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), ny = y + (d == 2 ? 1 : d == 3 ? -1 : 0);
                if (nx < 0 || ny < 0 || nx >= gw || ny >= gh) continue;
                if (Math.min(Math.min(nx, gw - 1 - nx), Math.min(ny, gh - 1 - ny)) >= lebar) continue;
                int i = ny * gw + nx;
                if (gelap[i] && !kena[i]) { kena[i] = true; antre[z++] = i; }
            }
        }
        for (int a = 0; a < z; a++) {
            int gx = antre[a] % gw, gy = antre[a] / gw;
            for (int y = Math.max(0, (gy - 1) * c); y < Math.min(h, (gy + 2) * c); y++)
                for (int x = Math.max(0, (gx - 1) * c); x < Math.min(w, (gx + 2) * c); x++) p[y * w + x] = 0xffffffff;
        }
    }

    /** Hapus titik abu-abu sendirian yang dikelilingi putih. */
    private static void bersihkanBintik(int[] p, int w, int h) {
        int[] s = p.clone();
        for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) {
            int i = y * w + x;
            if ((s[i] & 0xffffff) == 0xffffff) continue;
            int gelap = 0;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++)
                if ((s[i + dy * w + dx] >> 8 & 255) < 215) gelap++;
            if (gelap <= 1) p[i] = 0xffffffff;
        }
    }

    private static int[][] petakTerang(int[] px, int w, int h, int sw, int sh) {
        int[][] o = new int[3][sw * sh];
        int[][] hist = new int[3][256];
        for (int y = 0; y < sh; y++) {
            int y0 = (int) ((long) y * h / sh), y1 = Math.max(y0 + 1, (int) ((long) (y + 1) * h / sh));
            for (int x = 0; x < sw; x++) {
                int x0 = (int) ((long) x * w / sw), x1 = Math.max(x0 + 1, (int) ((long) (x + 1) * w / sw));
                for (int[] a : hist) Arrays.fill(a, 0);
                int jml = 0;
                for (int j = y0; j < y1; j++) for (int i = x0; i < x1; i++) {
                    int c = px[j * w + i];
                    hist[0][c >> 16 & 255]++; hist[1][c >> 8 & 255]++; hist[2][c & 255]++;
                    jml++;
                }
                for (int c = 0; c < 3; c++) {
                    int sisa = Math.max(1, jml / 3), v = 255;
                    while (v > 0 && (sisa -= hist[c][v]) > 0) v--;
                    o[c][y * sw + x] = v;
                }
            }
        }
        return o;
    }

    private static int[] geserMaks(int[] v, int w, int h, int r, boolean maks) {
        int[] t = new int[v.length], o = new int[v.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int m = maks ? 0 : 255;
            for (int i = Math.max(0, x - r); i <= Math.min(w - 1, x + r); i++) { int a = v[y * w + i]; m = maks ? Math.max(m, a) : Math.min(m, a); }
            t[y * w + x] = m;
        }
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) {
            int m = maks ? 0 : 255;
            for (int i = Math.max(0, y - r); i <= Math.min(h - 1, y + r); i++) { int a = t[i * w + x]; m = maks ? Math.max(m, a) : Math.min(m, a); }
            o[y * w + x] = m;
        }
        return o;
    }

    private static int[] kotakBlur(int[] v, int w, int h, int r) {
        int[] t = new int[v.length], o = new int[v.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int s = 0, k = 0;
            for (int i = Math.max(0, x - r); i <= Math.min(w - 1, x + r); i++) { s += v[y * w + i]; k++; }
            t[y * w + x] = s / k;
        }
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) {
            int s = 0, k = 0;
            for (int i = Math.max(0, y - r); i <= Math.min(h - 1, y + r); i++) { s += t[i * w + x]; k++; }
            o[y * w + x] = s / k;
        }
        return o;
    }

    public static int[] perkecil(int[] px, int w, int h, int ow, int oh) {
        int[] o = new int[ow * oh];
        for (int y = 0; y < oh; y++) {
            int y0 = (int) ((long) y * h / oh), y1 = Math.max(y0 + 1, (int) ((long) (y + 1) * h / oh));
            for (int x = 0; x < ow; x++) {
                int x0 = (int) ((long) x * w / ow), x1 = Math.max(x0 + 1, (int) ((long) (x + 1) * w / ow));
                long r = 0, g = 0, b = 0;
                int k = 0;
                for (int j = y0; j < y1; j++) for (int i = x0; i < x1; i++) {
                    int c = px[j * w + i];
                    r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; k++;
                }
                o[y * ow + x] = 0xff000000 | (int) (r / k) << 16 | (int) (g / k) << 8 | (int) (b / k);
            }
        }
        return o;
    }

    public static int[] putar90(int[] p, int w, int h) {
        int[] o = new int[p.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) o[x * h + (h - 1 - y)] = p[y * w + x];
        return o;
    }
}
