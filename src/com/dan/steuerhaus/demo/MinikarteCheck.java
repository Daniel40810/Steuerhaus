package com.dan.steuerhaus.demo;

import com.dan.core.raum.Blick;
import com.dan.lauf.Buehne;
import com.dan.lauf.Flotte;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.render.overlay.Kachel;
import com.dan.steuerhaus.Manifest;
import com.dan.steuerhaus.buehne.Einblendungen;
import com.dan.steuerhaus.buehne.Szenenapp;
import com.dan.steuerhaus.thema.Thema;
import java.awt.image.BufferedImage;
import java.io.File;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;

/**
 * Prüfung T2 (Werkbuch HalligHooge 190, F314 B, F315 A, F316 A): Schiffe und Tonnen in der Minikarte – erkennen (Zeichen
 * und Hinweis unter der Maus) und ansteuern (Klick: Flug daneben).
 * <pre>
 * java -cp dist\HalligHooge.jar com.dan.steuerhaus.demo.MinikarteCheck --manifest src\szenen\Hooge.steuerhaus --bilder docs\status
 * </pre>
 * Szenario ruhig, 30.10.2026: 10:00 UTC (der Trawler fischt) und 20:00 UTC (vor Anker). Bilder T2_Minikarte_*.png
 * (Ausschnitt der Minikarte, Maus über dem Trawler) und T2_Minikarte_Bild.png (ganzes Bild).
 */
public final class MinikarteCheck {
    static int steine, verstoesse;
    static final int W = 1920, H = 1080;

