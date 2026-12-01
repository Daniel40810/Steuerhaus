package com.dan.steuerhaus.buehne;

import com.dan.render.overlay.Einblendung;
import com.dan.render.overlay.Kachel;
import com.dan.steuerhaus.atlas.Atlas;
import com.dan.steuerhaus.thema.Thema;

import java.awt.BasicStroke;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Die Tafel eines Orts, wenn man zu Fuß in seine Nähe kommt (seit FG2, Werkbuch HalligHooge 194, F330 A): Art, Name, Kuppe
 * und Häuser aus dem Atlas, dazu der erste Absatz seiner Tafel ({@code tafel.<ort>.text}). Eine {@link Kachel} der
 * {@link Einblendung} unten links, über Maßstab und Legende ({@code Einblendungen.platzUntenLinks}).
 * <ul>
 * <li>Sie erscheint, wenn die Person näher als {@link #naehe} m an den Ort kommt, <b>einmal je Besuch</b>: erst wieder,
 * wenn sie weiter als {@link #weg} m fort war.</li>
 * <li>Sie bleibt {@link #dauer} s (echte Zeit) oder bis die Person weiter als {@link #weg} m fort ist.</li>
 * </ul>
 * {@link #takt} ruft der Takt der Oberfläche.
 */
public final class Ortstafel {
    /** Vorgaben [G]: Nähe (m), Weite, ab der ein Besuch endet (m), Dauer (s). */
    public static final double NAEHE = 60, WEG = 100, DAUER = 20;
    /** Höchstens so viele Zeilen Text; der Rest endet mit „…“. */
    static final int ZEILEN = 7;

    private final Einblendung e;
    private final Atlas atlas;
    public double naehe = NAEHE, weg = WEG, dauer = DAUER;
    private Kachel k;
    private Atlas.Ort gezeigt;
    private long seitMs;
    private int hoeheBild, links = -1, unten = -1;
    private final Set<String> besucht = new HashSet<>();
    /** Zahl der Tafeln, die seit dem Start erschienen sind (für Prüfungen). */
    public int gezeigtZahl;

    public Ortstafel(Einblendung e, Atlas atlas) {
        this.e = e;
        this.atlas = atlas;
    }

    /** Der Ort, dessen Tafel gerade steht (null: keine). */
    public Atlas.Ort gezeigt() { return gezeigt; }

    /**
     * Je Takt: Ort der Person (NaN: nicht zu Fuß; die Tafel geht, die Besuche sind vergessen), Höhe des Bilds (Pixel), die
     * Uhr (ms), an oder aus.
     */
    public void takt(double ost, double nord, int h, long jetztMs, boolean an) { takt(ost, nord, h, jetztMs, an, null); }

    /**
     * Wie oben; {@code platz}: {Abstand vom linken Rand, Abstand vom unteren Rand} (Pixel) der Tafel, über dem Maßstab
     * (null: 28 Pixel mal Maß, wie die Tafel eines Kapitels).
     */
    public void takt(double ost, double nord, int h, long jetztMs, boolean an, int[] platz) {
        if (Double.isNaN(ost) || !an || atlas == null) {
            aus();
            if (Double.isNaN(ost)) besucht.clear();
            return;
        }
        int l = platz == null ? -1 : platz[0], u = platz == null ? -1 : platz[1];
        if ((l != links || u != unten) && k != null) k.imBild(Kachel.Ecke.UNTEN_LINKS, l < 0 ? (int) Math.round(28 * mass(h)) : l, u < 0 ? (int) Math.round(28 * mass(h)) : u);
        links = l;
        unten = u;
        Atlas.Ort nah = null;
        double dNah = Double.MAX_VALUE;
        for (Atlas.Ort o : atlas.orte) {
            double d = Math.hypot(o.ost() - ost, o.nord() - nord);
            String s = o.schluessel();
            if (d > weg) besucht.remove(s);
            else if (d <= naehe && !besucht.contains(s) && d < dNah) {
                nah = o;
                dNah = d;
            }
        }
        Atlas.Ort g = gezeigt;
        if (g != null && (jetztMs - seitMs > dauer * 1000 || Math.hypot(g.ost() - ost, g.nord() - nord) > weg)) aus();
        if (nah != null) {
            besucht.add(nah.schluessel());
            gezeigt = nah;
            seitMs = jetztMs;
            gezeigtZahl++;
            hoeheBild = h;
            malen(h);
        } else if (gezeigt != null && h != hoeheBild && h > 50) {
            hoeheBild = h;
            malen(h);
        }
    }

    /** Die Tafel geht, die Besuche bleiben gemerkt: wer mitfährt und wieder absteigt, ist noch im selben Besuch. */
    public void ruhe() { aus(); }

    private static double mass(int h) { return Math.max(0.75, Math.min(1.6, h / 1080.0)); }

    void aus() {
        gezeigt = null;
        Kachel alt = k;
        k = null;
        if (alt != null && e != null) e.weg(alt);
    }

    private void malen(int h) {
        Atlas.Ort o = gezeigt;
        if (o == null || h < 50 || e == null) return;                       // ohne Einblendung (Prüfung): nur die Regel
        BufferedImage im = bild(o, atlas.text("tafel." + o.schluessel() + ".text"), h);
        double s = mass(h);
        Kachel neu = e.neu("Ort, Tafel", im.getWidth(), im.getHeight()).imBild(Kachel.Ecke.UNTEN_LINKS, links < 0 ? (int) Math.round(28 * s) : links, unten < 0 ? (int) Math.round(28 * s) : unten);
        neu.male(gg -> gg.drawImage(im, 0, 0, null));
        neu.sichtbar = true;
        Kachel alt = k;
        k = neu;
        if (alt != null) e.weg(alt);
    }

    /** Die Zeile der Werte: „Kuppe 4,6 m NHN · 12 Häuser“ (ohne Wert: leer). */
    public static String werte(Atlas.Ort o) {
        List<String> l = new ArrayList<>();
        if (!Double.isNaN(o.kuppe())) l.add(String.format(Locale.GERMAN, "Kuppe %.1f m NHN", o.kuppe()));
        if (o.haeuser() > 0) l.add(o.haeuser() == 1 ? "1 Haus" : o.haeuser() + " Häuser");
        return String.join("  ·  ", l);
    }

    /** Das Bild der Tafel für eine Bildhöhe H (Pixel). */
    public static BufferedImage bild(Atlas.Ort o, String text, int H) {
        double s = Math.max(0.75, Math.min(1.6, H / 1080.0));
        int breite = (int) Math.round(520 * s), rand = (int) Math.round(22 * s);
        Thema t = Thema.aktuell();
        Font fArt = new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.round(12 * s)), fTitel = t.titel((float) (26 * s)),
                fText = new Font(Font.SANS_SERIF, Font.PLAIN, (int) Math.round(15 * s)), fWert = new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.round(13 * s));
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pg = probe.createGraphics();
        pg.setFont(fText);
        List<String> zeilen = Kapitelbild.umbrechen(text == null ? "" : text, pg.getFontMetrics(), breite - 2 * rand);
        if (zeilen.size() > ZEILEN) {
            zeilen = new ArrayList<>(zeilen.subList(0, ZEILEN));
            String z = zeilen.get(ZEILEN - 1);
            int cut = z.lastIndexOf(' ');
            zeilen.set(ZEILEN - 1, (cut > 0 ? z.substring(0, cut) : z) + " …");
        }
        int zh = pg.getFontMetrics().getHeight();
        pg.setFont(fTitel);
        int th = pg.getFontMetrics().getHeight();
        pg.dispose();
        String werte = werte(o);
        int hoehe = rand + (int) Math.round(18 * s) + th + (werte.isEmpty() ? 0 : (int) Math.round(24 * s)) + (zeilen.isEmpty() ? 0 : (int) Math.round(8 * s) + zeilen.size() * zh) + rand;
        BufferedImage im = new BufferedImage(breite, hoehe, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        RoundRectangle2D.Double r = new RoundRectangle2D.Double(1, 1, breite - 2, hoehe - 2, 18 * s, 18 * s);
        g.setColor(Thema.mitAlpha(t.tief, 228));
        g.fill(r);
        g.setColor(Thema.mitAlpha(t.primaer, 200));
        g.setStroke(new BasicStroke((float) (1.6 * s)));
        g.draw(r);
        int y = rand + (int) Math.round(10 * s);
        g.setFont(fArt);
        g.setColor(t.primaer);
        g.drawString(o.art().toUpperCase(Locale.GERMAN), rand, y);
        y += (int) Math.round(8 * s) + th;
        g.setFont(fTitel);
        g.setColor(t.text);
        g.drawString(o.name(), rand, y - g.getFontMetrics().getDescent());
        if (!werte.isEmpty()) {
            y += (int) Math.round(24 * s);
            g.setFont(fWert);
            g.setColor(Thema.mische(t.text, t.primaer, 0.4));
            g.drawString(werte, rand, y - g.getFontMetrics().getDescent());
        }
        if (!zeilen.isEmpty()) {
            y += (int) Math.round(8 * s);
            g.setFont(fText);
            g.setColor(Thema.mische(t.text, t.leise, 0.15));
            for (String z : zeilen) {
                y += zh;
                g.drawString(z, rand, y - g.getFontMetrics().getDescent());
            }
        }
        g.dispose();
        return im;
    }
}
