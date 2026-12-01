package com.dan.steuerhaus.demo;

import com.dan.lauf.Buehne;
import com.dan.lauf.Szenario;
import com.dan.lauf.Wetterlage;
import com.dan.steuerhaus.Manifest;
import com.dan.steuerhaus.ausgabe.Aufnahme;
import com.dan.steuerhaus.ausgabe.Ausgabe;
import com.dan.steuerhaus.ton.Klang;
import com.dan.steuerhaus.ton.Tonwerte;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Prüfung Wetter W5a (Wetter-Werkbuch 8): das Wetter in Filmen und Vorschaubildern, mit Karte, ohne Fenster.
 * <ol>
 * <li><b>Gewitter im Film</b> („Gewitter über Hooge“ ab 14:40 UTC, 60 s Film, 640 × 360): das Regiebuch der Szene gilt,
 * im Ton Regen und je Blitz ein Donner (wie die Ausgabe: {@link Tonwerte#donner}).</li>
 * <li><b>Zweimal derselbe Film</b> (48 Bilder): das Wetter (Regen, Böen, Gewitter) Bild für Bild gleich – die Böen gehen
 * mit der Filmzeit, nicht mit der Uhr des Rechners; die Bilder dazu als Befund.</li>
 * <li><b>Schneesturm ab 15:20 UTC</b>: der Film beginnt nach dem Anfang der Szene, das Wetter läuft vor (Schneedecke);
 * ohne Wetter ({@code --ohne-wetter}) kein Wetter.</li>
 * <li><b>Vorschaubilder</b> der zwei neuen Szenen (nach {@code --vorschau}): da, 480 × 270, nicht schwarz.</li>
 * </ol>
 * <pre>  WetterFilmCheck --manifest src\szenen\Hooge.steuerhaus [--bilder docs\status]</pre>
 */
public final class WetterFilmCheck {
    static int steine, verstoesse;
    static final int W = 640, H = 360;

    public static void main(String[] args) {
        File manifest = null, bilder = new File("docs", "status");
        for (int i = 0; i < args.length; i++)
            switch (args[i]) {
                case "--manifest" -> manifest = new File(args[++i]);
                case "--bilder" -> bilder = new File(args[++i]);
                default -> throw new IllegalArgumentException("unbekannt: " + args[i]);
            }
        System.out.println("WetterFilmCheck – Wetter W5a (Wetter-Werkbuch 8): das Wetter in Filmen und Vorschaubildern");
        long n0 = System.nanoTime();
        try {
            Manifest m = Manifest.lies(manifest);
            bilder.mkdirs();
            List<double[]> a = gewitter(m, bilder);
            zweimal(m, a);
            schneesturm(m, bilder);
            vorschau(m);
        } catch (Throwable x) {
            x.printStackTrace(System.out);
            pruefe(false, "Ablauf", x.toString(), "ohne Fehler");
        }
        System.out.printf(Locale.GERMAN, "%nDauer %.1f s%n", (System.nanoTime() - n0) / 1e9);
        System.out.println(steine + " Prüfsteine. " + (verstoesse == 0 ? "Alles in Ordnung." : verstoesse + (verstoesse == 1 ? " Verstoß." : " Verstöße.")));
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    static void pruefe(boolean ok, String was, String ist, String soll) {
        steine++;
        if (!ok) verstoesse++;
        System.out.println((ok ? "  ok     " : "  FEHLT  ") + was + ": " + ist + "  [" + soll + "]");
    }

    static void info(String was, String text) { System.out.println("         " + was + ": " + text); }

    static String f(String fmt, Object... a) { return String.format(Locale.GERMAN, fmt, a); }

    static Aufnahme aufnahme(Manifest m, boolean wetter) throws Exception {
        Aufnahme a = new Aufnahme(m, new Aufnahme.Optionen(W, H, 24, 1, 360, 0, false, 1958), s -> { });
        a.wetter(wetter);
        return a;
    }

    /** Öffnet das Szenario und springt zur Zeit (UTC). */
    static void ab(Aufnahme a, String szenario, String zeit) throws Exception {
        Szenario s = a.sz.szenario(szenario);
        if (s == null) throw new IllegalStateException("Szenario " + szenario + " fehlt");
        a.oeffne(s);
        a.b.zeit((Instant.parse(zeit).toEpochMilli() - a.b.uhr().start.toEpochMilli()) / 1000.0);
    }

    /** Das Wetter des letzten Bilds: Regen, Böenfaktor, Gewitter, Schneedecke, Uhr des Bilds. */
    static double[] wetter(Buehne b) {
        Wetterlage wl = b.wetterOffen();
        if (wl == null || !wl.werte.an) return new double[] {0, 0, 0, 0, Double.NaN};
        var w = wl.werte;
        return new double[] {w.regen, w.boe, w.gewitter, w.schneedecke, w.bildzeit()};
    }

    // ------------------------------------------------------------------ 1

    static List<double[]> gewitter(Manifest m, File bilder) throws Exception {
        System.out.println("\n1 Gewitter im Film (60 s ab 14:40 UTC, " + W + " × " + H + ")");
        List<double[]> reihe = new ArrayList<>();
        try (Aufnahme a = aufnahme(m, true)) {
            ab(a, "gewitter", "2026-10-30T14:40:00Z");
            int rate = com.dan.steuerhaus.ton.Ausgang.RATE;
            Klang klang = new Klang(1958, rate);
            float[] tl = new float[rate], tr = new float[rate];
            double[] bis = {Double.NaN};
            double regenTon = 0, regenMax = 0;
            int n = 60 * 24;
            long t0 = System.nanoTime();
            byte[] mitte = null;
            for (int i = 0; i < n; i++) {
                byte[] rgb = a.bild();
                if (i == n / 2) mitte = rgb;
                double[] w = wetter(a.b);
                if (i < 48) reihe.add(w);
                regenMax = Math.max(regenMax, w[0]);
                int k = (int) (Math.round((i + 1) * rate / 24.0) - Math.round(i * rate / 24.0));
                Klang.Werte kw = Tonwerte.aus(a.b, a.b.zustand());
                regenTon = Math.max(regenTon, kw.regen());
                klang.setze(kw);
                Tonwerte.donner(a.b, klang, bis);
                klang.rechne(tl, tr, 0, k);
            }
            double je = (System.nanoTime() - t0) / 1e9 / n;
            Wetterlage wl = a.b.wetterOffen();
            boolean buch = wl != null && wl.art() == Wetterlage.Art.SZENARIO && wl.szenario() != null && wl.szenario().name().contains("Gewitter");
            pruefe(buch && regenMax > 5, "Film mit dem Wetter der Szene (Regiebuch der Szene, Wolkenbruch)",
                    f("%s, Regen bis %.0f mm/h, Wetter „%s“", buch ? wl.szenario().name() : "anderes Wetter", regenMax, a.b.wetterKurz()), "Ein Gewitter über Hooge, > 5 mm/h");
            pruefe(regenTon > 0.3 && klang.donner() >= 1, "Ton des Films: Regen und je Blitz ein Donner (wie die App)",
                    f("Regen im Ton bis %.2f, %d Donner in 60 s", regenTon, klang.donner()), "> 0,3, ≥ 1");
            info("Rechenzeit", f("%.3f s je Bild (Bild und Ton)", je));
            if (mitte != null) Ausgabe.schreibePng(mitte, W, H, new File(bilder, "W5_Film_Gewitter.png"));
        }
        return reihe;
    }

    // ------------------------------------------------------------------ 2

    static void zweimal(Manifest m, List<double[]> a) throws Exception {
        System.out.println("\n2 Zweimal derselbe Film (48 Bilder)");
        List<double[]> b = new ArrayList<>();
        List<byte[]> bb = new ArrayList<>(), ba = new ArrayList<>();
        try (Aufnahme x = aufnahme(m, true)) {
            ab(x, "gewitter", "2026-10-30T14:40:00Z");
            for (int i = 0; i < 48; i++) {
                bb.add(x.bild());
                b.add(wetter(x.b));
            }
        }
        try (Aufnahme x = aufnahme(m, true)) {
            ab(x, "gewitter", "2026-10-30T14:40:00Z");
            for (int i = 0; i < 48; i++) ba.add(x.bild());
        }
        int gleich = 0;
        double boeMin = Double.MAX_VALUE, boeMax = 0;
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            if (Arrays.equals(a.get(i), b.get(i))) gleich++;
            boeMin = Math.min(boeMin, b.get(i)[1]);
            boeMax = Math.max(boeMax, b.get(i)[1]);
        }
        pruefe(gleich == 48, "Das Wetter Bild für Bild gleich (Regen, Böen, Gewitter, Uhr des Bilds)",
                f("%d von 48 Bildern gleich; Böenfaktor %.2f … %.2f", gleich, boeMin, boeMax), "48");
        int bitgleich = 0;
        long werte = 0;
        for (int i = 0; i < 48; i++) {
            if (Arrays.equals(ba.get(i), bb.get(i))) bitgleich++;
            else for (int k = 0; k < ba.get(i).length; k++) if (ba.get(i)[k] != bb.get(i)[k]) werte++;
        }
        info("Bilder", f("%d von 48 bitgleich%s", bitgleich, werte > 0 ? f(", %d Werte verschieden (%.4f %%)", werte, 100.0 * werte / (48.0 * W * H * 3)) : ""));
    }

    // ------------------------------------------------------------------ 3

    static void schneesturm(Manifest m, File bilder) throws Exception {
        System.out.println("\n3 Schneesturm ab 15:20 UTC (der Film beginnt nach dem Anfang der Szene)");
        byte[] mit, ohne;
        double decke;
        String kurz;
        try (Aufnahme a = aufnahme(m, true)) {
            ab(a, "schneesturm", "2026-10-30T15:20:00Z");
            a.bild();
            a.bild();
            mit = a.bild();
            decke = wetter(a.b)[3];
            kurz = a.b.wetterKurz();
        }
        boolean ohneAn;
        try (Aufnahme a = aufnahme(m, false)) {
            ab(a, "schneesturm", "2026-10-30T15:20:00Z");
            a.bild();
            a.bild();
            ohne = a.bild();
            ohneAn = a.b.wetterAn();
        }
        pruefe(decke > 0.01, "Das Wetter läuft vom Beginn der Szene vor (Schneedecke)", f("%.1f cm, „%s“", 100 * decke, kurz), "> 1 cm");
        double d = 0;
        for (int k = 0; k < mit.length; k++) d += Math.abs((mit[k] & 0xFF) - (ohne[k] & 0xFF));
        d /= mit.length * 255.0;
        pruefe(!ohneAn && d > 0.02, "Ohne Wetter (--ohne-wetter) kein Wetter, das Bild anders", f("Wetter %s, mittlerer Abstand der Bilder %.3f", ohneAn ? "an" : "aus", d), "aus, > 0,02");
        Ausgabe.schreibePng(mit, W, H, new File(bilder, "W5_Film_Schneesturm.png"));
        Ausgabe.schreibePng(ohne, W, H, new File(bilder, "W5_Film_Schneesturm_ohne_Wetter.png"));
    }

    // ------------------------------------------------------------------ 4

    static void vorschau(Manifest m) throws Exception {
        System.out.println("\n4 Vorschaubilder der neuen Szenen (nach --vorschau)");
        File ordner = new File(m.szenen().getAbsoluteFile().getParentFile(), "vorschau");
        for (String k : List.of("schneesturm", "gewitter")) {
            File f = new File(ordner, "szenario_" + k + ".png");
            BufferedImage im = f.isFile() ? ImageIO.read(f) : null;
            double l = 0;
            if (im != null) {
                for (int y = 0; y < im.getHeight(); y++)
                    for (int x = 0; x < im.getWidth(); x++) {
                        int c = im.getRGB(x, y);
                        l += (0.2126 * ((c >> 16) & 0xFF) + 0.7152 * ((c >> 8) & 0xFF) + 0.0722 * (c & 0xFF)) / 255;
                    }
                l /= im.getWidth() * im.getHeight();
            }
            long alter = f.isFile() ? (System.currentTimeMillis() - f.lastModified()) / 60000 : -1;
            // seit W6a ohne Frist: der Lauf rechnet die Vorschau nicht immer neu (das Alter steht im Befund)
            pruefe(im != null && im.getWidth() == 480 && im.getHeight() == 270 && l > 0.05,
                    "Vorschaubild „" + k + "“", im == null ? "fehlt" : f("%d × %d, Leuchte %.2f, vor %d min gerechnet", im.getWidth(), im.getHeight(), l, alter), "480 × 270, > 0,05");
        }
    }
}