    public static void main(String[] args) throws Exception {
        File manifest = null, bilder = new File("docs/status");
        boolean vorschau = false;
        for (int i = 0; i < args.length; i++)
            switch (args[i]) {
                case "--manifest" -> manifest = new File(args[++i]);
                case "--bilder" -> bilder = new File(args[++i]);
                case "--vorschau" -> vorschau = true;
                default -> throw new IllegalArgumentException("unbekannt: " + args[i]);
            }
        System.out.println("MinikarteCheck – T2 (Werkbuch HalligHooge 190), " + W + " × " + H);
        long t0 = System.nanoTime();
        try {
            Manifest m = Manifest.lies(manifest);
            Szenen sz = Szenen.lies(m.szenen());
            ZoneId zone = ZoneId.of(m.text("app.zone", "Europe/Berlin"));
            String pegel = sz.zahlen("pegel.ort") != null ? sz.text("pegel.name", "Pegel") : null;
            Thema.NAUTIK.anwenden();
            try (Buehne b = Buehne.ohneFenster(sz.gebiet(), W, H)) {
                double[] p = sz.zahlen("pegel.ort");
                if (p != null) b.pegel(pegel, p[0], p[1], sz.zahl("pegel.umkreis", 300));
                Szenario s = sz.szenario("ruhig");
                b.oeffne(s);
                Flotte fl = b.flotte();
                int tonnenSoll = 0, schiffeSoll = 0;
                for (Flotte.Schwimmer sw : fl.schwimmer) {
                    if (Flotte.istTonne(sw.angabe.art)) tonnenSoll++;
                    if (Flotte.istSchiff(sw.angabe.art)) schiffeSoll++;
                }
                info("Flotte", fl.schwimmer.size() + " Körper, davon " + schiffeSoll + " Schiffe und " + tonnenSoll + " Tonnen");
                Einblendungen ein = new Einblendungen(b, m, zone, pegel, sz.zahl("pegel.marke", Double.NaN), sz.text("pegel.marke.name", "Marke"), 1.0, new String[1]);
                ein.setze(EnumSet.of(Einblendungen.Teil.MINIKARTE));
                Blick bl = new Blick();
                sz.ansicht("vogelblick").setze(bl, b.gelaende, b.utm(), Instant.parse("2026-10-30T10:00:00Z"));
                bl.groesse(W, H);

                // ---- 1 Tag: der Trawler fischt
                teil("1 Tag (10:00 UTC): erkennen");
                double t = zeit(b, "2026-10-30T10:00:00Z");
                einschwingen(b, fl, bl, t);
                ein.takt(EinblendungCheck.zustand(b, bl, t));
                b.standbild(bl, t, true);
                ein.takt(EinblendungCheck.zustand(b, bl, t));
                List<Flotte.Marke> mk = ein.seeMarken();
                long schiffe = mk.stream().filter(Flotte.Marke::schiff).count(), tonnen = mk.size() - schiffe;
                pruefe(tonnen == tonnenSoll && schiffe >= 3, "Marken der Minikarte: Schiffe und Tonnen (F314 B)",
                        schiffe + " Schiffe (" + String.join(", ", mk.stream().filter(Flotte.Marke::schiff).map(x -> x.name() + ": " + x.zustand()).toList()) + "), " + tonnen + " Tonnen",
                        "alle " + tonnenSoll + " Tonnen, mindestens Fähre, Krabbenkutter, Trawler");
                Flotte.Marke tr = mk.stream().filter(x -> x.art().equals("baumkurrenkutter")).findFirst().orElse(null);
                double[] lage = null;
                for (Flotte.Schwimmer sw : fl.schwimmer) if (sw.angabe.art.equals("baumkurrenkutter")) lage = sw.koerper.lage();
                pruefe(tr != null && tr.zustand().startsWith("fischt") && lage != null && Math.hypot(tr.ost() - lage[0], tr.nord() - lage[1]) < 5,
                        "Trawler in der Minikarte: Zustand und Ort", tr == null ? "fehlt" : String.format(Locale.GERMAN, "%s, %.0f / %.0f, Kurs %.0f°, %.1f m neben dem Körper",
                                tr.zustand(), tr.ost(), tr.nord(), tr.kurs(), lage == null ? Double.NaN : Math.hypot(tr.ost() - lage[0], tr.nord() - lage[1])), "fischt, ≤ 5 m");
                if (tr == null) return;

                // ---- 2 Maus und Klick
                teil("2 Maus und Klick: ansteuern");
                double[] q = ein.karteBildpunkt(tr.ost(), tr.nord());
                Flotte.Marke unter = q == null ? null : ein.markeBei(q[0] + 2, q[1] + 2);
                pruefe(unter != null && unter.nummer() == tr.nummer(), "Klick auf das Zeichen des Trawlers trifft ihn", q == null ? "kein Bildpunkt" : String.format(Locale.GERMAN,
                        "Bildpunkt %.0f / %.0f → %s", q[0], q[1], unter == null ? "nichts" : unter.name()), "Trawler");
                // ein Bildpunkt der Karte ohne Marke: der Klick springt wie bisher über den Ort
                double[] frei = freierPunkt(ein, mk);
                pruefe(frei != null && ein.markeBei(frei[0], frei[1]) == null && ein.karteOrt(frei[0], frei[1]) != null, "Klick daneben: Sprung über den Ort wie bisher",
                        frei == null ? "kein freier Punkt" : String.format(Locale.GERMAN, "Bildpunkt %.0f / %.0f: keine Marke, Ort %s", frei[0], frei[1], fmt(ein.karteOrt(frei[0], frei[1]))), "keine Marke, ein Ort");
                double wasser = b.spiegel(tr.ost(), tr.nord());
                double[] z = Szenenapp.nebenMarke(tr, bl.ost, bl.nord, bl.richtung, wasser, bl.bildwinkel);
                double dh = Math.hypot(z[0] - tr.ost(), z[1] - tr.nord()), peil = (Math.toDegrees(Math.atan2(tr.ost() - z[0], tr.nord() - z[1])) + 360) % 360;
                double dp = Math.abs(((peil - z[3]) % 360 + 540) % 360 - 180);
                pruefe(Math.abs(dh - 150) < 0.5 && Math.abs(z[2] - wasser - 30) < 0.5 && dp < 0.5, "Ziel des Flugs (F315 A): 150 m daneben, 30 m über dem Wasser, Blick aufs Schiff",
                        String.format(Locale.GERMAN, "%.1f m, %.1f m über %.2f m NHN, Richtung %.1f° gegen Peilung %.1f°, Neigung %.1f°", dh, z[2] - wasser, wasser, z[3], peil, z[4]), "± 0,5");
                // das Ziel im Bild: der Trawler mitten im Bild
                Blick ziel = new Blick();
                ziel.ost = z[0]; ziel.nord = z[1]; ziel.hoehe = z[2]; ziel.richtung = z[3]; ziel.neigung = z[4]; ziel.bildwinkel = z[5];
                ziel.groesse(W, H);
                float[] px = b.standbild(ziel, t + 3, false);
                EinblendungCheck.schreibe(px, new File(bilder, "T2_Flug_Trawler.png"), "T2: nach dem Klick auf den Trawler – 150 m daneben, 30 m hoch (10:00 UTC)");
                double[] bp = ziel.bildpunkt(new double[] {tr.ost() - ziel.ost, wasser + 3 - ziel.hoehe, ziel.nord - tr.nord()});   // wie Schwimmerbild: Ost, oben, Süd
                pruefe(bp != null && Math.abs(bp[0] - W / 2.0) < W * 0.1 && Math.abs(bp[1] - H / 2.0) < H * 0.15, "Nach dem Flug steht der Trawler in der Mitte des Bilds",
                        bp == null ? "außerhalb" : String.format(Locale.GERMAN, "Bildpunkt %.0f / %.0f (Bild T2_Flug_Trawler.png)", bp[0], bp[1]), "± 10 % der Breite, ± 15 % der Höhe");

                // ---- 3 Bilder: Maus über dem Trawler, beide Themen
                teil("3 Bilder der Minikarte");
                ein.zeiger(new double[] {q[0], q[1]});
                for (Thema th : new Thema[] {Thema.NAUTIK, Thema.LABOR}) {
                    th.anwenden();
                    ein.takt(EinblendungCheck.zustand(b, bl, t));
                    float[] bild = b.standbild(bl, t, true);
                    ein.takt(EinblendungCheck.zustand(b, bl, t));
                    bild = b.standbild(bl, t, true);
                    Kachel k = ein.kachel(Einblendungen.Teil.MINIKARTE);
                    double[] zl = k.zuletzt();
                    File f = new File(bilder, "T2_Minikarte_" + th.name() + ".png");
                    int n = ausschnitt(bild, (int) zl[0], (int) zl[1], k.breite, k.hoehe, f);
                    int ocker = farbeUm(bild, q, new int[] {0xD8, 0xA2, 0x1E}, 8);
                    pruefe(ocker >= 6, "Zeichen des Trawlers in der Minikarte (" + th.name() + ", Maus darüber)",
                            ocker + " Bildpunkte in seiner Farbe im Umkreis von 8 px; Bild " + f.getName() + " (" + n + " Bildpunkte)", "≥ 6");
                    if (th == Thema.NAUTIK) EinblendungCheck.schreibe(bild, new File(bilder, "T2_Minikarte_Bild.png"), "T2: Vogelblick mit Minikarte, Maus über dem Trawler (10:00 UTC)");
                }
                Thema.NAUTIK.anwenden();
                ein.zeiger(null);

                // ---- 4 Nacht: vor Anker
                teil("4 Nacht (20:00 UTC): vor Anker");
                double tn = zeit(b, "2026-10-30T20:00:00Z");
                einschwingen(b, fl, bl, tn);
                ein.takt(EinblendungCheck.zustand(b, bl, tn));
                b.standbild(bl, tn, true);
                ein.takt(EinblendungCheck.zustand(b, bl, tn));
                Flotte.Marke trn = ein.seeMarken().stream().filter(x -> x.art().equals("baumkurrenkutter")).findFirst().orElse(null);
                pruefe(trn != null && trn.zustand().equals("vor Anker") && !Flotte.faehrt(trn), "Trawler nachts: vor Anker (Kreis statt Dreieck)",
                        trn == null ? "fehlt" : String.format(Locale.GERMAN, "%s, %.2f m/s, %.0f / %.0f", trn.zustand(), trn.fahrt(), trn.ost(), trn.nord()), "vor Anker, liegt");
            }
            // ---- 5 Vorschaubilder der beiden Ansichten des Trawlers (seit T1 ohne Bild)
            if (vorschau) {
                teil("5 Vorschaubilder trawler und bord_trawler");
                int n = com.dan.steuerhaus.buehne.Vorschau.erzeugen(m, sz, java.util.Set.of("ansicht_trawler", "ansicht_bord_trawler"));
                File o = com.dan.steuerhaus.buehne.Vorschau.ordner(sz);
                pruefe(n == 2 && new File(o, "ansicht_trawler.png").isFile() && new File(o, "ansicht_bord_trawler.png").isFile(), "Vorschaubilder im Katalog",
                        n + " Bilder in " + o, "2");
            }
        } catch (Throwable x) {
            x.printStackTrace();
            pruefe(false, "Ablauf", x.toString(), "ohne Fehler");
        }
        info("Dauer", String.format(Locale.GERMAN, "%.1f s", (System.nanoTime() - t0) * 1e-9));
        System.out.println();
        System.out.println(steine + " Prüfsteine. " + (verstoesse == 0 ? "Alles in Ordnung." : verstoesse + (verstoesse == 1 ? " Verstoß." : " Verstöße.")));
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    static double zeit(Buehne b, String iso) { return Duration.between(b.uhr().start, Instant.parse(iso)).toMillis() / 1000.0; }

    /** Die Flotte zur Zeit t neu setzen und 10 s laufen lassen. */
    static void einschwingen(Buehne b, Flotte fl, Blick bl, double t) throws InterruptedException {
        Blick klein = bl.kopie();
        klein.groesse(320, 180);
        b.standbild(klein, t);
        fl.neuSetzen();
        double dt = 1.0 / 30;
        for (int i = 0; i < 300; i++) {
            b.flotteBild(t + i * dt, 1, dt);
            fl.warte();
        }
    }

    /** Ein Bildpunkt in der Minikarte, mindestens 25 px von jeder Marke. */
    static double[] freierPunkt(Einblendungen ein, List<Flotte.Marke> mk) {
        double[] k = ein.karte();
        for (int i = 1; i < 20; i++)
            for (int j = 1; j < 20; j++) {
                double ost = k[0] + (k[2] - k[0]) * i / 20, nord = k[1] + (k[3] - k[1]) * j / 20;
                double[] q = ein.karteBildpunkt(ost, nord);
                if (q == null) return null;
                boolean frei = true;
                for (Flotte.Marke m : mk) {
                    double[] r = ein.karteBildpunkt(m.ost(), m.nord());
                    if (r != null && Math.hypot(r[0] - q[0], r[1] - q[1]) < 25) { frei = false; break; }
                }
                if (frei) return q;
            }
        return null;
    }

    /** Bildpunkte nahe einer Farbe (± 40 je Kanal, sRGB) im Umkreis r um q. */
    static int farbeUm(float[] p, double[] q, int[] rgb, int r) {
        int n = 0;
        for (int y = (int) q[1] - r; y <= (int) q[1] + r; y++)
            for (int x = (int) q[0] - r; x <= (int) q[0] + r; x++) {
                if (x < 0 || y < 0 || x >= W || y >= H) continue;
                int i = 4 * (x + W * y);
                boolean ok = true;
                for (int c = 0; c < 3; c++) ok &= Math.abs(Math.round(Math.max(0, Math.min(1, p[i + c])) * 255) - rgb[c]) <= 40;
                if (ok) n++;
            }
        return n;
    }

    /** Den Ausschnitt der Minikarte, doppelt so groß, als PNG; die Zahl der Bildpunkte. */
    static int ausschnitt(float[] p, int x0, int y0, int w, int h, File f) throws Exception {
        BufferedImage img = new BufferedImage(2 * w, 2 * h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 2 * h; y++)
            for (int x = 0; x < 2 * w; x++) {
                int sx = Math.min(W - 1, Math.max(0, x0 + x / 2)), sy = Math.min(H - 1, Math.max(0, y0 + y / 2)), i = 4 * (sx + W * sy);
                int r = Math.round(Math.max(0, Math.min(1, p[i])) * 255), g = Math.round(Math.max(0, Math.min(1, p[i + 1])) * 255), b = Math.round(Math.max(0, Math.min(1, p[i + 2])) * 255);
                img.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        f.getParentFile().mkdirs();
        ImageIO.write(img, "png", f);
        return w * h;
    }

    static String fmt(double[] o) { return o == null ? "–" : String.format(Locale.GERMAN, "%.0f / %.0f", o[0], o[1]); }

    static void teil(String t) { System.out.println("\n== " + t); }

    static void info(String g, String w) { System.out.println("  info   " + g + ": " + w); }

    static void pruefe(boolean ok, String g, String w, String grenze) {
        steine++;
        if (!ok) verstoesse++;
        System.out.println((ok ? "  ok     " : "  FEHLT  ") + g + ": " + w + "  [" + grenze + "]");
    }
}
