package com.dan.steuerhaus.buehne;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fcombobox.FComboBox;
import com.dan.fslider.FSlider;
import com.dan.lauf.Buehne;
import com.dan.lauf.Studiofenster;
import com.dan.steuerhaus.thema.Faerber;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Der Abschnitt „Wellenstudio“ im rechten Dock (seit WH2, Werkbuch Wellenstudio 12; WSF29 A): das Fenster des
 * Boussinesq-Lösers an Ort und Stelle ({@link Studiofenster}) – an/aus, verankern, Größe, Lage aus dem Szenario oder eigene
 * Werte mit den Reglern des Studios, Schichten, neu anlaufen und neu setzen, Standbild und Video von 20 s aus dem Bild der
 * Anwendung, das Referenzfoto (Wellen 1–5) als Schieber; darunter was im Löser gilt und was es kostet.
 * <p>
 * Die Regler schreiben in die Felder des Fensters; der Faden der Bilder liest sie (die Lage alle {@link Studiofenster#LAGE_S} s).
 * Standbild und Video nimmt das Paneel vom Bildschirm ({@link java.awt.Robot}), so ist darauf, was man sieht; das Video geht
 * über ffmpeg (muss im Pfad liegen).
 */
public final class StudioPaneel extends JPanel {
    private final Supplier<Buehne> buehne;
    private final Supplier<Component> leinwand;
    private final Supplier<File> fotos, videos, referenzen;
    /** Meldungen an die Anwendung (Hinweis unten). */
    public Consumer<String> meldung = s -> { };

    private final JCheckBox an = box("Studio an (Strg+Alt+W)"), anker = box("Hier verankern");
    private final FComboBox groesse = new FComboBox(new String[] {Studiofenster.Groesse.WEIT.text, Studiofenster.Groesse.FEIN.text});
    private final FComboBox quelle = new FComboBox(new String[] {"Lage aus dem Szenario", "Eigene Werte (Regler)"});
    private final FSlider sHs = new FSlider(0, 40, 15), sTp = new FSlider(20, 160, 70), sRi = new FSlider(-60, 60, 0), sSp = new FSlider(2, 80, 30),
            sWind = new FSlider(0, 35, 12), sWr = new FSlider(-180, 180, 0), sAuf = new FSlider(-20, 20, 0), sSb = new FSlider(0, 100, 50);
    private final JLabel wHs = wert(), wTp = wert(), wRi = wert(), wSp = wert(), wWind = wert(), wWr = wert(), wAuf = wert(), wSb = wert();
    private final JCheckBox kSchaum = box("Schaum"), kWalze = box("Walze"), kLippe = box("Lippe"), kGischt = box("Gischt"), kKurz = box("kurze Wellen");
    private final FButton neuAnlauf = new FButton("Neu anlaufen"), neuSetzen = new FButton("Neu setzen"), standbild = new FButton("Standbild"),
            video = new FButton("Video 20 s");
    private final FComboBox foto = new FComboBox(new String[] {"Foto: aus", "Wellen 1", "Wellen 2", "Wellen 3", "Wellen 4", "Wellen 5"});
    private final FComboBox fotoArt = new FComboBox(new String[] {"Schieber", "Überblenden"});
    private final FSlider sTeil = new FSlider(0, 100, 50);
    private final JLabel bericht = leise(" "), lage = leise(" ");
    private boolean still;
    private volatile boolean filmt;

    public StudioPaneel(Supplier<Buehne> buehne, Supplier<Component> leinwand, Supplier<File> fotos, Supplier<File> videos, Supplier<File> referenzen) {
        this.buehne = buehne;
        this.leinwand = leinwand;
        this.fotos = fotos;
        this.videos = videos;
        this.referenzen = referenzen;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        Faerber.rolle(this, "flaeche");
        setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2));
        JPanel z1 = zeile2(an, anker);
        add(links(z1));
        add(links(bericht));
        add(Box.createVerticalStrut(4));
        for (FComboBox c : new FComboBox[] {groesse, quelle, foto, fotoArt}) c.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        add(links(groesse));
        add(Box.createVerticalStrut(2));
        add(links(quelle));
        add(Box.createVerticalStrut(4));
        regler("Seegang Hs", wHs, sHs);
        regler("Periode Tp", wTp, sTp);
        regler("Richtung zur Normale", wRi, sRi);
        regler("Spreizung s", wSp, sSp);
        regler("Wind U₁₀", wWind, sWind);
        regler("Wind aus (zur Normale)", wWr, sWr);
        regler("Wasserstand (Aufschlag, gilt immer)", wAuf, sAuf);
        regler("Schwebstoff", wSb, sSb);
        JPanel sch = new JPanel(new GridLayout(0, 3, 4, 0));
        sch.setOpaque(false);
        for (JCheckBox c : new JCheckBox[] {kSchaum, kWalze, kLippe, kGischt, kKurz}) {
            c.setSelected(true);
            sch.add(c);
        }
        add(links(sch));
        add(Box.createVerticalStrut(4));
        JPanel kn = new JPanel(new GridLayout(2, 2, 6, 4));
        kn.setOpaque(false);
        for (FButton b : new FButton[] {neuAnlauf, neuSetzen, standbild, video}) {
            b.setVariant(FButtonVariant.GHOST);
            kn.add(b);
        }
        add(links(kn));
        add(Box.createVerticalStrut(6));
        add(links(foto));
        add(Box.createVerticalStrut(2));
        add(links(fotoArt));
        regler("Schieber / Deckung", null, sTeil);
        add(Box.createVerticalStrut(4));
        add(links(lage));
        // ---- Wirkung
        an.addActionListener(e -> mitFenster(sf -> sf.an = an.isSelected()));
        anker.addActionListener(e -> mitFenster(sf -> sf.verankert = anker.isSelected()));
        groesse.addActionListener(e -> mitFenster(sf -> sf.groesse = groesse.getSelectedIndex() == 1 ? Studiofenster.Groesse.FEIN : Studiofenster.Groesse.WEIT));
        quelle.addActionListener(e -> {
            if (still) return;
            mitFenster(sf -> {
                boolean ei = quelle.getSelectedIndex() == 1;
                if (ei && !sf.eigeneWerte) reglerAusSzenario(sf);
                reglerSchreiben(sf);
                sf.eigeneWerte = ei;
            });
            beschriften();
        });
        for (FSlider s : new FSlider[] {sHs, sTp, sRi, sSp, sWind, sWr, sAuf, sSb, sTeil}) {
            s.setFocusable(false);
            s.addChangeListener(e -> {
                beschriften();
                if (!still) mitFenster(this::reglerSchreiben);
            });
        }
        for (JCheckBox c : new JCheckBox[] {kSchaum, kWalze, kLippe, kGischt, kKurz}) c.addActionListener(e -> mitFenster(this::reglerSchreiben));
        neuAnlauf.addActionListener(e -> mitFenster(sf -> sf.neuAnlaufen = true));
        neuSetzen.addActionListener(e -> mitFenster(sf -> sf.neuSetzen = true));
        foto.addActionListener(e -> mitFenster(this::reglerSchreiben));
        fotoArt.addActionListener(e -> mitFenster(this::reglerSchreiben));
        standbild.addActionListener(e -> standbild());
        video.addActionListener(e -> video());
        beschriften();
    }

    /** Schaltet das Studio um (Befehl der Anwendung). */
    public void umschalten() {
        an.setSelected(!an.isSelected());
        mitFenster(sf -> sf.an = an.isSelected());
    }

    /** Studio an oder aus (Befehl, Startschalter). */
    public void setzeAn(boolean a) {
        an.setSelected(a);
        mitFenster(sf -> sf.an = a);
    }

    private void mitFenster(Consumer<Studiofenster> c) {
        Buehne b = buehne.get();
        if (b == null) return;
        c.accept(b.studio());
    }

    private void reglerSchreiben(Studiofenster sf) {
        sf.hs = 0.1 * sHs.getValue();
        sf.tp = 0.1 * sTp.getValue();
        sf.richtung = sRi.getValue();
        sf.spreizung = sSp.getValue();
        sf.wind = sWind.getValue();
        sf.windRichtung = sWr.getValue();
        sf.aufschlag = 0.05 * sAuf.getValue();
        sf.schwebstoff = 0.01 * sSb.getValue();
        sf.schaumAn = kSchaum.isSelected();
        sf.walzeAn = kWalze.isSelected();
        sf.lippeAn = kLippe.isSelected();
        sf.gischtAn = kGischt.isSelected();
        sf.kurzAn = kKurz.isSelected();
        int fi = foto.getSelectedIndex();
        File ref = referenzen.get();
        sf.vergleichFoto = fi > 0 && ref != null ? new File(ref, "Wellen" + fi + ".png") : null;
        sf.vergleichArt = fi > 0 ? 1 + fotoArt.getSelectedIndex() : 0;
        sf.vergleichTeilung = 0.01 * sTeil.getValue();
    }

    /** Beim Wechsel auf eigene Werte: die Regler auf die Lage des Szenarios (dort beginnt man). */
    private void reglerAusSzenario(Studiofenster sf) {
        double[] s = sf.szenario;
        if (s == null) return;
        still = true;
        try {
            sHs.setValue((int) Math.round(10 * s[0]));
            sTp.setValue((int) Math.round(10 * s[1]));
            sRi.setValue((int) Math.round(s[2]));
            sWind.setValue((int) Math.round(s[3]));
            sWr.setValue((int) Math.round(Math.IEEEremainder(s[4], 360)));
            sSb.setValue((int) Math.round(100 * s[6]));
        } finally {
            still = false;
        }
        beschriften();
        reglerSchreiben(sf);
    }

    private void beschriften() {
        wHs.setText(String.format(Locale.GERMAN, "%.1f m", 0.1 * sHs.getValue()));
        wTp.setText(String.format(Locale.GERMAN, "%.1f s", 0.1 * sTp.getValue()));
        wRi.setText(minus(String.format(Locale.GERMAN, "%+d°", sRi.getValue())));
        wSp.setText(String.valueOf(sSp.getValue()));
        wWind.setText(sWind.getValue() + " m/s");
        wWr.setText(minus(String.format(Locale.GERMAN, "%+d°", sWr.getValue())));
        wAuf.setText(minus(String.format(Locale.GERMAN, "%+.2f m", 0.05 * sAuf.getValue())));
        wSb.setText(String.format(Locale.GERMAN, "%.2f", 0.01 * sSb.getValue()));
        boolean ei = quelle.getSelectedIndex() == 1;
        for (FSlider s : new FSlider[] {sHs, sTp, sRi, sSp, sWind, sWr, sSb}) s.setEnabled(ei);
    }

    private static String minus(String s) { return s.replace('-', '−'); }

    /** Je Takt der Oberfläche: Bericht und Lage. */
    public void takt(Buehne b) {
        if (b == null || !isShowing()) return;
        Studiofenster sf = b.studio();
        if (an.isSelected() != sf.an) an.setSelected(sf.an);
        bericht.setText("<html><body style='width:280px'>" + (sf.an ? (sf.aktiv() ? "Steht: " : "Sucht: ") : "") + sf.bericht + "</body></html>");
        double[] s = sf.szenario, l = sf.imLoeser;
        StringBuilder t = new StringBuilder("<html><body style='width:280px'>");
        if (s != null)
            t.append(minus(String.format(Locale.GERMAN, "Szenario am Rand: Hs %.2f m, Tp %.1f s, %+.0f° zur Normale; Wind %.1f m/s aus %+.0f°; Wasserstand %.2f m NHN<br>",
                    s[0], s[1], s[2], s[3], s[4], s[5])));
        if (l != null)
            t.append(minus(String.format(Locale.GERMAN, "Im Löser: Hs %.2f m, Tp %.1f s, %+.0f°, s %.0f; Wind %.1f m/s; Wasserstand %.2f m NHN, am Rand %.1f m, größte Tiefe %.1f m; Strand tan β %.3f, Iribarren %.2f<br>",
                    l[0], l[1], l[2], l[3], l[4], l[5], l[6], l[7], l[8], l[9])));
        if (l != null && l.length > 10) t.append(String.format(Locale.GERMAN, "Schaumkronen aus dem Wind: %.1f %% der Fläche<br>", 100 * l[10]));
        if (sf.aktiv())
            t.append(String.format(Locale.GERMAN, "Modellzeit %.0f s, %.1f Schritte je Bild, verpasst %.1f s, gesetzt %d×", sf.modellzeit, sf.schritteJeBild, sf.verpasst, sf.gesetzt));
        t.append("</body></html>");
        lage.setText(t.toString());
    }

    // ------------------------------------------------------------------ Standbild und Video vom Bildschirm

    private Rectangle bereich() {
        Component c = leinwand.get();
        if (c == null || !c.isShowing()) return null;
        Point p = c.getLocationOnScreen();
        return new Rectangle(p.x, p.y, c.getWidth() & ~1, c.getHeight() & ~1);
    }

    private static String stempel() { return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")); }

    private void standbild() {
        Rectangle r = bereich();
        if (r == null) return;
        try {
            BufferedImage img = new java.awt.Robot().createScreenCapture(r);
            File d = fotos.get();
            d.mkdirs();
            File f = new File(d, "Studio_" + stempel() + ".png");
            javax.imageio.ImageIO.write(img, "png", f);
            meldung.accept("Standbild: " + f.getAbsolutePath());
        } catch (Exception e) {
            meldung.accept("Standbild fehlgeschlagen: " + e);
        }
    }

    private void video() {
        if (filmt) return;
        Rectangle r = bereich();
        if (r == null) return;
        filmt = true;
        video.setEnabled(false);
        Thread t = new Thread(() -> {
            File d = videos.get();
            d.mkdirs();
            File f = new File(d, "Studio_" + stempel() + ".mp4");
            int fps = 25, n = 20 * fps;
            Process p = null;
            try {
                java.awt.Robot robot = new java.awt.Robot();
                p = new ProcessBuilder("ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", r.width + "x" + r.height,
                        "-r", String.valueOf(fps), "-i", "-", "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-pix_fmt", "yuv420p", f.getAbsolutePath())
                        .redirectErrorStream(true).start();
                java.io.OutputStream o = new java.io.BufferedOutputStream(p.getOutputStream(), 1 << 20);
                byte[] zeile = new byte[3 * r.width];
                long t0 = System.nanoTime();
                for (int i = 0; i < n; i++) {
                    long soll = t0 + (long) (i * 1e9 / fps);
                    long warte = (soll - System.nanoTime()) / 1_000_000;
                    if (warte > 0) Thread.sleep(warte);
                    BufferedImage img = robot.createScreenCapture(r);
                    int[] px = img.getRGB(0, 0, r.width, r.height, null, 0, r.width);
                    for (int y = 0; y < r.height; y++) {
                        for (int x = 0; x < r.width; x++) {
                            int v = px[y * r.width + x];
                            zeile[3 * x] = (byte) (v >> 16);
                            zeile[3 * x + 1] = (byte) (v >> 8);
                            zeile[3 * x + 2] = (byte) v;
                        }
                        o.write(zeile);
                    }
                }
                o.close();
                p.waitFor();
                String m = "Video: " + f.getAbsolutePath();
                java.awt.EventQueue.invokeLater(() -> meldung.accept(m));
            } catch (Exception e) {
                if (p != null) p.destroy();
                String m = "Video fehlgeschlagen (ffmpeg im Pfad?): " + e;
                java.awt.EventQueue.invokeLater(() -> meldung.accept(m));
            } finally {
                filmt = false;
                java.awt.EventQueue.invokeLater(() -> video.setEnabled(true));
            }
        }, "Studio, Video");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------ Aufbau

    private void regler(String name, JLabel w, FSlider s) {
        JPanel k = new JPanel(new BorderLayout());
        k.setOpaque(false);
        JLabel n = new JLabel(name);
        n.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        Faerber.rolle(n, "text");
        k.add(n, BorderLayout.WEST);
        if (w != null) k.add(w, BorderLayout.EAST);
        add(links(k));
        add(links(s));
        add(Box.createVerticalStrut(2));
    }

    private static JPanel zeile2(JComponent a, JComponent b) {
        JPanel p = new JPanel(new GridLayout(1, 2, 6, 0));
        p.setOpaque(false);
        p.add(a);
        p.add(b);
        return p;
    }

    private static JComponent links(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c instanceof FSlider ? 44 : c instanceof JLabel ? 600 : c.getPreferredSize().height));
        return c;
    }

    private static JCheckBox box(String t) {
        JCheckBox c = new JCheckBox(t);
        c.setOpaque(false);
        c.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        Faerber.rolle(c, "text");
        return c;
    }

    private static JLabel wert() {
        JLabel l = new JLabel(" ");
        l.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        Faerber.rolle(l, "text");
        return l;
    }

    private static JLabel leise(String t) {
        JLabel l = new JLabel(t);
        l.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        Faerber.rolle(l, "leise");
        return l;
    }
}
