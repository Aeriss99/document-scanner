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
        float[][] luas = new float[1][];
        List<float[]> calon = new ArrayList<float[]>();
        float[] terbaik = cariDi(k, sw, sh, null, luas, calon);
        if (terbaik == null) return null;
        Tepi tp = tepi(k, sw, sh);
        terbaik = pilihCalon(terbaik, calon, tp);
        // Kalau tidak ada bidang yang meyakinkan (kartu di tangan, latar ramai), cari dari garis lurus.
        float[] g = dariGaris(tp);
        if (g != null) {
            float ng = nilaiBenda(g, tp), nt = nilaiBenda(terbaik, tp);
            // Bentuk dari garis yang memuat bentuk lama dan sedikit lebih besar: bagian benda yang berwarna lain
            // (pita kartu, kop surat) ikut terambil. Dipilih kalau nilainya setara.
            double rasio = luasSegi(g) / Math.max(1, luasSegi(terbaik));
            boolean memuat = rasio > 1.02 && rasio < 1.7 && memuat(g, terbaik, Math.max(2f, Math.min(sw, sh) * 0.01f));
            if (ng > nt + 0.08f || memuat && ng > nt - 0.03f) terbaik = g;
        }
        // Buku terbuka: potongan halaman sebelah sering ikut masuk. Potong di lipatannya, lalu cari lagi.
        // Lipatan yang dekat tengah dibiarkan, karena berarti dua halaman memang ingin discan.
        float[] dasar = luas[0];
        boolean[] buang = null;
        for (int sisi = 0; sisi < 2; sisi++) {
            float[] lipat = cariLipatan(k, sw, sh, sisi == 1, dasar);
            if (lipat == null) continue;
            if (buang == null) buang = new boolean[sw * sh];
            for (int y = 0; y < sh; y++) {
                float x = lipat[0] + (lipat[1] - lipat[0]) * y / (sh - 1);
                for (int i = 0; i < sw; i++) if (sisi == 0 ? i < x : i > x) buang[y * sw + i] = true;
            }
        }
        boolean lipat = false;
        if (buang != null) {
            float[] q = cariDi(k, sw, sh, buang, luas);
            if (q != null && q[8] > 0.3f) { terbaik = q; lipat = true; }
        }
        // Benda yang bagiannya berwarna lain (pita hijau kartu, kop surat) sering hanya ketemu sebagian.
        // Sisi dilebarkan ke tepi luar benda, lalu tiap sisi dirapatkan ke garis tepi yang paling jelas.
        if (!lipat) perluas(terbaik, tp);
        rapatkan(terbaik, tp);
        masukkan(terbaik, 0.8f);
        for (int i = 0; i < 4; i++) {
            terbaik[i * 2] = Math.max(0, Math.min(w - 1, (terbaik[i * 2] + 0.5f) * w / sw));
            terbaik[i * 2 + 1] = Math.max(0, Math.min(h - 1, (terbaik[i * 2 + 1] + 0.5f) * h / sh));
        }
        return terbaik;
    }

    /** luas[0] diisi calon dengan bidang terbesar, dipakai sebagai daerah pencarian lipatan. */
    private static float[] cariDi(int[] k, int sw, int sh, boolean[] buang, float[][] luas) { return cariDi(k, sw, sh, buang, luas, null); }

    private static float[] cariDi(int[] k, int sw, int sh, boolean[] buang, float[][] luas, List<float[]> calon) {
        luas[0] = null;
        double besar = 0;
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
            int batas = terang ? otsu(v) : 127;
            if (buang != null) for (int i = 0; i < n; i++) if (buang[i]) v[i] = -1;
            float[] q = segiEmpatTerbesar(v, sw, sh, batas);
            if (q == null) continue;
            if (calon != null) calon.add(q.clone());
            double b = luasSegi(q);
            if (b > besar && b < sw * sh * 0.97) { besar = b; luas[0] = q; }
            if (terbaik == null || q[8] > terbaik[8]) terbaik = q;
        }
        if (luas[0] == null) luas[0] = terbaik;
        return terbaik;
    }

    // ---------------------------------------------------------------- tepi nyata

    /** Arah dan kuat perubahan warna tiap titik, relatif terhadap terang setempat. */
    private static final class Tepi {
        final int w, h;
        final float[] gx, gy;
        int[] k;
        Tepi(int w, int h) { this.w = w; this.h = h; gx = new float[w * h]; gy = new float[w * h]; }
    }

    private static Tepi tepi(int[] k, int w, int h) {
        int[][] c = new int[3][w * h];
        for (int i = 0; i < k.length; i++) { c[0][i] = k[i] >> 16 & 255; c[1][i] = k[i] >> 8 & 255; c[2][i] = k[i] & 255; }
        for (int i = 0; i < 3; i++) c[i] = kotakBlur(c[i], w, h, 1);
        Tepi t = new Tepi(w, h);
        t.k = k;
        for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) {
            int p = y * w + x;
            float bx = 0, by = 0, bm = -1;
            for (int i = 0; i < 3; i++) {
                int[] v = c[i];
                float dx = (v[p + 1] - v[p - 1]) * 2 + v[p - w + 1] - v[p - w - 1] + v[p + w + 1] - v[p + w - 1];
                float dy = (v[p + w] - v[p - w]) * 2 + v[p + w - 1] - v[p - w - 1] + v[p + w + 1] - v[p - w + 1];
                float terang = Math.max(v[p - 1], Math.max(v[p + 1], Math.max(v[p - w], v[p + w]))) + 24;
                dx /= 4 * terang; dy /= 4 * terang; // kira-kira beda terang dibagi terang setempat
                float m = dx * dx + dy * dy;
                if (m > bm) { bm = m; bx = dx; by = dy; }
            }
            t.gx[p] = bx; t.gy[p] = by;
        }
        return t;
    }

    /**
     * Seberapa banyak titik di garis (x0,y0)-(x1,y1) yang benar-benar berada di tepi yang searah garis.
     * cap > 0: rata-rata kuat tepi (dibatasi cap), selain itu porsi titik yang tepinya cukup jelas.
     */
    private static float dukung(Tepi t, double x0, double y0, double x1, double y1, float cap) {
        double dx = x1 - x0, dy = y1 - y0, pj = Math.hypot(dx, dy);
        if (pj < 3) return 0;
        double nx = -dy / pj, ny = dx / pj;
        int n = Math.max(10, (int) (pj / 1.5));
        float jum = 0;
        for (int i = 0; i < n; i++) {
            double u = 0.04 + 0.92 * i / (n - 1), x = x0 + dx * u, y = y0 + dy * u;
            float e = 0;
            for (int o = -1; o <= 1; o++) {
                int px = (int) Math.round(x + nx * o), py = (int) Math.round(y + ny * o);
                if (px < 1 || py < 1 || px >= t.w - 1 || py >= t.h - 1) continue;
                int p = py * t.w + px;
                e = Math.max(e, (float) Math.abs(t.gx[p] * nx + t.gy[p] * ny));
            }
            jum += cap > 0 ? Math.min(cap, e) / cap : e > 0.075f ? 1 : 0;
        }
        return jum / n;
    }

    /**
     * Benda yang diinginkan berbeda warna dengan sekitarnya: porsi titik di sisi ini yang warna sedikit di dalam
     * dan sedikit di luarnya jelas berbeda. Garis buku, lipatan atau tulisan punya warna kertas di kedua sisinya.
     */
    private static float beda(Tepi t, float[] q, int s) {
        int j = (s + 1) % 4;
        double cx = (q[0] + q[2] + q[4] + q[6]) / 4, cy = (q[1] + q[3] + q[5] + q[7]) / 4;
        double x0 = q[s * 2], y0 = q[s * 2 + 1], dx = q[j * 2] - x0, dy = q[j * 2 + 1] - y0, pj = Math.hypot(dx, dy);
        if (pj < 6) return 0;
        double nx = -dy / pj, ny = dx / pj;
        if ((x0 + dx / 2 - cx) * nx + (y0 + dy / 2 - cy) * ny < 0) { nx = -nx; ny = -ny; } // n menghadap keluar
        double jarak = Math.max(2.5, Math.min(t.w, t.h) * 0.010);
        // Warna dirata-rata per potongan sisi, supaya motif kayu atau kain tidak dianggap batas.
        int potong = 10, per = Math.max(3, (int) (pj / potong / 1.5)), kena = 0, dinilai = 0;
        for (int g = 0; g < potong; g++) {
            float[] dalam = new float[3], luar = new float[3];
            int nd = 0, nl = 0;
            for (int i = 0; i < per; i++) {
                double u = 0.08 + 0.84 * (g + (i + 0.5) / per) / potong, x = x0 + dx * u, y = y0 + dy * u;
                for (int l = 1; l <= 2; l++) {
                    int ax = (int) Math.round(x - nx * jarak * l), ay = (int) Math.round(y - ny * jarak * l);
                    int bx = (int) Math.round(x + nx * jarak * l), by = (int) Math.round(y + ny * jarak * l);
                    if (ax >= 0 && ay >= 0 && ax < t.w && ay < t.h) { int c = t.k[ay * t.w + ax]; dalam[0] += c >> 16 & 255; dalam[1] += c >> 8 & 255; dalam[2] += c & 255; nd++; }
                    if (bx >= 0 && by >= 0 && bx < t.w && by < t.h) { int c = t.k[by * t.w + bx]; luar[0] += c >> 16 & 255; luar[1] += c >> 8 & 255; luar[2] += c & 255; nl++; }
                }
            }
            if (nd < per || nl < per) continue;
            dinilai++;
            float d = 0;
            for (int c = 0; c < 3; c++) {
                float va = dalam[c] / nd, vb = luar[c] / nl;
                d = Math.max(d, Math.abs(va - vb) / (Math.max(va, vb) + 24));
            }
            if (d > 0.08f) kena++;
        }
        return dinilai < 3 ? 0.5f : kena / (float) dinilai;
    }

    /** Nilai satu bentuk: tiap sisi harus di tepi yang jelas dan memisahkan dua warna yang berbeda. */
    private static float nilaiBenda(float[] q, Tepi t) {
        float v = 0;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            if (diPinggir(t, q, i)) { v += 0.3f; continue; }
            v += 0.5f * dukung(t, q[i * 2], q[i * 2 + 1], q[j * 2], q[j * 2 + 1], 0) + 0.5f * beda(t, q, i);
        }
        return v / 4;
    }

    private static boolean diPinggir(Tepi t, float[] q, int i) {
        int j = (i + 1) % 4;
        float m = 2.5f;
        return q[i * 2] < m && q[j * 2] < m || q[i * 2] > t.w - 1 - m && q[j * 2] > t.w - 1 - m
                || q[i * 2 + 1] < m && q[j * 2 + 1] < m || q[i * 2 + 1] > t.h - 1 - m && q[j * 2 + 1] > t.h - 1 - m;
    }

    /** Rata-rata dukungan keempat sisi. Sisi yang menempel di tepi foto tidak membuktikan apa-apa. */
    private static float skorTepi(float[] q, Tepi t) {
        float s = 0;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            s += diPinggir(t, q, i) ? 0.3f : dukung(t, q[i * 2], q[i * 2 + 1], q[j * 2], q[j * 2 + 1], 0);
        }
        return s / 4;
    }

    /** Dari semua calon, pilih yang bentuknya wajar dan sisinya paling menempel pada tepi nyata. */
    private static float[] pilihCalon(float[] terbaik, List<float[]> calon, Tepi t) {
        float[] pilih = terbaik;
        float nilai = 0.5f * terbaik[8] + 0.5f * skorTepi(terbaik, t);
        for (float[] q : calon) {
            float v = 0.5f * q[8] + 0.5f * skorTepi(q, t);
            if (v > nilai + 0.04f) { nilai = v; pilih = q; }
        }
        return pilih;
    }

    /**
     * Cari garis lurus dari titik tepi (tiap titik memilih garis yang searah tepinya), lalu coba semua pasangan
     * dua garis mendatar dan dua garis tegak. Yang menang: keempat sisinya paling menempel pada tepi, sedikit
     * diutamakan yang lebih luas. Hasil q[8] = porsi sisi yang menempel.
     */
    private static float[] dariGaris(Tepi t) {
        int w = t.w, h = t.h, nt = 90;
        int nr = (int) Math.ceil(Math.hypot(w, h)) * 2 + 1, tengah = nr / 2;
        float[] acc = new float[nt * nr];
        double[] cs = new double[nt], sn = new double[nt];
        for (int i = 0; i < nt; i++) { cs[i] = Math.cos(Math.PI * i / nt); sn[i] = Math.sin(Math.PI * i / nt); }
        for (int y = 2; y < h - 2; y++) for (int x = 2; x < w - 2; x++) {
            int p = y * w + x;
            float gx = t.gx[p], gy = t.gy[p];
            float m = (float) Math.hypot(gx, gy);
            if (m < 0.06f) continue;
            // Hanya puncak tepi (ditipiskan searah perubahan).
            int ox = Math.round(gx / m), oy = Math.round(gy / m);
            int q1 = p + oy * w + ox, q2 = p - oy * w - ox;
            if (Math.hypot(t.gx[q1], t.gy[q1]) > m || Math.hypot(t.gx[q2], t.gy[q2]) > m) continue;
            double sudut = Math.atan2(gy, gx);
            if (sudut < 0) sudut += Math.PI;
            int pusat = (int) Math.round(sudut / Math.PI * nt);
            float bobot = Math.min(m, 0.12f) / 0.12f;
            for (int d = -3; d <= 3; d++) {
                int i = ((pusat + d) % nt + nt) % nt;
                int r = (int) Math.round(x * cs[i] + y * sn[i]) + tengah;
                float v = bobot * (d == 0 ? 1f : d * d == 1 ? 0.7f : d * d == 4 ? 0.4f : 0.2f);
                if (r >= 1 && r < nr - 1) { acc[i * nr + r] += v; acc[i * nr + r - 1] += v * 0.5f; acc[i * nr + r + 1] += v * 0.5f; }
            }
        }
        // Ambil puncak-puncak terkuat.
        List<double[]> datar = new ArrayList<double[]>(), tegak = new ArrayList<double[]>();
        float bawah = Math.min(w, h) * 0.08f;
        for (int k = 0; k < 30; k++) {
            int bi = -1;
            float bv = bawah;
            for (int i = 0; i < acc.length; i++) if (acc[i] > bv) { bv = acc[i]; bi = i; }
            if (bi < 0) break;
            int ti = bi / nr, ri = bi % nr;
            for (int dt = -4; dt <= 4; dt++) for (int dr = -6; dr <= 6; dr++) {
                int a = ti + dt, r = ri + dr;
                if (a < 0) { a += nt; r = 2 * tengah - r; } else if (a >= nt) { a -= nt; r = 2 * tengah - r; }
                if (r >= 0 && r < nr) acc[a * nr + r] = 0;
            }
            double[] garis = {cs[ti], sn[ti], ri - tengah};
            List<double[]> ke = Math.abs(sn[ti]) > 0.707 ? datar : tegak;
            if (ke.size() < 9) ke.add(garis); // 9 garis terkuat tiap arah sudah cukup, dan tetap cepat di pratinjau
            if (datar.size() >= 9 && tegak.size() >= 9) break;
        }
        float[] terbaik = null;
        double nilai = 0;
        for (int a = 0; a < datar.size(); a++) for (int b = a + 1; b < datar.size(); b++)
            for (int c = 0; c < tegak.size(); c++) for (int d = c + 1; d < tegak.size(); d++) {
                double[][] g = {datar.get(a), tegak.get(c), datar.get(b), tegak.get(d)};
                float[] q = new float[9];
                boolean ok = true;
                for (int i = 0; i < 4 && ok; i++) {
                    double[] u = g[i], v = g[(i + 1) % 4];
                    double pen = u[0] * v[1] - u[1] * v[0];
                    if (Math.abs(pen) < 1e-6) { ok = false; break; }
                    double x = (u[2] * v[1] - v[2] * u[1]) / pen, y = (u[0] * v[2] - v[0] * u[2]) / pen;
                    if (x < -1 || y < -1 || x > w || y > h) ok = false;
                    q[i * 2] = (float) Math.max(0, Math.min(w - 1, x)); q[i * 2 + 1] = (float) Math.max(0, Math.min(h - 1, y));
                }
                if (!ok) continue;
                urutkanF(q);
                double luas = luasSegi(q) / (w * h);
                if (luas < 0.06 || luas > 0.98 || kewajaran(q) < 0.35f) continue;
                float sk = 0;
                boolean lain = true;
                for (int i = 0; i < 4 && lain; i++) {
                    int j = (i + 1) % 4;
                    if (diPinggir(t, q, i)) { sk += 0.2f; continue; }
                    float du = dukung(t, q[i * 2], q[i * 2 + 1], q[j * 2], q[j * 2 + 1], 0);
                    if (du < 0.35f) { lain = false; break; }
                    float be = beda(t, q, i);
                    if (be < 0.45f) lain = false; // di balik sisi ini warnanya sama: bukan batas benda
                    sk += 0.5f * du + 0.5f * be;
                }
                if (!lain) continue;
                sk /= 4;
                double v = sk + 0.12 * Math.sqrt(luas);
                if (v > nilai) { nilai = v; terbaik = q; terbaik[8] = sk; }
            }
        return terbaik != null && terbaik[8] >= 0.5f ? terbaik : null;
    }

    /** Geser keempat sisi ke dalam sejauh d titik, supaya garis tipis latar di tepi benda tidak ikut. */
    private static void masukkan(float[] q, float d) {
        double[][] g = new double[4][];
        double arah = 0;
        for (int i = 0; i < 4; i++) { int j = (i + 1) % 4; arah += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1]; }
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            double dx = q[j * 2] - q[i * 2], dy = q[j * 2 + 1] - q[i * 2 + 1], pj = Math.hypot(dx, dy);
            if (pj < 1e-6) return;
            double nx = -dy / pj * (arah > 0 ? 1 : -1), ny = dx / pj * (arah > 0 ? 1 : -1); // menghadap ke dalam
            g[i] = new double[]{q[i * 2] + nx * d, q[i * 2 + 1] + ny * d, q[j * 2] + nx * d, q[j * 2 + 1] + ny * d};
        }
        float[] b = new float[8];
        for (int i = 0; i < 4; i++) {
            double[] a = g[(i + 3) % 4], c = g[i];
            double[] t = potongGaris(a[0], a[1], a[2], a[3], c[0], c[1], c[2], c[3]);
            if (t == null) return;
            b[i * 2] = (float) t[0]; b[i * 2 + 1] = (float) t[1];
        }
        System.arraycopy(b, 0, q, 0, 8);
    }

    /**
     * Sudut dari pratinjau kamera dirapatkan ke tepi nyata di foto besar. Dipakai supaya hasil potong
     * sama dengan kotak yang dilihat di layar saat memotret. q: 8 angka dalam titik foto.
     */
    public static float[] rapikan(int[] px, int w, int h, float[] q) {
        float skala = Math.max(1f, Math.max(w, h) / 360f);
        int sw = Math.max(8, Math.round(w / skala)), sh = Math.max(8, Math.round(h / skala));
        int[] k = perkecil(px, w, h, sw, sh);
        Tepi tp = tepi(k, sw, sh);
        float[] r = new float[9];
        for (int i = 0; i < 4; i++) { r[i * 2] = q[i * 2] * sw / w - 0.5f; r[i * 2 + 1] = q[i * 2 + 1] * sh / h - 0.5f; }
        rapatkan(r, tp);
        rapatkan(r, tp);
        masukkan(r, 0.8f);
        for (int i = 0; i < 4; i++) {
            r[i * 2] = Math.max(0, Math.min(w - 1, (r[i * 2] + 0.5f) * w / sw));
            r[i * 2 + 1] = Math.max(0, Math.min(h - 1, (r[i * 2 + 1] + 0.5f) * h / sh));
        }
        r[8] = 1;
        return r;
    }

    /** Apakah keempat sudut b berada di dalam segi empat a (dengan kelonggaran tol titik)? */
    private static boolean memuat(float[] a, float[] b, float tol) {
        double arah = 0;
        for (int i = 0; i < 4; i++) { int j = (i + 1) % 4; arah += a[i * 2] * a[j * 2 + 1] - a[j * 2] * a[i * 2 + 1]; }
        for (int k = 0; k < 4; k++) for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            double dx = a[j * 2] - a[i * 2], dy = a[j * 2 + 1] - a[i * 2 + 1], pj = Math.max(1e-6, Math.hypot(dx, dy));
            double c = (dx * (b[k * 2 + 1] - a[i * 2 + 1]) - dy * (b[k * 2] - a[i * 2])) / pj;
            if ((arah > 0 ? c : -c) < -tol) return false;
        }
        return true;
    }

    private static void urutkanF(float[] q) {
        int[][] t = new int[4][];
        for (int i = 0; i < 4; i++) t[i] = new int[]{Math.round(q[i * 2] * 16), Math.round(q[i * 2 + 1] * 16)};
        urutkan(t);
        for (int i = 0; i < 4; i++) { q[i * 2] = t[i][0] / 16f; q[i * 2 + 1] = t[i][1] / 16f; }
    }

    /** Titik potong garis a1-a2 dengan garis b1-b2. */
    private static double[] potongGaris(double ax, double ay, double bx, double by, double cx, double cy, double dx, double dy) {
        double rx = bx - ax, ry = by - ay, sx = dx - cx, sy = dy - cy, pen = rx * sy - ry * sx;
        if (Math.abs(pen) < 1e-9) return null;
        double u = ((cx - ax) * sy - (cy - ay) * sx) / pen;
        return new double[]{ax + rx * u, ay + ry * u};
    }

    /**
     * Geser tiap sisi keluar sejajar, selama di posisi baru ada tepi yang jelas dan kedua sisi sebelahnya
     * juga menerus sampai ke sana. Tepi meja di luar kertas tidak lolos, karena sisi kertas tidak menerus ke meja.
     */
    private static void perluas(float[] q, Tepi t) {
        for (int ulang = 0; ulang < 2; ulang++) for (int s = 0; s < 4; s++) {
            int a = s, b = (s + 1) % 4, pa = (s + 3) % 4, nb = (s + 2) % 4;
            double ax = q[a * 2], ay = q[a * 2 + 1], bx = q[b * 2], by = q[b * 2 + 1];
            double cx = (q[0] + q[2] + q[4] + q[6]) / 4, cy = (q[1] + q[3] + q[5] + q[7]) / 4;
            double dx = bx - ax, dy = by - ay, pj = Math.hypot(dx, dy);
            if (pj < 8) continue;
            double nx = -dy / pj, ny = dx / pj;
            if ((ax + bx) / 2 * nx + (ay + by) / 2 * ny < cx * nx + cy * ny) { nx = -nx; ny = -ny; }
            double samping = (Math.hypot(q[pa * 2] - ax, q[pa * 2 + 1] - ay) + Math.hypot(q[nb * 2] - bx, q[nb * 2 + 1] - by)) / 2;
            int maks = (int) (samping * 0.40);
            float asal = dukung(t, ax, ay, bx, by, 0);
            double[] jadi = null;
            for (int d = 3; d <= maks; d++) {
                double[] A = potongGaris(ax + nx * d, ay + ny * d, bx + nx * d, by + ny * d, q[pa * 2], q[pa * 2 + 1], ax, ay);
                double[] B = potongGaris(ax + nx * d, ay + ny * d, bx + nx * d, by + ny * d, q[nb * 2], q[nb * 2 + 1], bx, by);
                if (A == null || B == null) break;
                if (A[0] < 1 || A[1] < 1 || B[0] < 1 || B[1] < 1 || A[0] > t.w - 2 || B[0] > t.w - 2 || A[1] > t.h - 2 || B[1] > t.h - 2) break;
                float baru = dukung(t, A[0], A[1], B[0], B[1], 0);
                if (baru < Math.max(0.5f, asal * 0.75f)) continue;
                float ea = dukung(t, ax, ay, A[0], A[1], 0), eb = dukung(t, bx, by, B[0], B[1], 0);
                if (ea < 0.55f || eb < 0.55f) continue;
                float[] uji = q.clone();
                uji[a * 2] = (float) A[0]; uji[a * 2 + 1] = (float) A[1]; uji[b * 2] = (float) B[0]; uji[b * 2 + 1] = (float) B[1];
                if (beda(t, uji, s) >= 0.5f) jadi = new double[]{A[0], A[1], B[0], B[1]};
            }
            if (jadi == null) continue;
            float[] coba = q.clone();
            coba[a * 2] = (float) jadi[0]; coba[a * 2 + 1] = (float) jadi[1]; coba[b * 2] = (float) jadi[2]; coba[b * 2 + 1] = (float) jadi[3];
            if (kewajaran(coba) < 0.5f) continue;
            System.arraycopy(coba, 0, q, 0, 8);
        }
    }

    /** Tiap sisi digeser dan dimiringkan sedikit (sampai 3 titik) ke posisi yang tepinya paling kuat. */
    private static void rapatkan(float[] q, Tepi t) {
        for (int ulang = 0; ulang < 2; ulang++) for (int s = 0; s < 4; s++) {
            if (diPinggir(t, q, s)) continue;
            int a = s, b = (s + 1) % 4, pa = (s + 3) % 4, nb = (s + 2) % 4;
            double ax = q[a * 2], ay = q[a * 2 + 1], bx = q[b * 2], by = q[b * 2 + 1];
            double dx = bx - ax, dy = by - ay, pj = Math.hypot(dx, dy);
            if (pj < 8) continue;
            double nx = -dy / pj, ny = dx / pj;
            float baik = dukung(t, ax, ay, bx, by, 0.4f);
            double[] jadi = null;
            for (int ka = -3; ka <= 3; ka++) for (int kb = -3; kb <= 3; kb++) {
                if (ka == 0 && kb == 0) continue;
                double x0 = ax + nx * ka, y0 = ay + ny * ka, x1 = bx + nx * kb, y1 = by + ny * kb;
                float v = dukung(t, x0, y0, x1, y1, 0.4f) - 0.004f * (Math.abs(ka) + Math.abs(kb));
                if (v > baik + 0.01f) { baik = v; jadi = new double[]{x0, y0, x1, y1}; }
            }
            if (jadi == null) continue;
            double[] A = potongGaris(jadi[0], jadi[1], jadi[2], jadi[3], q[pa * 2], q[pa * 2 + 1], ax, ay);
            double[] B = potongGaris(jadi[0], jadi[1], jadi[2], jadi[3], q[nb * 2], q[nb * 2 + 1], bx, by);
            if (A == null || B == null || Math.hypot(A[0] - ax, A[1] - ay) > 6 || Math.hypot(B[0] - bx, B[1] - by) > 6) continue;
            q[a * 2] = (float) Math.max(0, Math.min(t.w - 1, A[0])); q[a * 2 + 1] = (float) Math.max(0, Math.min(t.h - 1, A[1]));
            q[b * 2] = (float) Math.max(0, Math.min(t.w - 1, B[0])); q[b * 2 + 1] = (float) Math.max(0, Math.min(t.h - 1, B[1]));
        }
    }

    /** 1 untuk bentuk yang masuk akal sebagai kertas yang difoto, turun ke 0 kalau sudutnya terlalu lancip atau sisinya timpang. */
    private static float kewajaran(float[] q) {
        double nilai = 1;
        double[] sisi = new double[4];
        for (int i = 0; i < 4; i++) {
            int a = (i + 3) % 4, b = (i + 1) % 4;
            double ax = q[a * 2] - q[i * 2], ay = q[a * 2 + 1] - q[i * 2 + 1], bx = q[b * 2] - q[i * 2], by = q[b * 2 + 1] - q[i * 2 + 1];
            sisi[i] = Math.hypot(bx, by);
            double miring = Math.abs(90 - Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (ax * bx + ay * by) / Math.max(1e-6, Math.hypot(ax, ay) * sisi[i]))))));
            nilai = Math.min(nilai, 1 - (miring - 18) / 22);
        }
        for (int i = 0; i < 2; i++) nilai = Math.min(nilai, (Math.min(sisi[i], sisi[i + 2]) / Math.max(1e-6, Math.max(sisi[i], sisi[i + 2])) - 0.45) / 0.25);
        return (float) Math.max(0, Math.min(1, nilai));
    }

    private static double luasSegi(float[] q) {
        double a = 0;
        for (int i = 0; i < 4; i++) { int j = (i + 1) % 4; a += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1]; }
        return Math.abs(a) / 2;
    }

    /**
     * Lipatan tengah buku: dari halaman sebelah menggelap pelan, lalu mendadak terang di halaman utama.
     * Hasil: posisi x lipatan di baris teratas dan terbawah, atau null.
     */
    private static float[] cariLipatan(int[] k, int w, int h, boolean cermin, float[] q) {
        float atas = Math.min(q[1], q[3]), bawah = Math.max(q[5], q[7]);
        // Sisi luar bidang (di koordinat yang sudah dicerminkan) dan lebarnya
        float s0 = cermin ? w - 1 - q[2] : q[0], s1 = cermin ? w - 1 - q[4] : q[6];
        float l0 = Math.abs(q[2] - q[0]), l1 = Math.abs(q[4] - q[6]);
        int maks = (int) (w * 0.5f);
        float[] bukti = new float[w * h];
        for (int y = 0; y < h; y++) {
            float[][] c = new float[4][w]; // merah, hijau, biru, abu
            for (int x = 0; x < w; x++) {
                int v = k[y * w + (cermin ? w - 1 - x : x)];
                c[0][x] = v >> 16 & 255; c[1][x] = v >> 8 & 255; c[2][x] = v & 255;
                c[3][x] = (c[0][x] + c[1][x] + c[2][x]) / 3;
            }
            for (int x = 1; x < maks; x++) {
                float lemah = 1, kuat = 0;
                // Bayangan lipatan gelap di semua warna; garis margin merah atau biru tidak.
                for (int i = 0; i < 4; i++) {
                    float[] g = c[i];
                    float gelap = (g[Math.max(0, x - 1)] + g[Math.max(0, x - 2)]) / 2f, terang = (g[x + 1] + g[x + 2] + g[x + 3] + g[x + 4]) / 4f;
                    float e = (terang - gelap) / (terang + 12);
                    if (i < 3) { lemah = Math.min(lemah, e); continue; }
                    // Garis margin hanya gelap 1-2 titik; bayangan lipatan masih terasa 3-4 titik dari tepinya.
                    float ekor = (g[Math.max(0, x - 3)] + g[Math.max(0, x - 4)]) / 2f;
                    e = Math.min(e, 1.6f * (terang - ekor) / (terang + 12));
                    // Di seberang lipatan harus terang lagi. Kalau tetap gelap, itu tepi bayangan atau tepi meja.
                    float seberang = (g[Math.max(0, x - 5)] + g[Math.max(0, x - 6)] + g[Math.max(0, x - 7)] + g[Math.max(0, x - 8)]) / 4f;
                    if (x >= 6) e = Math.min(e, 2.5f * (seberang - gelap) / (terang + 12) + 0.02f);
                    kuat = e;
                }
                bukti[y * w + x] = Math.max(0, Math.min(0.22f, Math.min(kuat, 3 * lemah)));
            }
        }
        int y0 = Math.max(0, (int) (atas + (bawah - atas) * 0.10f)), y1 = Math.min(h - 1, (int) (atas + (bawah - atas) * 0.97f));
        if (y1 - y0 < h * 0.3f) return null;
        int langkah = Math.max(1, (y1 - y0) / 45);
        float baik = 0;
        float[] hasil = null;
        float p0 = 0.10f, p1 = 0.97f;
        float a0 = s0 + (s1 - s0) * p0, a1 = a0 + (l0 + (l1 - l0) * p0) * 0.36f, b0 = s0 + (s1 - s0) * p1, b1 = b0 + (l0 + (l1 - l0) * p1) * 0.36f;
        for (int a = Math.max(1, (int) a0); a < Math.min(maks, a1); a += 2)
            for (int b = Math.max((int) Math.max(-w / 25f, b0 - 3), a - w / 5); b < Math.min(Math.min(maks, b1), a + w / 5); b += 2) {
            float jum = 0;
            int n = 0, kena = 0;
            for (int y = y0; y <= y1; y += langkah) {
                int x = Math.round(a + (b - a) * (y - y0) / (float) (y1 - y0));
                n++;
                if (x < 1 || x >= maks) continue;
                float e = Math.max(bukti[y * w + x], Math.max(bukti[y * w + x - 1], bukti[y * w + x + 1]) * 0.9f);
                jum += e;
                if (e > 0.045f) kena++;
            }
            if (kena > n * 0.62f && jum / n > baik) { baik = jum / n; hasil = new float[]{a, b}; }
        }
        if (hasil == null || baik < 0.062f) return null;
        float m = (hasil[1] - hasil[0]) / (y1 - y0), t = hasil[0] - m * y0 + 0.5f, u = t + m * (h - 1);
        return cermin ? new float[]{w - 1 - t, w - 1 - u} : new float[]{t, u};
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
        q[8] = (float) (isi * isi * isi * penalti * (0.4 + 0.6 * maks / n));
        if (isi < 0.75) return null;
        haluskan(q, tepi, w, h);
        float wajar = kewajaran(q);
        if (wajar <= 0) return null;
        q[8] *= wajar;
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
        // Kartu dan dokumen yang latarnya berwarna (KTP, SIM, brosur) tidak boleh diputihkan: cukup cahayanya yang dirapikan.
        boolean warna = mode != HITAM_PUTIH && berwarna(px, w, h);
        int[] m = warna ? halus(px, w, h) : murni(px, w, h, mode == BERSIH || mode == HITAM_PUTIH);
        if (mode != HITAM_PUTIH) tajamkan(m, w, h, warna ? 0.35f : 0.6f);
        if (mode == MURNI || mode == BERSIH) return m;
        for (int i = 0; i < m.length; i++) {
            int c = m[i];
            int y = ((c >> 16 & 255) * 77 + (c >> 8 & 255) * 150 + (c & 255) * 29) >> 8;
            if (mode == HITAM_PUTIH) y = Math.round(255 * langkah(150f, 212f, y)); // tepi huruf halus, tidak bergerigi
            else y = Math.round(255 * Math.min(1f, Math.max(0f, (y - 14) / 236f))); // abu-abu: hitam lebih pekat
            m[i] = 0xff000000 | y * 0x010101;
        }
        return m;
    }

    /**
     * Penajaman tulisan: selisih dengan rata-rata 3x3 ditambahkan kembali. Kertas yang sudah putih tidak disentuh,
     * supaya bintik tidak muncul lagi.
     */
    private static void tajamkan(int[] p, int w, int h, float kuat) {
        if (w < 3 || h < 3) return;
        int[] a = p.clone();
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                int i = y * w + x, c = a[i];
                if ((c & 0xffffff) == 0xffffff && (a[i - 1] & a[i + 1] & a[i - w] & a[i + w] & 0xffffff) == 0xffffff) continue;
                int r = 0, g = 0, b = 0;
                for (int dy = -w; dy <= w; dy += w) for (int dx = -1; dx <= 1; dx++) { int v = a[i + dy + dx]; r += v >> 16 & 255; g += v >> 8 & 255; b += v & 255; }
                int R = c >> 16 & 255, G = c >> 8 & 255, B = c & 255;
                R = jepit8(R + kuat * (R - r / 9f)); G = jepit8(G + kuat * (G - g / 9f)); B = jepit8(B + kuat * (B - b / 9f));
                p[i] = 0xff000000 | R << 16 | G << 8 | B;
            }
        }
    }

    private static int jepit8(float v) { return v <= 0 ? 0 : v >= 255 ? 255 : (int) (v + 0.5f);
    }

    /**
     * Apakah latar halaman ini berwarna, bukan kertas putih? Dilihat dari titik paling terang tiap petak,
     * setelah warna cahaya lampu dinetralkan. Kertas putih dengan logo atau cap kecil tetap dianggap kertas.
     */
    public static boolean berwarna(int[] px, int w, int h) {
        int sw = 48, sh = Math.max(8, Math.round(48f * h / w));
        if (w < sw || h < sh) return false;
        int[][] t = petakTerang(px, w, h, sw, sh);
        int n = sw * sh;
        float[] pu = putihAcuan(t, n);
        int warna = 0, terang = 0;
        for (int i = 0; i < n; i++) {
            float r = t[0][i] / pu[0], g = t[1][i] / pu[1], b = t[2][i] / pu[2];
            float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
            if (mx < 0.30f) continue;
            terang++;
            if ((mx - mn) / mx > 0.13f) warna++;
        }
        return terang > 0 && warna > 0.11f * terang;
    }

    /** Warna rata-rata bagian paling terang (persentil 95 dari terang petak), dipakai sebagai "putih". */
    private static float[] putihAcuan(int[][] t, int n) {
        int[] l = new int[n];
        for (int i = 0; i < n; i++) l[i] = Math.max(t[0][i], Math.max(t[1][i], t[2][i]));
        int[] u = l.clone();
        Arrays.sort(u);
        int ambang = u[Math.min(n - 1, (int) (n * 0.95f))] - 6;
        float r = 0, g = 0, b = 0;
        int k = 0;
        for (int i = 0; i < n; i++) if (l[i] >= ambang) { r += t[0][i]; g += t[1][i]; b += t[2][i]; k++; }
        k = Math.max(1, k);
        return new float[]{Math.max(20, r / k), Math.max(20, g / k), Math.max(20, b / k)};
    }

    /**
     * Untuk kartu dan dokumen berwarna: bayangan dan cahaya tidak rata dihilangkan, warna lampu dinetralkan,
     * kontras sedikit dinaikkan. Warna asli kartu, foto wajah dan motif latar tetap utuh.
     */
    public static int[] halus(int[] px, int w, int h) {
        int n = w * h;
        float skala = Math.max(1f, Math.max(w, h) / 160f);
        int sw = Math.max(4, Math.round(w / skala)), sh = Math.max(4, Math.round(h / skala));
        int[][] t = petakTerang(px, w, h, sw, sh);
        float[] pu = putihAcuan(t, sw * sh);
        // Netralkan warna lampu hanya kalau "putih" acuannya memang hampir netral.
        float mx = Math.max(pu[0], Math.max(pu[1], pu[2])), mn = Math.min(pu[0], Math.min(pu[1], pu[2]));
        float netral = 1 - langkah(0.10f, 0.22f, (mx - mn) / mx);
        float[] gain = new float[3];
        for (int c = 0; c < 3; c++) gain[c] = 1 + 0.85f * netral * (mx / pu[c] - 1);
        // Peta cahaya: terang lokal yang dilebarkan sampai melewati foto wajah, lalu dihaluskan.
        // Dua skala: luas (melewati foto wajah) dan rinci (mengikuti tepi bayangan). Yang rinci dipakai hanya di tempat
        // yang gelapnya netral dan tidak terlalu pekat, yaitu bayangan; rambut hitam dan latar foto biru tetap.
        int m = sw * sh;
        int r = Math.max(2, Math.round(Math.max(sw, sh) * 0.14f)), rk = Math.max(2, Math.round(Math.max(sw, sh) * 0.035f));
        int[][] luas = new int[3][], rinci = new int[3][];
        for (int c = 0; c < 3; c++) {
            luas[c] = kotakBlur(kotakBlur(geserMaks(t[c], sw, sh, r, true), sw, sh, r), sw, sh, r / 2 + 1);
            rinci[c] = kotakBlur(geserMaks(t[c], sw, sh, rk, true), sw, sh, rk);
        }
        float[] bobot = new float[m];
        for (int i = 0; i < m; i++) {
            float a0 = rinci[0][i] / (float) Math.max(1, luas[0][i]), a1 = rinci[1][i] / (float) Math.max(1, luas[1][i]), a2 = rinci[2][i] / (float) Math.max(1, luas[2][i]);
            float hi = Math.max(a0, Math.max(a1, a2)), lo = Math.min(a0, Math.min(a1, a2));
            bobot[i] = (1 - langkah(0.06f, 0.16f, (hi - lo) / Math.max(0.01f, hi))) * langkah(0.32f, 0.48f, hi);
        }
        bobot = kaburF(bobot, sw, sh, 2);
        int[] cahaya = new int[m];
        for (int i = 0; i < m; i++) {
            float lu = Math.max(luas[0][i], Math.max(luas[1][i], luas[2][i]));
            float ri = Math.max(rinci[0][i], Math.max(rinci[1][i], rinci[2][i]));
            cahaya[i] = Math.round(lu + bobot[i] * (Math.min(ri, lu) - lu));
        }
        // Titik hitam dari persentil 0,5 terang gambar.
        int[] hist = new int[256];
        for (int i = 0; i < n; i += 7) { int c = px[i]; hist[((c >> 16 & 255) * 77 + (c >> 8 & 255) * 150 + (c & 255) * 29) >> 8]++; }
        int hitam = 0, sisa = Math.max(1, (n / 7) / 200);
        while (hitam < 120 && (sisa -= hist[hitam]) > 0) hitam++;
        float target = 246f, ax = (float) sw / w, ay = (float) sh / h;
        float hb = Math.min(hitam, 60) * 0.5f;
        int[] out = new int[n];
        for (int y = 0; y < h; y++) {
            float fy = Math.min(sh - 1.001f, Math.max(0, (y + 0.5f) * ay - 0.5f));
            int y0 = (int) fy; float vy = fy - y0;
            for (int x = 0; x < w; x++) {
                float fx = Math.min(sw - 1.001f, Math.max(0, (x + 0.5f) * ax - 0.5f));
                int x0 = (int) fx; float vx = fx - x0;
                int i0 = y0 * sw + x0;
                float L = (cahaya[i0] * (1 - vx) + cahaya[i0 + 1] * vx) * (1 - vy) + (cahaya[i0 + sw] * (1 - vx) + cahaya[i0 + sw + 1] * vx) * vy;
                float k = (float) Math.min(1.6, Math.pow(target / Math.max(40f, L), 0.9));
                int c = px[y * w + x];
                float R = (c >> 16 & 255) * gain[0] * k, G = (c >> 8 & 255) * gain[1] * k, B = (c & 255) * gain[2] * k;
                // Titik hitam diturunkan dan warna sedikit dipertegas.
                R = (R - hb) * 255f / (255f - hb); G = (G - hb) * 255f / (255f - hb); B = (B - hb) * 255f / (255f - hb);
                float abu = 0.299f * R + 0.587f * G + 0.114f * B;
                // tanpa penguatan warna: kartu harus tetap terlihat seperti aslinya
                out[y * w + x] = 0xff000000 | bulat(R) << 16 | bulat(G) << 8 | bulat(B);
            }
        }
        return out;
    }

    private static float[] kaburF(float[] v, int w, int h, int r) {
        float[] t = new float[v.length], o = new float[v.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float s = 0; int k = 0;
            for (int i = Math.max(0, x - r); i <= Math.min(w - 1, x + r); i++) { s += v[y * w + i]; k++; }
            t[y * w + x] = s / k;
        }
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) {
            float s = 0; int k = 0;
            for (int i = Math.max(0, y - r); i <= Math.min(h - 1, y + r); i++) { s += t[i * w + x]; k++; }
            o[y * w + x] = s / k;
        }
        return o;
    }

    private static int bulat(float v) { return v <= 0 ? 0 : v >= 255 ? 255 : (int) (v + 0.5f); }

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
        byte[] terang = kuat ? null : new byte[n]; // terang relatif terhadap kertas, 255 = kertas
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
                if (!kuat) terang[y * w + x] = (byte) (int) ((0.299f * R + 0.587f * G + 0.114f * B) * 255);
            }
        }
        if (kuat) bersihkanBintik(out, w, h); else { redamBintik(out, w, h); kuatkanGaris(out, terang, w, h); }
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
        // Satu lengkung mulus: tepi huruf bergradasi halus ke putih, tanpa pita abu-abu datar di sekelilingnya.
        float t = langkahLurus(0.28f, 0.945f, l);
        return (float) Math.pow(t, 1.6);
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

    /**
     * Garis buku dan pensil sering cuma sedikit lebih gelap dari kertas. Terang dirata-rata sepanjang arah
     * mendatar dan tegak, jadi bintik hilang dan garis yang bersambung tetap terasa. Yang dipertegas hanya
     * garis tipis yang kedua sisinya sama-sama terang; tepi bayangan tidak begitu.
     */
    private static void kuatkanGaris(int[] p, byte[] t, int w, int h) {
        int r = Math.max(4, Math.max(w, h) / 260), g = Math.max(4, Math.max(w, h) / 290), m = Math.max(r, g) + 1;
        byte[] datar = new byte[w * h], tegak = new byte[w * h];
        int bagi = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int j = 0;
            for (int x = 0; x < w; x++) {
                j += t[y * w + x] & 255;
                if (x >= bagi) j -= t[y * w + x - bagi] & 255;
                if (x >= bagi - 1) datar[y * w + x - r] = (byte) (j / bagi);
            }
        }
        int[] k = new int[w];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            k[x] += t[y * w + x] & 255;
            if (y >= bagi) k[x] -= t[(y - bagi) * w + x] & 255;
            if (y >= bagi - 1) tegak[(y - r) * w + x] = (byte) (k[x] / bagi);
        }
        for (int y = m; y < h - m; y++) for (int x = m; x < w - m; x++) {
            int i = y * w + x, diri = t[i] & 255;
            if (diri > 250) continue;
            float d = Math.max(punggung(datar[i], datar[i - g * w], datar[i + g * w]), punggung(tegak[i], tegak[i - g], tegak[i + g]));
            if (d < 5.5f) continue;
            float yakin = langkah(5.5f, 11.5f, d) * langkah(0.35f, 0.75f, (244 - diri) / d);
            // Gelapnya mengikuti gelap asli titik itu, jadi garis tetap bergradasi di tepinya, bukan balok rata.
            int sasaran = (int) (255 - yakin * Math.min(110f, Math.max(0, 250 - diri) * 2.4f));
            int c = p[i], R = c >> 16 & 255, G = c >> 8 & 255, B = c & 255, lum = (R * 77 + G * 150 + B * 29) >> 8;
            if (lum <= sasaran || lum == 0) continue;
            float f = sasaran / (float) lum;
            p[i] = 0xff000000 | (int) (R * f) << 16 | (int) (G * f) << 8 | (int) (B * f);
        }
    }

    /** Seberapa gelap garis dibanding kedua sisinya. Sisi yang kebetulan berisi tulisan diabaikan. */
    private static float punggung(byte tengah, byte kiri, byte kanan) {
        int c = tengah & 255, a = kiri & 255, b = kanan & 255;
        if (a < 205 && b < 205) return 0;
        return (a < 205 ? b : b < 205 ? a : Math.min(a, b)) - c;
    }

    /** Meredam bintik kertas yang sangat pucat, tanpa menyentuh goresan yang bersambung. */
    private static void redamBintik(int[] p, int w, int h) {
        int[] s = p.clone();
        for (int y = 2; y < h - 2; y++) for (int x = 2; x < w - 2; x++) {
            int i = y * w + x, g = s[i] >> 8 & 255;
            if (g == 255 || g < 172) continue; // bintik pucat yang terpencil
            int mendatar = 0, tegak = 0, kotak = 0;
            for (int k = -2; k <= 2; k++) { mendatar += s[i + k] >> 8 & 255; tegak += s[i + k * w] >> 8 & 255; }
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) kotak += s[i + dy * w + dx] >> 8 & 255;
            if (Math.min(mendatar, tegak) > 5 * 236 && kotak > 9 * 234) p[i] = 0xffffffff;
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
